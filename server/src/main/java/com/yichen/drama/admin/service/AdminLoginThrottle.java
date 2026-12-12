package com.yichen.drama.admin.service;

import com.yichen.drama.admin.config.AdminProperties;
import com.yichen.drama.admin.domain.AdminLoginRules;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;

/**
 * 后台登录失败节流：按用户名累计失败次数，达阈值锁一段时间。
 * Redis 不可用时 fail-open（只 warn），内部系统可用性优先，不能让节流组件把所有人挡在门外。
 */
@Component
public class AdminLoginThrottle {

    private static final Logger log = LoggerFactory.getLogger(AdminLoginThrottle.class);

    private final StringRedisTemplate redis;
    private final AdminProperties props;

    public AdminLoginThrottle(StringRedisTemplate redis, AdminProperties props) {
        this.redis = redis;
        this.props = props;
    }

    /** 锁定期内一律拒登，密码正确也不行。 */
    public void requireNotLocked(String username) {
        String clientIp = clientIp();
        Duration lock = props.getLoginLock();
        try {
            if (Boolean.TRUE.equals(redis.hasKey(AdminLoginRules.lockKey(username)))) {
                log.warn("admin login blocked, username={} ip={} reason=locked", username, clientIp);
                throw new BizException(ErrorCode.ADMIN_LOGIN_LOCKED,
                        "登录失败次数过多，" + AdminLoginRules.lockHint(lock));
            }
        } catch (BizException e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("admin login throttle unavailable, skip lock check: {}", e.toString());
        }
    }

    /** 记一次失败；达到阈值时写锁键并返回 true（Redis 不可用时返回 false）。 */
    public boolean onFailure(String username) {
        String clientIp = clientIp();
        int maxFail = Math.max(1, props.getLoginMaxFail());
        Duration lock = props.getLoginLock();
        try {
            String failKey = AdminLoginRules.failKey(username);
            Long fails = redis.opsForValue().increment(failKey);
            if (fails == null) {
                return false;
            }
            if (fails == 1L) {
                redis.expire(failKey, lock);
            }
            if (fails >= maxFail) {
                redis.opsForValue().set(AdminLoginRules.lockKey(username), "1", lock);
                redis.delete(failKey);
                log.warn("admin login locked, username={} ip={} fails={} lock={}",
                        username, clientIp, fails, lock);
                return true;
            }
            return false;
        } catch (RuntimeException e) {
            log.warn("admin login throttle unavailable, skip failure count: {}", e.toString());
            return false;
        }
    }

    /** 登录成功或超管重置密码后清零。 */
    public void clear(String username) {
        try {
            redis.delete(AdminLoginRules.failKey(username));
            redis.delete(AdminLoginRules.lockKey(username));
        } catch (RuntimeException e) {
            log.warn("admin login throttle unavailable, skip clear: {}", e.toString());
        }
    }

    private String clientIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            HttpServletRequest request = attributes.getRequest();
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                return forwarded.split(",")[0].trim();
            }
            return request.getRemoteAddr();
        }
        return "";
    }
}
