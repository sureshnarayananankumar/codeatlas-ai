package com.codeatlas.security;

import com.codeatlas.config.AppProperties;
import com.codeatlas.gateway.provider.StructuredOutput;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecurityPrimitivesTest {

    static AppProperties props(String jwt, String enc) {
        return new AppProperties(new AppProperties.Security(jwt, enc, 30, 12, "http://localhost:4200", 120, 30, 20, ""),
                new AppProperties.Demo(false, "a@x", null, "d@x", null, 10, 10),
                new AppProperties.Providers(null, "m", "e", null, null, null, null, null, null, "us-east-1", 30),
                new AppProperties.Integrations(false, false, null),
                new AppProperties.Agents(12, 30, 2, 60000, 300, 900, 3));
    }

    final JwtService jwt = new JwtService(props("unit-test-secret-that-is-long-enough-123456", null));

    @Test
    void jwtRoundTripAndTypeCheck() {
        UUID u = UUID.randomUUID(), t = UUID.randomUUID();
        String access = jwt.issueAccess(u, t, "a@b.c", Role.DEVELOPER);
        JwtService.Claims c = jwt.verify(access, "access");
        assertNotNull(c);
        assertEquals(u, c.userId());
        assertEquals(Role.DEVELOPER, c.role());
        assertNull(jwt.verify(access, "refresh"), "access token must not be usable as refresh token");
    }

    @Test
    void jwtRejectsTamperingAndExpiry() {
        UUID u = UUID.randomUUID();
        String token = jwt.issueAccess(u, UUID.randomUUID(), "a@b.c", Role.VIEWER);
        String[] p = token.split("\\.");
        String forgedPayload = Base64.getUrlEncoder().withoutPadding().encodeToString(
                new String(Base64.getUrlDecoder().decode(p[1])).replace("VIEWER", "ADMIN").getBytes());
        assertNull(jwt.verify(p[0] + "." + forgedPayload + "." + p[2], "access"));
        assertNull(jwt.verify("garbage", "access"));
        String expired = jwt.issue(u, UUID.randomUUID(), "a@b.c", Role.ADMIN, "access", Instant.now().minusSeconds(5));
        assertNull(jwt.verify(expired, "access"));
        JwtService other = new JwtService(props("another-secret-that-is-also-long-enough-xx", null));
        assertNull(other.verify(token, "access"));
    }

    @Test
    void cryptoRoundTripUsesRandomIv() {
        String key = Base64.getEncoder().encodeToString(new byte[32]);
        CryptoService c = new CryptoService(props("x".repeat(40), key));
        assertTrue(c.configured());
        String a = c.encrypt("ghp_example");
        String b = c.encrypt("ghp_example");
        assertNotEquals(a, b);
        assertEquals("ghp_example", c.decrypt(a));
        String tampered = a.substring(0, a.length() - 4) + (a.endsWith("AAAA") ? "BBBB" : "AAAA");
        assertThrows(IllegalStateException.class, () -> c.decrypt(tampered));
        assertFalse(new CryptoService(props("x".repeat(40), null)).configured());
    }

    @Test
    void platformGeneratedSecretIsAcceptedButShortSecretIsNot() {
        CryptoService derived = new CryptoService(props("x".repeat(40), "Zq3k9TnV8wLp2RcY7mHs4BdX6fJu1GaE0oNi5KtW"));
        assertTrue(derived.configured());
        assertEquals("secret", derived.decrypt(derived.encrypt("secret")));
        assertFalse(new CryptoService(props("x".repeat(40), "too-short")).configured());
    }

    @Test
    void rolesAreOrderedAndDemoIsIsolated() {
        assertTrue(Role.ADMIN.atLeast(Role.MAINTAINER));
        assertFalse(Role.VIEWER.atLeast(Role.DEVELOPER));
        assertFalse(Role.DEMO.atLeast(Role.DEMO));
        assertFalse(Role.DEMO.atLeast(Role.VIEWER));
    }

    @Test
    void structuredOutputValidationAndToolCalls() {
        Map<String, Object> schema = Map.of("type", "object", "required", List.of("severity", "labels"),
                "properties", Map.of("severity", Map.of("type", "string", "enum", List.of("low", "high")), "labels", Map.of("type", "array")));
        assertTrue(StructuredOutput.validate("```json\n{\"severity\":\"high\",\"labels\":[\"bug\"]}\n```", schema).valid());
        StructuredOutput.Validation bad = StructuredOutput.validate("{\"severity\":\"urgent\"}", schema);
        assertFalse(bad.valid());
        assertEquals(2, bad.errors().size());
        assertFalse(StructuredOutput.validate("not json", schema).valid());
        var tools = List.of(new StructuredOutput.ToolSpec("search", "s", Map.of()));
        var calls = StructuredOutput.parseToolCalls("{\"tool_calls\":[{\"name\":\"search\",\"arguments\":{\"q\":\"x\"}}]}", tools);
        assertEquals("x", calls.get(0).arguments().get("q"));
        assertThrows(IllegalArgumentException.class, () -> StructuredOutput.parseToolCalls("{\"tool_calls\":[{\"name\":\"rm\"}]}", tools));
    }
}
