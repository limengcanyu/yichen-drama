package com.yichen.drama.user.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.yichen.drama.auth.domain.PhoneNumbers;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.common.security.PhoneCrypto;
import com.yichen.drama.infra.storage.ObjectStorage;
import com.yichen.drama.user.api.UserResp;
import com.yichen.drama.user.entity.AppUserEntity;
import com.yichen.drama.user.mapper.AppUserMapper;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 用户读取与首次登录建档。写操作只在这里，避免各处直接动 app_user。
 *
 * <p>手机号不以明文入库：检索走 {@code phone_hash}，需要明文时（发短信、客服核对）解密
 * {@code phone_cipher}，{@code phone} 列只是 {@code enc:{id}} / {@code del:{id}} 占位。
 */
@Service
public class UserService {

    public static final int STATUS_NORMAL = 1;
    public static final int STATUS_BANNED = 2;
    public static final int STATUS_DELETED = 3;

    /** 头像和封面一样是常开页面里的缩略图，签名给短了就是一张破图，统一按天级给。 */
    private static final Duration AVATAR_TTL = Duration.ofHours(12);

    private final AppUserMapper userMapper;
    private final ObjectStorage storage;
    private final PhoneCrypto phoneCrypto;

    public UserService(AppUserMapper userMapper, ObjectStorage storage, PhoneCrypto phoneCrypto) {
        this.userMapper = userMapper;
        this.storage = storage;
        this.phoneCrypto = phoneCrypto;
    }

    /** 手机号已存在则返回原记录（含封禁状态），不存在则自动注册。 */
    public AppUserEntity findOrRegister(String phone) {
        AppUserEntity existing = findByPhone(phone);
        if (existing != null) {
            return existing;
        }
        AppUserEntity created = new AppUserEntity();
        // 先写一个临时占位满足 NOT NULL + 唯一索引，拿到自增 id 后再换成 enc:{id}
        created.setPhone("enc:pending:" + UUID.randomUUID());
        created.setPhoneHash(phoneCrypto.hash(phone));
        created.setPhoneCipher(phoneCrypto.encrypt(phone));
        created.setNickname(PhoneNumbers.defaultNickname(phone));
        created.setStatus(STATUS_NORMAL);
        created.setDeleted(0);
        created.setCreatedAt(LocalDateTime.now());
        created.setUpdatedAt(LocalDateTime.now());
        created.setLastLoginAt(LocalDateTime.now());
        userMapper.insert(created);

        String placeholder = placeholder(created.getId());
        AppUserEntity patch = new AppUserEntity();
        patch.setId(created.getId());
        patch.setPhone(placeholder);
        userMapper.updateById(patch);
        created.setPhone(placeholder);
        return created;
    }

    /**
     * 按明文手机号查用户。优先走摘要（命中索引），查不到再兜底明文列——
     * 后者只服务「加密改造前写入、回填任务还没跑到」的历史行，命中后顺手就地加密。
     */
    public AppUserEntity findByPhone(String phone) {
        AppUserEntity byHash = userMapper.selectOne(new LambdaQueryWrapper<AppUserEntity>()
                .eq(AppUserEntity::getPhoneHash, phoneCrypto.hash(phone))
                .last("limit 1"));
        if (byHash != null) {
            return byHash;
        }
        AppUserEntity legacy = userMapper.selectOne(new LambdaQueryWrapper<AppUserEntity>()
                .eq(AppUserEntity::getPhone, phone)
                .last("limit 1"));
        if (legacy != null) {
            encryptInPlace(legacy, phone);
        }
        return legacy;
    }

    /** 把一条历史明文行就地升级为密文 + 摘要。已经加密过的行不会被再次调用。 */
    public void encryptInPlace(AppUserEntity user, String plainPhone) {
        String hash = phoneCrypto.hash(plainPhone);
        String cipher = phoneCrypto.encrypt(plainPhone);
        String placeholder = placeholder(user.getId());
        userMapper.update(null, new LambdaUpdateWrapper<AppUserEntity>()
                .eq(AppUserEntity::getId, user.getId())
                .set(AppUserEntity::getPhone, placeholder)
                .set(AppUserEntity::getPhoneHash, hash)
                .set(AppUserEntity::getPhoneCipher, cipher)
                .set(AppUserEntity::getUpdatedAt, LocalDateTime.now()));
        user.setPhone(placeholder);
        user.setPhoneHash(hash);
        user.setPhoneCipher(cipher);
    }

    /** 后台按 uid 取用户；不存在或已删返回 null，由调用方决定 404 语义。 */
    public AppUserEntity findById(long uid) {
        return userMapper.selectById(uid);
    }

    public AppUserEntity requireById(long uid) {
        AppUserEntity user = userMapper.selectById(uid);
        if (user == null || Integer.valueOf(1).equals(user.getDeleted())) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "用户不存在或已注销");
        }
        return user;
    }

    public void touchLogin(long uid) {
        AppUserEntity patch = new AppUserEntity();
        patch.setId(uid);
        patch.setLastLoginAt(LocalDateTime.now());
        patch.setUpdatedAt(LocalDateTime.now());
        userMapper.updateById(patch);
    }

    public boolean isBanned(AppUserEntity user) {
        return Integer.valueOf(STATUS_BANNED).equals(user.getStatus());
    }

    /**
     * 取明文手机号。已注销、占位行、密文损坏都返回 null——
     * 拿不到号时宁可不发短信、不显示，也不要拿占位串去发。
     */
    public String plainPhone(AppUserEntity user) {
        if (user == null) {
            return null;
        }
        if (Integer.valueOf(STATUS_DELETED).equals(user.getStatus())) {
            return null;
        }
        if (user.getPhoneCipher() != null && !user.getPhoneCipher().isBlank()) {
            return phoneCrypto.decryptOrNull(user.getPhoneCipher());
        }
        // 回填未完成的历史行
        if (PhoneCrypto.isPlainMobile(user.getPhone())) {
            return user.getPhone();
        }
        return null;
    }

    /** 后台展示用的脱敏号；查不到用户（已注销/已删）的 uid 不会出现在结果里。 */
    public Map<Long, String> maskedPhones(Collection<Long> uids) {
        if (uids == null || uids.isEmpty()) {
            return Map.of();
        }
        List<AppUserEntity> users = userMapper.selectBatchIds(uids);
        Map<Long, String> result = new HashMap<>();
        for (AppUserEntity user : users) {
            String plain = plainPhone(user);
            if (plain != null) {
                result.put(user.getId(), PhoneNumbers.mask(plain));
            }
        }
        return result;
    }

    public UserResp toResp(AppUserEntity user) {
        String avatarUrl = null;
        if (user.getAvatarKey() != null && !user.getAvatarKey().isBlank()) {
            try {
                avatarUrl = storage.presignGet(user.getAvatarKey(), AVATAR_TTL);
            } catch (RuntimeException e) {
                // 头像签不出来不该让 /me 整个失败
                avatarUrl = null;
            }
        }
        String plain = plainPhone(user);
        return new UserResp(user.getId(), user.getNickname(),
                plain == null ? null : PhoneNumbers.mask(plain), avatarUrl);
    }

    /** phone 列的占位值：uid 唯一，因此天然满足旧唯一索引。 */
    static String placeholder(long uid) {
        return "enc:" + uid;
    }
}