package com.codeatlas.gateway.provider;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Provider routing with retry and fallback. Each candidate gets up to {@code attemptsPerProvider} tries for
 * retryable errors (429, 5xx, network) with linear backoff; non-retryable errors (bad key, bad request) move
 * straight to the next candidate. Every attempt is reported to the {@link AttemptSink} for usage accounting.
 */
public final class GatewayRouter {

    public record Candidate(LlmProvider provider, ProviderSettings settings) {
    }

    public record Attempt(String provider, String model, boolean success, long latencyMs, String error, ChatResult result) {
    }

    public record Routed(ChatResult result, String provider, List<Attempt> attempts, String fallbackFrom) {
    }

    @FunctionalInterface
    public interface AttemptSink {
        void record(Attempt attempt, String fallbackFrom);
    }

    public interface Sleeper {
        void sleep(long ms);
    }

    private final int attemptsPerProvider;
    private final long backoffMs;
    private final Sleeper sleeper;

    public GatewayRouter(int attemptsPerProvider, long backoffMs, Sleeper sleeper) {
        this.attemptsPerProvider = attemptsPerProvider;
        this.backoffMs = backoffMs;
        this.sleeper = sleeper;
    }

    public static GatewayRouter defaults() {
        return new GatewayRouter(2, 400, ms -> {
            try {
                Thread.sleep(ms);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }

    public Routed chat(List<Candidate> candidates, ChatCall call, AttemptSink sink) {
        return run(candidates, call, sink, null);
    }

    /**
     * Streaming variant: falls back to the next provider only if the failure happened before the first delta
     * reached the client; once text has been streamed a failure is surfaced instead of mixing two models' output.
     */
    public Routed stream(List<Candidate> candidates, ChatCall call, AttemptSink sink, Consumer<String> onDelta) {
        return run(candidates, call, sink, onDelta);
    }

    private Routed run(List<Candidate> candidates, ChatCall call, AttemptSink sink, Consumer<String> onDelta) {
        if (candidates.isEmpty()) throw new ProviderException("No model provider is configured", 503, false);
        List<Attempt> attempts = new ArrayList<>();
        String first = candidates.get(0).provider().id();
        ProviderException last = null;
        for (Candidate c : candidates) {
            String fallbackFrom = c.provider().id().equals(first) ? null : first;
            for (int i = 1; i <= attemptsPerProvider; i++) {
                long t0 = System.nanoTime();
                AtomicBoolean emitted = new AtomicBoolean(false);
                try {
                    ChatResult r = onDelta == null ? c.provider().chat(c.settings(), call)
                            : c.provider().stream(c.settings(), call, d -> {
                                emitted.set(true);
                                onDelta.accept(d);
                            });
                    Attempt a = new Attempt(c.provider().id(), r.model(), true, ms(t0), null, r);
                    attempts.add(a);
                    sink.record(a, fallbackFrom);
                    return new Routed(r, c.provider().id(), attempts, fallbackFrom);
                } catch (ProviderException e) {
                    last = e;
                    Attempt a = new Attempt(c.provider().id(), modelOf(c, call), false, ms(t0), e.getMessage(), null);
                    attempts.add(a);
                    sink.record(a, fallbackFrom);
                    if (emitted.get()) throw e;
                    if (!e.retryable()) break;
                    if (i < attemptsPerProvider) sleeper.sleep(backoffMs * i);
                } catch (RuntimeException e) {
                    last = new ProviderException(c.provider().id() + " failed: " + e.getClass().getSimpleName(), 0, true);
                    Attempt a = new Attempt(c.provider().id(), modelOf(c, call), false, ms(t0), last.getMessage(), null);
                    attempts.add(a);
                    sink.record(a, fallbackFrom);
                    if (emitted.get()) throw last;
                    break;
                }
            }
        }
        throw new ProviderException("All providers failed. Last error: " + (last == null ? "unknown" : last.getMessage()),
                last == null ? 503 : (last.status() == 0 ? 503 : last.status()), false);
    }

    private static String modelOf(Candidate c, ChatCall call) {
        if (call.model() != null) return call.model();
        return c.settings().chatModel() != null ? c.settings().chatModel() : c.provider().defaultChatModel();
    }

    private static long ms(long t0) {
        return (System.nanoTime() - t0) / 1_000_000;
    }
}
