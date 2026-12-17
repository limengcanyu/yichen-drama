package com.yichen.drama.wallet.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 支付宝开放平台配置（P19-03）。没有 appId 时保持 enabled=false：
 * 下单不带支付宝参数，通知入口回 failure，服务照常启动。
 */
@ConfigurationProperties(prefix = "yichen.drama.pay.alipay")
public class AlipayProperties {

    private boolean enabled = false;
    private String appId = "";
    /** 应用私钥（PKCS8 PEM），只出现在服务端配置里，不下发 */
    private String privateKey = "";
    /** 支付宝公钥（X509 PEM），用于验异步通知 */
    private String publicKey = "";
    /** 沙箱/正式网关，仅用于文档与未来查单 */
    private String gateway = "https://openapi-sandbox.dl.alipaydev.com/gateway.do";
    /** 异步通知地址，必须是公网可达的 https */
    private String notifyUrl = "";
    /** 商品标题前缀，订单里拼上套餐名 */
    private String subjectPrefix = "易宸短剧金币";

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getAppId() {
        return appId;
    }

    public void setAppId(String appId) {
        this.appId = appId;
    }

    public String getPrivateKey() {
        return privateKey;
    }

    public void setPrivateKey(String privateKey) {
        this.privateKey = privateKey;
    }

    public String getPublicKey() {
        return publicKey;
    }

    public void setPublicKey(String publicKey) {
        this.publicKey = publicKey;
    }

    public String getGateway() {
        return gateway;
    }

    public void setGateway(String gateway) {
        this.gateway = gateway;
    }

    public String getNotifyUrl() {
        return notifyUrl;
    }

    public void setNotifyUrl(String notifyUrl) {
        this.notifyUrl = notifyUrl;
    }

    public String getSubjectPrefix() {
        return subjectPrefix;
    }

    public void setSubjectPrefix(String subjectPrefix) {
        this.subjectPrefix = subjectPrefix;
    }

    /** 配置齐了才算真的可用，只开开关不填密钥等于没配 */
    public boolean ready() {
        return enabled && !appId.isBlank() && !privateKey.isBlank() && !publicKey.isBlank();
    }
}