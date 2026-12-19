package com.flyfish.aicenter.common;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 可逆字段加密：AES-256-GCM。用于 API 密钥落库，密钥由 app.security.field-key 派生。
 * 存储格式：Base64(12 字节 IV || 密文 || 16 字节认证标签)。
 */
@Component
public class SecretCipher {

    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    /** 骨架早期公开过的开发默认值，已作废；仍等于它时拒绝启动。 */
    private static final String REVOKED_DEV_KEY = "flyfish-aicenter-dev-field-key-change-me";
    private static final int MIN_PASSPHRASE_LENGTH = 32;

    public SecretCipher(@Value("${app.security.field-key}") String passphrase) {
        if (passphrase == null || passphrase.isBlank()) {
            throw new IllegalStateException(
                    "app.security.field-key 未配置。请用 start.ps1 启动（自动生成并保管独立密钥），或设置高熵环境变量 AICENTER_FIELD_KEY。");
        }
        if (passphrase.trim().length() < MIN_PASSPHRASE_LENGTH) {
            throw new IllegalStateException("app.security.field-key 长度不足 " + MIN_PASSPHRASE_LENGTH + "，拒绝使用弱口令");
        }
        if (REVOKED_DEV_KEY.equals(passphrase.trim())) {
            throw new IllegalStateException("app.security.field-key 仍为已公开的开发默认值，拒绝启动");
        }
        try {
            byte[] derived = MessageDigest.getInstance("SHA-256")
                    .digest(passphrase.getBytes(StandardCharsets.UTF_8));
            this.key = new SecretKeySpec(derived, "AES");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JDK 缺少 SHA-256", e);
        }
    }

    public String encrypt(String plain) {
        if (plain == null) {
            return null;
        }
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] combined = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(encrypted, 0, combined, iv.length, encrypted.length);
            return Base64.getEncoder().encodeToString(combined);
        } catch (Exception e) {
            throw new IllegalStateException("密钥加密失败", e);
        }
    }

    public String decrypt(String stored) {
        if (stored == null || stored.isBlank()) {
            return null;
        }
        try {
            byte[] combined = Base64.getDecoder().decode(stored);
            if (combined.length <= IV_BYTES) {
                throw new IllegalArgumentException("密文过短");
            }
            byte[] iv = new byte[IV_BYTES];
            System.arraycopy(combined, 0, iv, 0, IV_BYTES);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] plain = cipher.doFinal(combined, IV_BYTES, combined.length - IV_BYTES);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("密钥解密失败，请检查 app.security.field-key 或重新填写 API 密钥", e);
        }
    }
}
