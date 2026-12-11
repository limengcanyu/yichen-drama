package com.yichen.drama.wallet;

import com.yichen.drama.wallet.domain.PaySignature;
import com.yichen.drama.wallet.domain.RechargePackage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class PaySignatureTest {

    private static final String SECRET = "test-secret";

    @Test
    @DisplayName("签名对同一组参数稳定，换参数就变")
    void signIsStable() {
        String a = PaySignature.sign(SECRET, "YC1", "M1", 600);
        String b = PaySignature.sign(SECRET, "YC1", "M1", 600);
        assertThat(a).isEqualTo(b).hasSize(64);
        assertThat(PaySignature.sign(SECRET, "YC1", "M1", 601)).isNotEqualTo(a);
        assertThat(PaySignature.sign("other", "YC1", "M1", 600)).isNotEqualTo(a);
    }

    @Test
    @DisplayName("验签接受大小写十六进制，拒绝篡改与空签名")
    void verify() {
        String sign = PaySignature.sign(SECRET, "YC1", "M1", 600);
        assertThat(PaySignature.verify(SECRET, "YC1", "M1", 600, sign)).isTrue();
        assertThat(PaySignature.verify(SECRET, "YC1", "M1", 600, sign.toUpperCase())).isTrue();
        assertThat(PaySignature.verify(SECRET, "YC1", "M1", 600, "deadbeef")).isFalse();
        assertThat(PaySignature.verify(SECRET, "YC1", "M1", 600, null)).isFalse();
        assertThat(PaySignature.verify(SECRET, "YC1", "M1", 600, " ")).isFalse();
    }

    @Test
    @DisplayName("单号以 YC 开头，长度固定 22，可读且不重复")
    void orderNo() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 11, 10, 0, 0);
        String a = PaySignature.newOrderNo(now);
        String b = PaySignature.newOrderNo(now);
        assertThat(a).startsWith("YC20261211100000").hasSize(22);
        assertThat(a).isNotEqualTo(b);
    }

    @Test
    @DisplayName("套餐价格 1 分 = 1 金币，套餐 ID 唯一")
    void packages() {
        assertThat(RechargePackage.ALL).hasSize(3);
        assertThat(RechargePackage.ALL).allSatisfy(p -> assertThat(p.coins()).isEqualTo(p.amountCents()));
        assertThat(RechargePackage.of(1).coins()).isEqualTo(600);
        assertThat(RechargePackage.of(99)).isNull();
    }
}
