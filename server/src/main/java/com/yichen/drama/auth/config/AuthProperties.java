package com.yichen.drama.auth.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "yichen.drama.auth")
public class AuthProperties {

    private String jwtSecret = "dev-only-change-me-please-32bytes-min";
    private Duration accessTtl = Duration.ofMinutes(15);
    private Duration refreshTtl = Duration.ofDays(30);
    private Sms sms = new Sms();

    public static class Sms {
        private boolean mock = true;
        private boolean returnCode = false;
        private Duration interval = Duration.ofSeconds(60);
        private int dailyLimit = 10;
        private int maxFail = 5;
        private Duration lock = Duration.ofMinutes(10);

        /** HTTP 短信网关地址；mock=false 时必填。 */
        private String url = "";
        /** 网关鉴权令牌，作为 Authorization: Bearer 发送；可为空（内网网关）。 */
        private String token = "";
        /** 请求体模板，占位符 {phone} {content} {code}。 */
        private String body = "{\"phone\":\"{phone}\",\"content\":\"{content}\"}";
        /** 短信正文模板，占位符 {code}。 */
        private String content = "您的验证码是{code}，5 分钟内有效，请勿告诉他人。";
        private Duration timeout = Duration.ofSeconds(3);
        private int retries = 2;

        public boolean isMock() {
            return mock;
        }

        public void setMock(boolean mock) {
            this.mock = mock;
        }

        public boolean isReturnCode() {
            return returnCode;
        }

        public void setReturnCode(boolean returnCode) {
            this.returnCode = returnCode;
        }

        public Duration getInterval() {
            return interval;
        }

        public void setInterval(Duration interval) {
            this.interval = interval;
        }

        public int getDailyLimit() {
            return dailyLimit;
        }

        public void setDailyLimit(int dailyLimit) {
            this.dailyLimit = dailyLimit;
        }

        public int getMaxFail() {
            return maxFail;
        }

        public void setMaxFail(int maxFail) {
            this.maxFail = maxFail;
        }

        public Duration getLock() {
            return lock;
        }

        public void setLock(Duration lock) {
            this.lock = lock;
        }

        public String getUrl() {
            return url;
        }

        public void setUrl(String url) {
            this.url = url;
        }

        public String getToken() {
            return token;
        }

        public void setToken(String token) {
            this.token = token;
        }

        public String getBody() {
            return body;
        }

        public void setBody(String body) {
            this.body = body;
        }

        public String getContent() {
            return content;
        }

        public void setContent(String content) {
            this.content = content;
        }

        public Duration getTimeout() {
            return timeout;
        }

        public void setTimeout(Duration timeout) {
            this.timeout = timeout;
        }

        public int getRetries() {
            return retries;
        }

        public void setRetries(int retries) {
            this.retries = retries;
        }
    }

    public String getJwtSecret() {
        return jwtSecret;
    }

    public void setJwtSecret(String jwtSecret) {
        this.jwtSecret = jwtSecret;
    }

    public Duration getAccessTtl() {
        return accessTtl;
    }

    public void setAccessTtl(Duration accessTtl) {
        this.accessTtl = accessTtl;
    }

    public Duration getRefreshTtl() {
        return refreshTtl;
    }

    public void setRefreshTtl(Duration refreshTtl) {
        this.refreshTtl = refreshTtl;
    }

    public Sms getSms() {
        return sms;
    }

    public void setSms(Sms sms) {
        this.sms = sms;
    }
}
