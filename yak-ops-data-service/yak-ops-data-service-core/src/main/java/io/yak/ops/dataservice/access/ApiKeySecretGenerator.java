package io.yak.ops.dataservice.access;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

import org.springframework.stereotype.Component;

import lombok.AllArgsConstructor;
import lombok.Data;

@Component
public class ApiKeySecretGenerator {

    private static final String KEY_PREFIX = "yak_ds_";

    private final SecureRandom secureRandom = new SecureRandom();

    public SecretMaterial create() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        String raw = KEY_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        return new SecretMaterial(raw, raw.substring(0, Math.min(16, raw.length())), hash(raw));
    }

    public String hash(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                String part = Integer.toHexString(b & 0xff);
                if (part.length() == 1) {
                    hex.append('0');
                }
                hex.append(part);
            }
            return hex.toString();
        } catch (Exception exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    @Data
    @AllArgsConstructor
    public static class SecretMaterial {

        private String rawKey;

        private String prefix;

        private String hash;
    }
}