package io.yak.ops.dao.repository.impl;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

/** 密钥从宿主配置注入。密文绑定项目、数据源、插件及配置版本。 */
final class CatalogConfigCodec {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<Map<String, String>> CONFIG = new TypeReference<Map<String, String>>() {
    };

    private final String key;

    CatalogConfigCodec(String key) {
        this.key = key;
    }

    private Cipher cipher(int mode, byte[] iv, long project, long source, String provider, long version)
            throws GeneralSecurityException {
        if (key == null || key.isEmpty()) {
            throw new IllegalStateException("请配置 YAK_OPS_CATALOG_KEY");
        }
        byte[] raw = Base64.getDecoder().decode(key);
        if (raw.length != 32) {
            throw new IllegalStateException("YAK_OPS_CATALOG_KEY 须为 32 字节密钥的 Base64 编码");
        }
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(raw, "AES"), new GCMParameterSpec(128, iv));
        cipher.updateAAD((project + "/" + source + "/" + provider + "/" + version).getBytes(StandardCharsets.UTF_8));
        return cipher;
    }

    String encode(long project, long source, String provider, long version, Map<String, String> config) {
        byte[] iv = new byte[12];
        RANDOM.nextBytes(iv);
        try {
            byte[] encrypted = cipher(Cipher.ENCRYPT_MODE, iv, project, source, provider, version)
                    .doFinal(JSON.writeValueAsBytes(config));
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + encrypted.length)
                    .put(iv).put(encrypted).array());
        } catch (IOException | GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("数据源配置加密失败，请检查密钥配置");
        }
    }

    Map<String, String> decode(long project, long source, String provider, long version, String value) {
        try {
            byte[] payload = Base64.getDecoder().decode(value);
            if (payload.length < 28) {
                throw new IllegalArgumentException();
            }
            byte[] iv = new byte[12];
            ByteBuffer.wrap(payload).get(iv);
            byte[] clear = cipher(Cipher.DECRYPT_MODE, iv, project, source, provider, version)
                    .doFinal(payload, iv.length, payload.length - iv.length);
            return JSON.readValue(clear, CONFIG);
        } catch (GeneralSecurityException | IllegalArgumentException | IOException e) {
            throw new IllegalStateException("数据源配置解密失败，请核对密钥和配置版本");
        }
    }
}
