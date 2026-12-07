package com.codeatlas.security;

import com.codeatlas.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * AES-256-GCM envelope for provider API keys and GitHub tokens at rest. Key from ENCRYPTION_KEY (base64, 32 bytes).
 * Format: base64( version(1) | iv(12) | ciphertext+tag ).
 */
@Service
public class CryptoService {

    private static final Logger log = LoggerFactory.getLogger(CryptoService.class);
    private static final byte VERSION = 1;
    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();
    private final boolean configured;

    public CryptoService(AppProperties props) {
        String k = props.security().encryptionKey();
        byte[] raw = null;
        if (k != null && !k.isBlank()) {
            try {
                raw = Base64.getDecoder().decode(k.trim());
            } catch (IllegalArgumentException e) {
                raw = null;
            }
            // Accept any high-entropy secret (e.g. a platform-generated value): if it is not exactly 32 base64 bytes,
            // derive the AES-256 key from it with SHA-256. Short secrets are still rejected.
            if ((raw == null || raw.length != 32) && k.trim().length() >= 32) {
                try {
                    raw = java.security.MessageDigest.getInstance("SHA-256").digest(k.trim().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                } catch (java.security.NoSuchAlgorithmException e) {
                    throw new IllegalStateException(e);
                }
            }
        }
        if (raw == null || raw.length != 32) {
            log.warn("ENCRYPTION_KEY missing or not 32 bytes: storing new secrets is disabled until it is configured");
            this.key = null;
            this.configured = false;
        } else {
            this.key = new SecretKeySpec(raw, "AES");
            this.configured = true;
        }
    }

    public boolean configured() {
        return configured;
    }

    public String encrypt(String plaintext) {
        if (!configured) throw new IllegalStateException("Encryption key is not configured");
        try {
            byte[] iv = new byte[12];
            random.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
            byte[] ct = c.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(1 + iv.length + ct.length).put(VERSION).put(iv).put(ct).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Encryption failed", e);
        }
    }

    public String decrypt(String envelope) {
        if (!configured) throw new IllegalStateException("Encryption key is not configured");
        try {
            ByteBuffer b = ByteBuffer.wrap(Base64.getDecoder().decode(envelope));
            if (b.get() != VERSION) throw new IllegalStateException("Unknown envelope version");
            byte[] iv = new byte[12];
            b.get(iv);
            byte[] ct = new byte[b.remaining()];
            b.get(ct);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, iv));
            return new String(c.doFinal(ct), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Decryption failed", e);
        }
    }

    public static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
