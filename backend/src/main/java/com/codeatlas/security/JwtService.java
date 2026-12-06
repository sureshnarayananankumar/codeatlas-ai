package com.codeatlas.security;

import com.codeatlas.config.AppProperties;
import com.codeatlas.engine.json.Json;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Compact HS256 JWT implementation (RFC 7519) with expiry, issuer and token-type checks.
 * The secret comes from JWT_SECRET (min 32 bytes); if absent an ephemeral random key is generated and a warning
 * is logged (tokens then do not survive restarts), so a misconfigured deployment never runs with a known key.
 */
@Service
public class JwtService {

    private static final Logger log = LoggerFactory.getLogger(JwtService.class);
    private static final String ISSUER = "codeatlas";
    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64D = Base64.getUrlDecoder();

    private final byte[] key;
    private final AppProperties props;

    public JwtService(AppProperties props) {
        this.props = props;
        String secret = props.security().jwtSecret();
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            log.warn("JWT_SECRET missing or shorter than 32 bytes: using an ephemeral signing key");
            byte[] k = new byte[48];
            new SecureRandom().nextBytes(k);
            this.key = k;
        } else {
            this.key = secret.getBytes(StandardCharsets.UTF_8);
        }
    }

    public record Claims(UUID userId, UUID tenantId, String email, Role role, String type, Instant expiresAt) {
    }

    public String issueAccess(UUID userId, UUID tenantId, String email, Role role) {
        return issue(userId, tenantId, email, role, "access", Instant.now().plusSeconds(props.security().accessTokenMinutes() * 60L));
    }

    public String issueRefresh(UUID userId, UUID tenantId, String email, Role role) {
        return issue(userId, tenantId, email, role, "refresh", Instant.now().plusSeconds(props.security().refreshTokenHours() * 3600L));
    }

    String issue(UUID userId, UUID tenantId, String email, Role role, String type, Instant exp) {
        Map<String, Object> header = Map.of("alg", "HS256", "typ", "JWT");
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("iss", ISSUER);
        claims.put("sub", userId.toString());
        claims.put("tid", tenantId.toString());
        claims.put("email", email);
        claims.put("role", role.name());
        claims.put("typ", type);
        claims.put("iat", Instant.now().getEpochSecond());
        claims.put("exp", exp.getEpochSecond());
        claims.put("jti", UUID.randomUUID().toString());
        String h = B64.encodeToString(Json.write(header).getBytes(StandardCharsets.UTF_8));
        String p = B64.encodeToString(Json.write(claims).getBytes(StandardCharsets.UTF_8));
        return h + "." + p + "." + B64.encodeToString(sign(h + "." + p));
    }

    /** @return claims, or null if the token is malformed, tampered, expired or of the wrong type. */
    public Claims verify(String token, String expectedType) {
        try {
            String[] parts = token.split("\\.");
            if (parts.length != 3) return null;
            Map<String, Object> header = Json.parseObject(new String(B64D.decode(parts[0]), StandardCharsets.UTF_8));
            if (!"HS256".equals(header.get("alg"))) return null;
            byte[] expected = sign(parts[0] + "." + parts[1]);
            if (!MessageDigest.isEqual(expected, B64D.decode(parts[2]))) return null;
            Map<String, Object> c = Json.parseObject(new String(B64D.decode(parts[1]), StandardCharsets.UTF_8));
            if (!ISSUER.equals(c.get("iss")) || !expectedType.equals(c.get("typ"))) return null;
            long exp = ((Number) c.get("exp")).longValue();
            if (Instant.now().getEpochSecond() >= exp) return null;
            return new Claims(UUID.fromString((String) c.get("sub")), UUID.fromString((String) c.get("tid")),
                    (String) c.get("email"), Role.valueOf((String) c.get("role")), expectedType, Instant.ofEpochSecond(exp));
        } catch (RuntimeException e) {
            return null;
        }
    }

    private byte[] sign(String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
