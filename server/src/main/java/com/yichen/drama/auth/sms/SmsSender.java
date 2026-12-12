package com.yichen.drama.auth.sms;

/**
 * 短信发送通道。实现只负责「把验证码送到手机」，频控与校验都在 {@code SmsCodeService}。
 * <p>
 * 失败一律抛 {@code BizException(ErrorCode.SMS_SEND_FAILED)}：上游网关挂了不能算系统异常，
 * 否则接口回 500，前端分不清「重试有用」还是「服务坏了」。
 */
public interface SmsSender {

    void send(String phone, String code);
}