package com.codeatlas.gateway.provider;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/** AWS Signature Version 4 for JSON POST requests (no query string), as used by the Bedrock runtime. */
public final class AwsSigV4 {

    private static final DateTimeFormatter AMZ_DATE = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private AwsSigV4() {
    }

    public static Map<String, String> sign(String accessKey, String secretKey, String region, String service, URI uri,
                                           String body, ZonedDateTime now) {
        ZonedDateTime t = now.withZoneSameInstant(ZoneOffset.UTC);
        String amzDate = AMZ_DATE.format(t);
        String date = DATE.format(t);
        String payloadHash = hex(sha256(body.getBytes(StandardCharsets.UTF_8)));
        TreeMap<String, String> canonicalHeaders = new TreeMap<>();
        canonicalHeaders.put("content-type", "application/json");
        canonicalHeaders.put("host", uri.getHost());
        canonicalHeaders.put("x-amz-date", amzDate);
        StringBuilder ch = new StringBuilder();
        canonicalHeaders.forEach((k, v) -> ch.append(k).append(':').append(v.trim()).append('\n'));
        String signedHeaders = String.join(";", canonicalHeaders.keySet());
        String canonicalRequest = "POST\n" + canonicalPath(uri.getRawPath()) + "\n\n" + ch + "\n" + signedHeaders + "\n" + payloadHash;
        String scope = date + "/" + region + "/" + service + "/aws4_request";
        String stringToSign = "AWS4-HMAC-SHA256\n" + amzDate + "\n" + scope + "\n" + hex(sha256(canonicalRequest.getBytes(StandardCharsets.UTF_8)));
        byte[] kDate = hmac(("AWS4" + secretKey).getBytes(StandardCharsets.UTF_8), date);
        byte[] kRegion = hmac(kDate, region);
        byte[] kService = hmac(kRegion, service);
        byte[] kSigning = hmac(kService, "aws4_request");
        String signature = hex(hmac(kSigning, stringToSign));
        Map<String, String> out = new LinkedHashMap<>();
        out.put("X-Amz-Date", amzDate);
        out.put("Authorization", "AWS4-HMAC-SHA256 Credential=" + accessKey + "/" + scope + ", SignedHeaders=" + signedHeaders + ", Signature=" + signature);
        return out;
    }

    /** SigV4 requires each path segment to be URI-encoded again (Bedrock model ids contain ':'). */
    static String canonicalPath(String rawPath) {
        StringBuilder sb = new StringBuilder();
        for (String seg : rawPath.split("/", -1)) {
            if (!sb.isEmpty() || rawPath.startsWith("/")) sb.append('/');
            sb.append(encode(seg));
        }
        String p = sb.toString().replaceFirst("^//", "/");
        return p.isEmpty() ? "/" : p;
    }

    static String encode(String s) {
        StringBuilder sb = new StringBuilder();
        for (byte b : s.getBytes(StandardCharsets.UTF_8)) {
            char c = (char) (b & 0xff);
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-' || c == '_' || c == '.' || c == '~') sb.append(c);
            else sb.append('%').append(String.format("%02X", b & 0xff));
        }
        return sb.toString();
    }

    static byte[] hmac(byte[] key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    static byte[] sha256(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(data);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    static String hex(byte[] b) {
        return HexFormat.of().formatHex(b);
    }
}
