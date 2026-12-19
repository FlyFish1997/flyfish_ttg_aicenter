package com.flyfish.aicenter.common;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 字段加密的纯单元测试：密钥必须足够强；同一明文两次加密得到不同密文；可正确解密。
 */
class SecretCipherTest {

    private static final String STRONG_KEY = "unit-test-field-key-0123456789-abcdefghij";

    @Test
    void rejectsBlankShortAndRevokedDefaultKeys() {
        assertThatThrownBy(() -> new SecretCipher("")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new SecretCipher(null)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new SecretCipher("too-short-key")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new SecretCipher("flyfish-aicenter-dev-field-key-change-me"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void encryptsWithRandomIvAndRoundTrips() {
        SecretCipher cipher = new SecretCipher(STRONG_KEY);
        String plain = "sk-sensitive-value-1234567890";
        String first = cipher.encrypt(plain);
        String second = cipher.encrypt(plain);
        assertThat(first).isNotEqualTo(second);
        assertThat(first).doesNotContain(plain).doesNotContain("1234567890");
        assertThat(cipher.decrypt(first)).isEqualTo(plain);
        assertThat(cipher.decrypt(second)).isEqualTo(plain);
        assertThat(cipher.encrypt(null)).isNull();
        assertThat(cipher.decrypt(null)).isNull();
    }

    @Test
    void anotherKeyCannotDecrypt() {
        String encrypted = new SecretCipher(STRONG_KEY).encrypt("sk-only-for-first-key");
        SecretCipher other = new SecretCipher("another-strong-field-key-9876543210-zyxwvuts");
        assertThatThrownBy(() -> other.decrypt(encrypted)).isInstanceOf(IllegalStateException.class);
    }
}
