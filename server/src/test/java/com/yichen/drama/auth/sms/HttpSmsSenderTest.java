package com.yichen.drama.auth.sms;

import com.sun.net.httpserver.HttpServer;
import com.yichen.drama.auth.config.AuthProperties;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 打本地 HTTP 桩（JDK 自带 HttpServer，不引第三方），验证「发得出去 / 失败重试 / 全失败报错」。
 */
class HttpSmsSenderTest {

    private static final String PHONE = "13900001234";

    private HttpServer server;
    private final List<String> bodies = new CopyOnWriteArrayList<>();
    private final List<String> auths = new CopyOnWriteArrayList<>();
    private final AtomicInteger status = new AtomicInteger(200);

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/sms", exchange -> {
            bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            String auth = exchange.getRequestHeaders().getFirst("Authorization");
            auths.add(auth == null ? "" : auth);
            byte[] resp = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status.get(), resp.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(resp);
            }
        });
        server.start();
    }

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    private AuthProperties.Sms cfg(String url) {
        AuthProperties props = new AuthProperties();
        AuthProperties.Sms sms = props.getSms();
        sms.setMock(false);
        sms.setUrl(url == null ? null : url.formatted(server.getAddress().getPort()));
        sms.setToken("t-123");
        sms.setTimeout(Duration.ofSeconds(2));
        sms.setRetries(2);
        return sms;
    }

    private HttpSmsSender sender(AuthProperties.Sms sms) {
        AuthProperties props = new AuthProperties();
        props.setSms(sms);
        return new HttpSmsSender(props);
    }

    @Test
    @DisplayName("200 时把手机号与正文发出去，带 Bearer 令牌")
    void sendOk() {
        sender(cfg("http://127.0.0.1:%d/sms")).send(PHONE, "123456");

        assertThat(bodies).hasSize(1);
        assertThat(bodies.get(0)).contains(PHONE).contains("123456").contains("验证码");
        assertThat(auths.get(0)).isEqualTo("Bearer t-123");
    }

    @Test
    @DisplayName("前两次 500、第三次 200：重试后成功，共请求 3 次")
    void retryThenSuccess() {
        status.set(500);
        AtomicInteger count = new AtomicInteger();
        // 第三次开始返回 200
        server.removeContext("/sms");
        server.createContext("/sms", exchange -> {
            bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            int code = count.incrementAndGet() >= 3 ? 200 : 500;
            byte[] resp = "{}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(code, resp.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(resp);
            }
        });

        sender(cfg("http://127.0.0.1:%d/sms")).send(PHONE, "654321");

        assertThat(bodies).hasSize(3);
    }

    @Test
    @DisplayName("一直 500：重试用尽后报 SMS_SEND_FAILED，不是系统错误")
    void allFail() {
        status.set(503);

        assertThatThrownBy(() -> sender(cfg("http://127.0.0.1:%d/sms")).send(PHONE, "000000"))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).errorCode())
                .isEqualTo(ErrorCode.SMS_SEND_FAILED);
        assertThat(bodies).hasSize(3);
    }

    @Test
    @DisplayName("没配网关地址：直接报错，不去发请求")
    void missingUrl() {
        assertThatThrownBy(() -> sender(cfg(null)).send(PHONE, "000000"))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).errorCode())
                .isEqualTo(ErrorCode.SMS_SEND_FAILED);
        assertThat(bodies).isEmpty();
    }

    @Test
    @DisplayName("正文里的引号与换行会被转义，拼出来的还是合法 JSON")
    void escapeContent() {
        AuthProperties.Sms sms = cfg("http://127.0.0.1:%d/sms");
        sms.setContent("验证码\"{code}\"\n请勿泄露");

        sender(sms).send(PHONE, "111111");

        String body = bodies.get(0);
        assertThat(body).doesNotContain("\"\n").contains("\\\"").contains("\\n");
    }

    @Test
    @DisplayName("正文模板留空时用默认模板，仍然带 {code}")
    void defaultContent() {
        AuthProperties.Sms sms = cfg("http://127.0.0.1:%d/sms");
        sms.setContent("");
        sms.setBody("");

        sender(sms).send(PHONE, "222222");

        assertThat(bodies.get(0)).contains("222222").contains("验证码");
    }
}