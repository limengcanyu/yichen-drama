package com.yichen.drama.user.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.yichen.drama.auth.service.AuthService;
import com.yichen.drama.auth.service.SmsCodeService;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.infra.storage.ObjectStorage;
import com.yichen.drama.media.playback.entity.PlayRecordEntity;
import com.yichen.drama.media.playback.mapper.PlayRecordMapper;
import com.yichen.drama.user.entity.AppUserEntity;
import com.yichen.drama.user.favorite.entity.FavoriteEntity;
import com.yichen.drama.user.favorite.mapper.FavoriteMapper;
import com.yichen.drama.user.mapper.AppUserMapper;
import com.yichen.drama.wallet.service.WalletService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;

/**
 * 自助注销。
 *
 * 与「删剧」相反：这里删的是人，重点在**删干净个人身份**，同时别把资金凭证与已购内容一起抹掉。
 * 手机号改写成 {@code del:{id}} 占位——号码还给用户（可被重新注册），旧行继续给
 * {@code unlock_record} / {@code coin_flow} 当引用锚点。
 */
@Service
public class UserDeletionService {

    private static final Logger log = LoggerFactory.getLogger(UserDeletionService.class);

    public static final int STATUS_DELETED = UserService.STATUS_DELETED;
    public static final String CONFIRM_TEXT = "注销账号";
    public static final String ANONYMOUS_NICKNAME = "已注销用户";

    private final UserService userService;
    private final SmsCodeService smsCodeService;
    private final WalletService walletService;
    private final AuthService authService;
    private final PlayRecordMapper playRecordMapper;
    private final FavoriteMapper favoriteMapper;
    private final AppUserMapper userMapper;
    private final ObjectStorage storage;

    public UserDeletionService(UserService userService, SmsCodeService smsCodeService,
                               WalletService walletService, AuthService authService,
                               PlayRecordMapper playRecordMapper, FavoriteMapper favoriteMapper,
                               AppUserMapper userMapper, ObjectStorage storage) {
        this.userService = userService;
        this.smsCodeService = smsCodeService;
        this.walletService = walletService;
        this.authService = authService;
        this.playRecordMapper = playRecordMapper;
        this.favoriteMapper = favoriteMapper;
        this.userMapper = userMapper;
        this.storage = storage;
    }

    /** 给当前登录账号发注销验证码；只发给本人手机号，避免被当成发码机。 */
    public String issueCode(long uid) {
        AppUserEntity user = userService.requireById(uid);
        return smsCodeService.issue(requirePlainPhone(user));
    }

    @Transactional
    public void deleteAccount(long uid, String code, String confirm) {
        // 手输确认词：不可逆操作，光点按钮不够
        if (confirm == null || !CONFIRM_TEXT.equals(confirm.trim())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请手输「" + CONFIRM_TEXT + "」确认");
        }

        AppUserEntity user = userService.requireById(uid);
        smsCodeService.verify(requirePlainPhone(user), code);

        String avatarKey = user.getAvatarKey();

        // 1. 观看进度：个人信息，注销即失去用途，物理删
        playRecordMapper.delete(new LambdaQueryWrapper<PlayRecordEntity>()
                .eq(PlayRecordEntity::getUid, uid));
        // 2. 追剧：走全局逻辑删，列表 join 不到剧自然消失
        favoriteMapper.delete(new LambdaQueryWrapper<FavoriteEntity>()
                .eq(FavoriteEntity::getUid, uid));
        // 3. 余额作废：清零 + 负数流水，维持 balance = SUM(amount)
        long writtenOff = walletService.writeOff(uid, "账号注销清零");

        // 4. 匿名化本人记录：号码释放、昵称与头像抹掉、状态置注销
        userMapper.update(null, new LambdaUpdateWrapper<AppUserEntity>()
                .eq(AppUserEntity::getId, uid)
                .set(AppUserEntity::getPhone, deletedPhone(uid))
                .set(AppUserEntity::getPhoneHash, null)
                .set(AppUserEntity::getPhoneCipher, null)
                .set(AppUserEntity::getNickname, ANONYMOUS_NICKNAME)
                .set(AppUserEntity::getAvatarKey, null)
                .set(AppUserEntity::getStatus, STATUS_DELETED)
                .set(AppUserEntity::getDeleted, 1)
                .set(AppUserEntity::getDeletedAt, LocalDateTime.now())
                .set(AppUserEntity::getUpdatedAt, LocalDateTime.now()));

        log.info("account deleted uid={} writtenOff={}", uid, writtenOff);
        afterCommit(() -> {
            // 数据库先落地，再撤销会话与删头像：事务回滚时不能已经把人踢下线
            try {
                authService.logout(uid);
            } catch (RuntimeException e) {
                log.warn("revoke sessions failed after delete, uid={}", uid);
            }
            if (avatarKey != null && !avatarKey.isBlank()) {
                try {
                    storage.delete(avatarKey);
                } catch (RuntimeException e) {
                    log.warn("delete avatar failed, uid={} key={}", uid, avatarKey);
                }
            }
        });
    }

    /** 注销要发/验短信，必须先拿回明文；拿不到说明数据异常，不能静默跳过验证。 */
    private String requirePlainPhone(AppUserEntity user) {
        String phone = userService.plainPhone(user);
        if (phone == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "账号手机号异常，请联系客服");
        }
        return phone;
    }

    /** 占位号码：以 del: 开头，不可能通过手机号格式校验，因此原号可重新注册。 */
    static String deletedPhone(long uid) {
        return "del:" + uid;
    }

    private void afterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }
}