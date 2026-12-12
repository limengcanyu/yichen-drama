package com.yichen.drama.common.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("P6-05 手机号加解密")
class PhoneCryptoTest {

    private final PhoneCrypto crypto = new PhoneCrypto(new SecurityProperties());

    @Test
    @DisplayName("加密后能解回原文")
    void encryptThenDecrypt() {
        String phone = "13900008888";

        String cipher = crypto.encrypt(phone);

        assertThat(cipher).startsWith("v1.");
        assertThat(cipher).doesNotContain(phone);
        assertThat(crypto.decrypt(cipher)).isEqualTo(phone);
    }

    @Test
    @DisplayName("同一号码两次加密密文不同，但都能解回原文")
    void randomIvPerEncryption() {
        String phone = "13900008888";

        String first = crypto.encrypt(phone);
        String second = crypto.encrypt(phone);

        assertThat(first).isNotEqualTo(second);
        assertThat(crypto.decrypt(first)).isEqualTo(phone);
        assertThat(crypto.decrypt(second)).isEqualTo(phone);
    }

    @Test
    @DisplayName("摘要稳定、64 位十六进制、不同号不同摘要")
    void hashIsStableAndUnique() {
        String a = crypto.hash("13900008888");
        String b = crypto.hash("13900008888");
        String c = crypto.hash("13900008889");

        assertThat(a).isEqualTo(b).matches("[0-9a-f]{64}");
        assertThat(a).isNotEqualTo(c);
        assertThat(a).doesNotContain("13900008888");
    }

    @Test
    @DisplayName("密文被改动一个字符就解不出来（GCM 校验），而不是返回半个号码")
    void tamperedCipherRejected() {
        String cipher = crypto.encrypt("13900008888");
        char last = cipher.charAt(cipher.length() - 1);
        String tampered = cipher.substring(0, cipher.length() - 1) + (last == 'A' ? 'B' : 'A');

        assertThatThrownBy(() -> crypto.decrypt(tampered)).isInstanceOf(IllegalStateException.class);
        assertThat(crypto.decryptOrNull(tampered)).isNull();
    }

    @Test
    @DisplayName("空值、占位串、未知版本不当作密文")
    void rejectsBadFormats() {
        assertThatThrownBy(() -> crypto.decrypt(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> crypto.decrypt("")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> crypto.decrypt("del:123")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> crypto.decrypt("v2.a.b")).isInstanceOf(IllegalArgumentException.class);
        assertThat(crypto.decryptOrNull("enc:1")).isNull();
    }

    @Test
    @DisplayName("只有 11 位大陆手机号才算明文，占位串不算")
    void plainMobileDetection() {
        assertThat(PhoneCrypto.isPlainMobile("13900008888")).isTrue();
        assertThat(PhoneCrypto.isPlainMobile("12800008888")).isFalse();
        assertThat(PhoneCrypto.isPlainMobile("1390000888")).isFalse();
        assertThat(PhoneCrypto.isPlainMobile("139000088889")).isFalse();
        assertThat(PhoneCrypto.isPlainMobile("enc:1")).isFalse();
        assertThat(PhoneCrypto.isPlainMobile("del:1")).isFalse();
        assertThat(PhoneCrypto.isPlainMobile(null)).isFalse();
    }
}