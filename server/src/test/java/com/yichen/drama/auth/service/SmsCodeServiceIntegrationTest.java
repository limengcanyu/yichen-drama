package com.yichen.drama.auth.service;

import com.yichen.drama.auth.config.AuthProperties;
import com.yichen.drama.auth.sms.MockSmsSender;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 验证码频控、一次性、失败锁定，打到本地真 Redis（默认不跑）：
 * ./mvnw test -Dyc.it.redis=true -Dtest=SmsCodeServiceIntegrationTest
 */
@EnabledIfSystemProperty(named = "yc.it.redis", matches = "true")
class SmsCodeServiceIntegrationTest {

    private static final String PHONE = "13900009999";

    private static LettuceConnectionFactory factory;
    private static StringRedisTemplate redis;

    private AuthProperties props;
    private SmsCodeService service;

    @BeforeAll
    static void connect() {
        // 默认端口跟 deploy/docker-compose.yml 与 application-local.yml 一致（16391）。
        // 这里曾经写死 16379，宿主端口一改这条 IT 就连不上真 Redis，CI 上整组报
        // RedisConnectionFailureException —— 单测不该自带一份「端口真相」。
        int port = Integer.getInteger("yc.redis.port",
                Integer.parseInt(System.getenv().getOrDefault("REDIS_PORT", "16391")));
        factory = new LettuceConnectionFactory(new RedisStandaloneConfiguration("127.0.0.1", port));
        factory.afterPropertiesSet();
        redis = new StringRedisTemplate(factory);
    }

    @AfterAll
    static void close() {
        if (factory != null) {
            factory.destroy();
        }
    }

    @AfterEach
    void cleanKeys() {
        redis.delete(java.util.List.of(
                "yc:v1:sms:code:" + PHONE,
                "yc:v1:sms:interval:" + PHONE,
                "yc:v1:sms:fail:" + PHONE,
                "yc:v1:sms:lock:" + PHONE));
        redis.keys("yc:v1:sms:daily:" + PHONE + "*").forEach(redis::delete);
    }

    @Test
    @DisplayName("发码后能校验通过，且只能用一次")
    void issueThenVerifyOnce() {
        String code = service().issue(PHONE);

        assertThat(code).hasSize(6);
        assertThatCode(() -> service().verify(PHONE, code)).doesNotThrowAnyException();
        assertThatThrownBy(() -> service().verify(PHONE, code))
                .extracting(e -> ((BizException) e).errorCode())
                .isEqualTo(ErrorCode.SMS_CODE_INVALID);
    }

    @Test
    @DisplayName("同一号码 60 秒内不能重复发码")
    void rateLimitedWithinInterval() {
        SmsCodeService svc = service();
        svc.issue(PHONE);

        assertThatThrownBy(() -> svc.issue(PHONE))
                .extracting(e -> ((BizException) e).errorCode())
                .isEqualTo(ErrorCode.RATE_LIMITED);
    }

    @Test
    @DisplayName("超过当日上限后拒绝发码")
    void dailyLimit() {
        SmsCodeService svc = service();
        props.getSms().setDailyLimit(1);
        svc.issue(PHONE);
        // 把 60 秒频控键删掉，让第二枪只受日上限约束
        redis.delete("yc:v1:sms:interval:" + PHONE);

        assertThatThrownBy(() -> svc.issue(PHONE))
                .extracting(e -> ((BizException) e).errorCode())
                .isEqualTo(ErrorCode.RATE_LIMITED);
    }

    @Test
    @DisplayName("连续错 5 次锁定，锁定期内正确验证码也不放行")
    void lockAfterTooManyFailures() {
        SmsCodeService svc = service();
        String code = svc.issue(PHONE);

        for (int i = 0; i < 4; i++) {
            assertThatThrownBy(() -> svc.verify(PHONE, "000000"))
                    .extracting(e -> ((BizException) e).errorCode())
                    .isEqualTo(ErrorCode.SMS_CODE_INVALID);
        }
        assertThatThrownBy(() -> svc.verify(PHONE, "000000"))
                .extracting(e -> ((BizException) e).errorCode())
                .isEqualTo(ErrorCode.RATE_LIMITED);
        assertThatThrownBy(() -> svc.verify(PHONE, code))
                .extracting(e -> ((BizException) e).errorCode())
                .isEqualTo(ErrorCode.RATE_LIMITED);
    }

    @Test
    @DisplayName("没发过码直接校验按已失效处理")
    void verifyWithoutIssue() {
        assertThatThrownBy(() -> service().verify(PHONE, "123456"))
                .extracting(e -> ((BizException) e).errorCode())
                .isEqualTo(ErrorCode.SMS_CODE_INVALID);
    }

    @Test
    @DisplayName("发送通道失败：不把用户锁在 60 秒频控里，日计数也退回")
    void releaseIntervalWhenSendFails() {
        AuthProperties p = new AuthProperties();
        p.getSms().setMock(true);
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        SmsCodeService svc = new SmsCodeService(redis, p, (phone, code) -> {
            if (calls.incrementAndGet() == 1) {
                throw new BizException(ErrorCode.SMS_SEND_FAILED);
            }
        });

        assertThatThrownBy(() -> svc.issue(PHONE))
                .extracting(e -> ((BizException) e).errorCode())
                .isEqualTo(ErrorCode.SMS_SEND_FAILED);

        // 立刻重试：频控键已被释放，这次能正常发出
        String code = svc.issue(PHONE);
        assertThat(code).hasSize(6);
        String today = java.time.LocalDate.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd"));
        assertThat(redis.opsForValue().get("yc:v1:sms:daily:" + PHONE + ":" + today)).isEqualTo("1");
    }

    private SmsCodeService service() {
        if (service == null) {
            props = new AuthProperties();
            props.getSms().setMock(true);
            props.getSms().setInterval(Duration.ofSeconds(60));
            service = new SmsCodeService(redis, props, new MockSmsSender());
        }
        return service;
    }
}