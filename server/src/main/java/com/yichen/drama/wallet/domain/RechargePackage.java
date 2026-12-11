package com.yichen.drama.wallet.domain;

/**
 * 充值套餐。当前定价 1 分 = 1 金币（1 元 = 100 金币），一集 30 金币约 0.3 元。
 * 套餐写死在代码里而不是配置表，是为了让「价格」和「代码评审」绑在一起；
 * 等运营要改价再上配置表 + 后台。
 */
public record RechargePackage(int id, long coins, long amountCents, String label) {

    public static final java.util.List<RechargePackage> ALL = java.util.List.of(
            new RechargePackage(1, 600, 600, "600 金币"),
            new RechargePackage(2, 1800, 1800, "1800 金币"),
            new RechargePackage(3, 3000, 3000, "3000 金币"));

    public static RechargePackage of(int id) {
        return ALL.stream().filter(p -> p.id() == id).findFirst().orElse(null);
    }
}
