package com.codeatlas.engine.guard;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/** Per-key token bucket. In a multi-instance deployment the backend swaps this for a Redis-backed limiter. */
public final class TokenBucketRateLimiter {

    private final double capacity;
    private final double refillPerSecond;
    private final LongSupplier nanoClock;
    private final ConcurrentHashMap<String, double[]> buckets = new ConcurrentHashMap<>();

    public TokenBucketRateLimiter(int capacity, double refillPerSecond) {
        this(capacity, refillPerSecond, System::nanoTime);
    }

    public TokenBucketRateLimiter(int capacity, double refillPerSecond, LongSupplier nanoClock) {
        this.capacity = capacity;
        this.refillPerSecond = refillPerSecond;
        this.nanoClock = nanoClock;
    }

    /** @return true if a token was consumed. */
    public boolean tryAcquire(String key) {
        return tryAcquire(key, 1);
    }

    public boolean tryAcquire(String key, int permits) {
        long now = nanoClock.getAsLong();
        double[] state = buckets.computeIfAbsent(key, k -> new double[]{capacity, now});
        synchronized (state) {
            double elapsed = (now - (long) state[1]) / 1e9;
            state[0] = Math.min(capacity, state[0] + elapsed * refillPerSecond);
            state[1] = now;
            if (state[0] >= permits) {
                state[0] -= permits;
                return true;
            }
            return false;
        }
    }

    public long retryAfterSeconds(String key) {
        double[] state = buckets.get(key);
        if (state == null) return 0;
        synchronized (state) {
            return (long) Math.ceil(Math.max(0, 1 - state[0]) / refillPerSecond);
        }
    }
}
