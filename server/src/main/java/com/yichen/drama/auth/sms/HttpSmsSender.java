package com.yichen.drama.auth.sms;

import com.yichen.drama.auth.config.AuthProperties;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

/**
 * 通用 HTTP 短信网关：POST 一段模板化 JSON（或表单），2xx 视为成功。
 * <p>
 * 不绑具体厂商：国内短信服务商与企业自建网关都提供 HTTP 接口，换服务商只改 {@code yichen.drama.auth.sms.*} 配置，
 * 不用重新发版。要接阿里云 / 腾讯云的 RPC 签名接口，实现一个 {@link SmsSender} 即可，频控与校验不用动。
 */
@Component
@ConditionalOnProperty(prefix = "yichen.drama.auth.sms", name = "mock", havingValue = "false")
public class HttpSmsSender implements SmsSender {

    private static final Logger log = LoggerFactory.getLogger(HttpSmsSender.class);
    private static final long RETRY_BACKOFF_MS = 200L;
    static final String DEFAULT_BODY = "{\"phone\":\"{phone}\",\"content\":\"{content}\"}";
    static final String DEFAULT_CONTENT = "您的验证码是{code}，5 分钟内有效，请勿告诉他人。";

    private final AuthProperties.Sms cfg;
    private final HttpClient client;

    public HttpSmsSender(AuthProperties props) {
        this.cfg = props.getSms();
        this.client = HttpClient.newBuilder()
                .connectTimeout(cfg.getTimeout())
                .build();
    }

    @Override
    public void send(String phone, String code) {
        if (cfg.getUrl() == null || cfg.getUrl().isBlank()) {
            throw new BizException(ErrorCode.SMS_SEND_FAILED, "短信通道未配置");
        }
        String contentTemplate = blank(cfg.getContent()) ? DEFAULT_CONTENT : cfg.getContent();
        String bodyTemplate = blank(cfg.getBody()) ? DEFAULT_BODY : cfg.getBody();
        String content = render(contentTemplate, phone, code);
        String body = render(bodyTemplate, phone, code).replace("{content}", escape(content));

        int attempts = Math.max(0, cfg.getRetries()) + 1;
        String lastError = "";
        for (int i = 1; i <= attempts; i++) {
            try {
                HttpResponse<String> resp = client.send(request(body), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (resp.statusCode() / 100 == 2) {
                    log.info("sms sent phone={} attempt={} status={}", mask(phone), i, resp.statusCode());
                    return;
                }
                lastError = "HTTP " + resp.statusCode() + " " + abbreviate(resp.body());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new BizException(ErrorCode.SMS_SEND_FAILED);
            } catch (Exception e) {
                // 超时、连接拒绝、DNS 失败都在这里：重试解决不了配置错误，但值得试一次抖动
                lastError = e.getClass().getSimpleName() + ": " + e.getMessage();
            }
            if (i < attempts) {
                sleep();
            }
        }
        log.warn("sms send failed phone={} attempts={} lastError={}", mask(phone), attempts, lastError);
        throw new BizException(ErrorCode.SMS_SEND_FAILED);
    }

    private HttpRequest request(String body) {
        HttpRequest.Builder b = HttpRequest.newBuilder()
                .uri(URI.create(cfg.getUrl()))
                .timeout(cfg.getTimeout())
                .header("Content-Type", "application/json; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        if (cfg.getToken() != null && !cfg.getToken().isBlank()) {
            b.header("Authorization", "Bearer " + cfg.getToken());
        }
        return b.build();
    }

    /** 只替换 {phone} 与 {code}；{content} 由调用方处理（需要转义）。 */
    static String render(String template, String phone, String code) {
        if (template == null) {
            return "";
        }
        return template.replace("{phone}", phone).replace("{code}", code);
    }

    /** JSON 字符串转义：正文里有中文与标点，直接拼进 body 会破坏结构。 */
    static String escape(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }

    private static void sleep() {
        try {
            Thread.sleep(RETRY_BACKOFF_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static String abbreviate(String s) {
        if (s == null) {
            return "";
        }
        return s.length() <= 120 ? s : s.substring(0, 120) + "…";
    }

    private static String mask(String phone) {
        if (phone == null || phone.length() < 7) {
            return "***";
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}