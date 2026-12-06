package com.codeatlas.security;

import com.codeatlas.config.AppProperties;
import com.codeatlas.engine.guard.TokenBucketRateLimiter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;

/**
 * Per-principal (or per-IP for anonymous calls) rate limiting. Uses an in-memory token bucket by default and a
 * Redis fixed-window counter when REDIS_ENABLED=true so limits hold across instances. Responds 429 + Retry-After.
 */
public class RateLimitFilter extends OncePerRequestFilter {

    private final TokenBucketRateLimiter normal;
    private final TokenBucketRateLimiter demo;
    private final TokenBucketRateLimiter anonymous;
    private final StringRedisTemplate redis;
    private final AppProperties props;

    public RateLimitFilter(AppProperties props, StringRedisTemplate redis) {
        this.props = props;
        int perMin = props.security().rateLimitPerMinute();
        int demoPerMin = props.security().demoRateLimitPerMinute();
        this.normal = new TokenBucketRateLimiter(perMin, perMin / 60.0);
        this.demo = new TokenBucketRateLimiter(demoPerMin, demoPerMin / 60.0);
        int anonPerMin = Math.max(1, props.security().anonymousRateLimitPerMinute());
        this.anonymous = new TokenBucketRateLimiter(anonPerMin, anonPerMin / 60.0);
        this.redis = props.integrations().redisEnabled() ? redis : null;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String p = request.getRequestURI();
        return p.startsWith("/actuator") || p.startsWith("/swagger-ui") || p.startsWith("/v3/api-docs") || p.endsWith("/stream");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        String key;
        int limit;
        TokenBucketRateLimiter bucket;
        if (SecurityContextHolder.getContext().getAuthentication() != null
                && SecurityContextHolder.getContext().getAuthentication().getPrincipal() instanceof AuthUser u) {
            key = "u:" + u.userId();
            bucket = u.isDemo() ? demo : normal;
            limit = u.isDemo() ? props.security().demoRateLimitPerMinute() : props.security().rateLimitPerMinute();
        } else {
            key = "ip:" + req.getRemoteAddr();
            bucket = anonymous;
            limit = props.security().anonymousRateLimitPerMinute();
        }
        boolean allowed;
        long retryAfter;
        if (redis != null) {
            String rk = "rl:" + key + ":" + (System.currentTimeMillis() / 60_000);
            Long n = redis.opsForValue().increment(rk);
            if (n != null && n == 1) redis.expire(rk, Duration.ofSeconds(70));
            allowed = n == null || n <= limit;
            retryAfter = 60 - (System.currentTimeMillis() / 1000) % 60;
        } else {
            allowed = bucket.tryAcquire(key);
            retryAfter = Math.max(1, bucket.retryAfterSeconds(key));
        }
        if (!allowed) {
            res.setStatus(429);
            res.setHeader("Retry-After", String.valueOf(retryAfter));
            res.setContentType("application/problem+json");
            res.getWriter().write("{\"type\":\"about:blank\",\"title\":\"Too Many Requests\",\"status\":429,\"detail\":\"Rate limit exceeded. Retry after "
                    + retryAfter + " seconds.\"}");
            return;
        }
        chain.doFilter(req, res);
    }
}
