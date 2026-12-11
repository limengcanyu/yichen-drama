package com.yichen.drama.auth.service;

import com.yichen.drama.auth.api.LoginResp;
import com.yichen.drama.auth.config.AuthProperties;
import com.yichen.drama.auth.domain.JwtProvider;
import com.yichen.drama.auth.domain.PhoneNumbers;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.user.entity.AppUserEntity;
import com.yichen.drama.user.service.UserService;
import com.yichen.drama.wallet.service.WalletService;
import io.jsonwebtoken.Claims;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;

/**
 * 登录与令牌生命周期。
 * refresh 走「一次性轮换」：每次刷新作废旧 jti 并下发新的，
 * 服务端只认 Redis 里存在的 jti，因此令牌可撤销（封号、改密码、退出登录）。
 */
@Service
public class AuthService {

    private static final String KEY_REFRESH = "yc:v1:auth:refresh:";

    private final SmsCodeService smsCodeService;
    private final UserService userService;
    private final JwtProvider jwtProvider;
    private final StringRedisTemplate redis;
    private final AuthProperties props;
    private final WalletService walletService;

    public AuthService(SmsCodeService smsCodeService, UserService userService,
                       JwtProvider jwtProvider, StringRedisTemplate redis, AuthProperties props,
                       WalletService walletService) {
        this.smsCodeService = smsCodeService;
        this.userService = userService;
        this.jwtProvider = jwtProvider;
        this.redis = redis;
        this.props = props;
        this.walletService = walletService;
    }

    public LoginResp login(String rawPhone, String code) {
        String phone = PhoneNumbers.require(rawPhone);
        smsCodeService.verify(phone, code);

        AppUserEntity user = userService.findOrRegister(phone);
        if (userService.isBanned(user)) {
            throw new BizException(ErrorCode.ACCOUNT_BANNED);
        }
        userService.touchLogin(user.getId());
        // 新人赠币：每次登录都调，靠流水唯一键保证只发一次
        walletService.grantRegisterGift(user.getId());
        return issuePair(user.getId());
    }

    public LoginResp refresh(String refreshToken) {
        Claims claims;
        try {
            claims = jwtProvider.parseRefresh(refreshToken);
        } catch (BizException e) {
            throw new BizException(ErrorCode.TOKEN_EXPIRED, "登录已过期，请重新登录");
        }
        long uid = jwtProvider.uidOf(claims);
        String jti = claims.getId();
        String key = KEY_REFRESH + uid;

        Boolean member = redis.opsForHash().hasKey(key, jti);
        if (!Boolean.TRUE.equals(member)) {
            // 已轮换过或已撤销：可能被盗用，把该用户所有 refresh 全部作废
            redis.delete(key);
            throw new BizException(ErrorCode.TOKEN_EXPIRED, "登录已过期，请重新登录");
        }

        AppUserEntity user = userService.requireById(uid);
        if (userService.isBanned(user)) {
            redis.delete(key);
            throw new BizException(ErrorCode.ACCOUNT_BANNED);
        }

        redis.opsForHash().delete(key, jti);
        return issuePair(uid);
    }

    public void logout(long uid) {
        redis.delete(KEY_REFRESH + uid);
    }

    private LoginResp issuePair(long uid) {
        JwtProvider.IssuedToken access = jwtProvider.issueAccess(uid);
        JwtProvider.IssuedToken refresh = jwtProvider.issueRefresh(uid);

        String key = KEY_REFRESH + uid;
        redis.opsForHash().put(key, refresh.jti(), String.valueOf(Instant.now().getEpochSecond()));
        redis.expire(key, props.getRefreshTtl());
        // 顺手清理过期会话，避免同设备反复登录把 hash 撑大
        trim(key, refresh.jti());

        AppUserEntity user = userService.requireById(uid);
        return new LoginResp(access.value(), refresh.value(), access.ttlSeconds(),
                userService.toResp(user));
    }

    /** hash 里最多保留最近 20 个会话，多设备足够用。 */
    private void trim(String key, String keepJti) {
        Long size = redis.opsForHash().size(key);
        if (size == null || size <= 20) {
            return;
        }
        var entries = redis.<String, String>opsForHash().entries(key);
        entries.entrySet().stream()
                .filter(e -> !e.getKey().equals(keepJti))
                .sorted(java.util.Comparator.comparing(e -> Long.parseLong(e.getValue())))
                .limit(size - 20)
                .forEach(e -> redis.opsForHash().delete(key, e.getKey()));
    }
}