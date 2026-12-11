package com.yichen.drama.wallet.domain;

/**
 * 金币的纯规则：这里只放能脱离数据库判定的东西，扣币本身靠 SQL 条件更新保证。
 * 金额单位统一是「金币个数」，全程整数，不出现浮点（见 docs/06）。
 */
public final class CoinRules {

    private CoinRules() {
    }

    /** 解锁单集的流水业务号：同一用户同一集只会成功一次 */
    public static String unlockBizId(long uid, long episodeId) {
        return uid + ":" + episodeId;
    }

    /** 注册赠币的流水业务号 */
    public static String giftBizId(long uid) {
        return String.valueOf(uid);
    }

    public static long normalizePrice(Long coinPrice) {
        return coinPrice == null || coinPrice < 0 ? 0L : coinPrice;
    }

    /** 免费集与 0 金币集都算不需要扣币 */
    public static boolean chargeable(boolean free, long price) {
        return !free && price > 0;
    }
}
