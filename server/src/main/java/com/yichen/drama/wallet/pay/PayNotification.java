package com.yichen.drama.wallet.pay;

/**
 * 渠道通知的解析结果（P19-03）。
 *
 * @param orderNo    平台单号（支付宝 out_trade_no）
 * @param channelNo  渠道流水号（支付宝 trade_no），用于对账
 * @param amountCents 实付金额（分），已从渠道单位换算
 * @param paid       渠道是否确认已收款；未成功的状态也会解析出来，只是不发币
 * @param rawStatus  渠道原始状态串，仅用于留痕与排查
 */
public record PayNotification(String orderNo, String channelNo, long amountCents,
                              boolean paid, String rawStatus) {
}