package com.yichen.drama.user.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yichen.drama.auth.domain.PhoneNumbers;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.infra.storage.ObjectStorage;
import com.yichen.drama.user.api.UserResp;
import com.yichen.drama.user.entity.AppUserEntity;
import com.yichen.drama.user.mapper.AppUserMapper;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;

/** 用户读取与首次登录建档。写操作只在这里，避免各处直接动 app_user。 */
@Service
public class UserService {

    public static final int STATUS_NORMAL = 1;
    public static final int STATUS_BANNED = 2;

    private static final Duration AVATAR_TTL = Duration.ofMinutes(15);

    private final AppUserMapper userMapper;
    private final ObjectStorage storage;

    public UserService(AppUserMapper userMapper, ObjectStorage storage) {
        this.userMapper = userMapper;
        this.storage = storage;
    }

    /** 手机号已存在则返回原记录（含封禁状态），不存在则自动注册。 */
    public AppUserEntity findOrRegister(String phone) {
        AppUserEntity existing = findByPhone(phone);
        if (existing != null) {
            return existing;
        }
        AppUserEntity created = new AppUserEntity();
        created.setPhone(phone);
        created.setNickname(PhoneNumbers.defaultNickname(phone));
        created.setStatus(STATUS_NORMAL);
        created.setDeleted(0);
        created.setCreatedAt(LocalDateTime.now());
        created.setUpdatedAt(LocalDateTime.now());
        created.setLastLoginAt(LocalDateTime.now());
        userMapper.insert(created);
        return created;
    }

    public AppUserEntity findByPhone(String phone) {
        return userMapper.selectOne(new LambdaQueryWrapper<AppUserEntity>()
                .eq(AppUserEntity::getPhone, phone)
                .last("limit 1"));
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
        return new UserResp(user.getId(), user.getNickname(),
                PhoneNumbers.mask(user.getPhone()), avatarUrl);
    }
}