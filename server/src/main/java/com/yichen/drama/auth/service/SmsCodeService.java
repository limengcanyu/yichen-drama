package com.yichen.drama.auth.service;

import com.yichen.drama.auth.config.AuthProperties;
import com.yichen.drama.auth.sms.SmsSender;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * 短信验证码：发送频控、一次性校验、失败锁定。
 * 真正的发送交给 {@link SmsSender}（Mock 或 HTTP 网关），这里只管「什么时候让发、发了怎么算数」。
 */
@Service
public class SmsCodeService {

    private static final String KEY_CODE = "yc:v1:sms:code:";
    private static final String KEY_INTERVAL = "yc:v1:sms:interval:";
    private static final String KEY_DAILY = "yc:v1:sms:daily:";
    private static final String KEY_FAIL = "yc:v1:sms:fail:";
    private static final String KEY_LOCK = "yc:v1:sms:lock:";

    private static final Duration CODE_TTL = Duration.ofMinutes(5);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final StringRedisTemplate redis;
    private final AuthProperties props;
    private final SmsSender sender;
    private final SecureRandom random = new SecureRandom();

    public SmsCodeService(StringRedisTemplate redis, AuthProperties props, SmsSender sender) {
        this.redis = redis;
        this.props = props;
        this.sender = sender;
    }

    /** 返回验证码；是否回传给前端由配置决定（仅本地联调开）。 */
    public String issue(String phone) {
        AuthProperties.Sms sms = props.getSms();
        String intervalKey = KEY_INTERVAL + phone;
        Boolean acquired = redis.opsForValue()
                .setIfAbsent(intervalKey, "1", sms.getInterval());
        if (Boolean.FALSE.equals(acquired)) {
            throw new BizException(ErrorCode.RATE_LIMITED);
        }

        String dailyKey = KEY_DAILY + phone + ":" + LocalDate.now().format(DAY);
        Long today = redis.opsForValue().increment(dailyKey);
        if (today != null && today == 1L) {
            redis.expire(dailyKey, Duration.ofDays(1));
        }
        if (today != null && today > sms.getDailyLimit()) {
            throw new BizException(ErrorCode.RATE_LIMITED, "今日验证码次数已达上限");
        }

        String code = String.format("%06d", random.nextInt(1_000_000));
        redis.opsForValue().set(KEY_CODE + phone, code, CODE_TTL);
        try {
            send(phone, code);
        } catch (RuntimeException e) {
            // 发不出去就别把用户锁在 60 秒频控里：释放间隔窗口、退回日计数，重新点一次就能重试
            redis.delete(KEY_CODE + phone);
            redis.delete(intervalKey);
            redis.opsForValue().decrement(dailyKey);
            throw e;
        }
        return code;
    }

    /** 校验成功即作废；失败累计到上限则锁定一段时间，防暴力猜码。 */
    public void verify(String phone, String code) {
        AuthProperties.Sms sms = props.getSms();
        if (Boolean.TRUE.equals(redis.hasKey(KEY_LOCK + phone))) {
            throw new BizException(ErrorCode.RATE_LIMITED, "尝试次数过多，请稍后再试");
        }
        String expected = redis.opsForValue().get(KEY_CODE + phone);
        if (expected == null) {
            throw new BizException(ErrorCode.SMS_CODE_INVALID, "验证码已失效，请重新获取");
        }
        if (code == null || !expected.equals(code.trim())) {
            Long fails = redis.opsForValue().increment(KEY_FAIL + phone);
            if (fails != null && fails == 1L) {
                redis.expire(KEY_FAIL + phone, sms.getLock());
            }
            if (fails != null && fails >= sms.getMaxFail()) {
                redis.opsForValue().set(KEY_LOCK + phone, "1", sms.getLock());
                redis.delete(KEY_FAIL + phone);
                throw new BizException(ErrorCode.RATE_LIMITED, "尝试次数过多，请稍后再试");
            }
            throw new BizException(ErrorCode.SMS_CODE_INVALID);
        }
        redis.delete(KEY_CODE + phone);
        redis.delete(KEY_FAIL + phone);
    }

    public boolean returnCodeToClient() {
        return props.getSms().isReturnCode();
    }

    public Duration codeTtl() {
        return CODE_TTL;
    }

    private void send(String phone, String code) {
        sender.send(phone, code);
    }
}