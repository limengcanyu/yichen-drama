package com.yichen.drama.wallet.domain;

/** 金流业务类型，与 coin_flow.biz_type 一一对应；新增类型只增不改。 */
public enum CoinBizType {

    /** 注册赠币：biz_id = uid，天然幂等 */
    REGISTER_GIFT,
    /** 解锁单集：biz_id = uid:episodeId */
    EPISODE_UNLOCK,
    /** 充值发币（P4 接支付后用） */
    RECHARGE,
    /** 注销清零：biz_id = delete:{uid}，amount 为负数，把余额抹平以维持对账等式 */
    WRITE_OFF
}
