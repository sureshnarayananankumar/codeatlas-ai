package com.codeatlas.gateway.provider;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GatewayRouterTest {

    static final class FakeProvider implements LlmProvider {
        final String id;
        final List<RuntimeException> failures;
        final AtomicInteger calls = new AtomicInteger();
        boolean failAfterDelta;

        FakeProvider(String id, RuntimeException... failures) {
            this.id = id;
            this.failures = new ArrayList<>(List.of(failures));
        }

        public String id() {
            return id;
        }

        public String defaultChatModel() {
            return id + "-model";
        }

        public ChatResult chat(ProviderSettings s, ChatCall c) {
            calls.incrementAndGet();
            if (!failures.isEmpty()) throw failures.remove(0);
            return new ChatResult("from " + id, 10, 5, id + "-model", false);
        }

        public ChatResult stream(ProviderSettings s, ChatCall c, Consumer<String> onDelta) {
            if (failAfterDelta) {
                onDelta.accept("partial");
                throw new ProviderException("cut", 502, true);
            }
            ChatResult r = chat(s, c);
            onDelta.accept(r.text());
            return r;
        }

        public void ping(ProviderSettings s) {
        }
    }

    final List<Long> sleeps = new ArrayList<>();
    final GatewayRouter router = new GatewayRouter(2, 100, sleeps::add);
    final ChatCall call = new ChatCall(null, null, List.of(new ChatCall.Msg("user", "hi")), 0, 10, false);
    final List<GatewayRouter.Attempt> recorded = new ArrayList<>();

    static GatewayRouter.Candidate c(LlmProvider p) {
        return new GatewayRouter.Candidate(p, new ProviderSettings(p.id(), "k", null, null, null, null, null));
    }

    @Test
    void retriesRetryableErrorThenSucceedsOnSameProvider() {
        FakeProvider a = new FakeProvider("a", new ProviderException("429", 429, true));
        GatewayRouter.Routed r = router.chat(List.of(c(a)), call, (att, fb) -> recorded.add(att));
        assertEquals("from a", r.result().text());
        assertEquals(2, a.calls.get());
        assertEquals(List.of(100L), sleeps);
        assertNull(r.fallbackFrom());
        assertEquals(2, recorded.size());
    }

    @Test
    void fallsBackImmediatelyOnNonRetryableError() {
        FakeProvider a = new FakeProvider("a", new ProviderException("bad key", 401, false));
        FakeProvider b = new FakeProvider("b");
        GatewayRouter.Routed r = router.chat(List.of(c(a), c(b)), call, (att, fb) -> recorded.add(att));
        assertEquals("b", r.provider());
        assertEquals("a", r.fallbackFrom());
        assertEquals(1, a.calls.get());
        assertTrue(sleeps.isEmpty());
    }

    @Test
    void fallsBackAfterExhaustingRetries() {
        FakeProvider a = new FakeProvider("a", new ProviderException("503", 503, true), new ProviderException("503", 503, true));
        FakeProvider b = new FakeProvider("b");
        GatewayRouter.Routed r = router.chat(List.of(c(a), c(b)), call, (att, fb) -> recorded.add(att));
        assertEquals("from b", r.result().text());
        assertEquals(3, r.attempts().size());
    }

    @Test
    void allProvidersFailingRaises() {
        FakeProvider a = new FakeProvider("a", new ProviderException("x", 401, false));
        ProviderException e = assertThrows(ProviderException.class, () -> router.chat(List.of(c(a)), call, (att, fb) -> recorded.add(att)));
        assertTrue(e.getMessage().startsWith("All providers failed"));
        assertThrows(ProviderException.class, () -> router.chat(List.of(), call, (att, fb) -> { }));
    }

    @Test
    void streamDoesNotFallBackAfterFirstDelta() {
        FakeProvider a = new FakeProvider("a");
        a.failAfterDelta = true;
        FakeProvider b = new FakeProvider("b");
        List<String> deltas = new ArrayList<>();
        assertThrows(ProviderException.class, () -> router.stream(List.of(c(a), c(b)), call, (att, fb) -> { }, deltas::add));
        assertEquals(List.of("partial"), deltas);
        assertEquals(0, b.calls.get());
    }
}
