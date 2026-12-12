package com.yichen.drama.common.security;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yichen.drama.user.entity.AppUserEntity;
import com.yichen.drama.user.mapper.AppUserMapper;
import com.yichen.drama.user.service.UserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 历史明文手机号的一次性回填（P6-05）。
 *
 * <p>迁移脚本没法算 HMAC（MySQL 没有 HMAC 函数，把密钥写进 SQL 更糟），所以放在应用层：
 * 启动后分批扫「摘要为空 且 phone 仍是 11 位手机号」的行，就地加密。
 *
 * <p>几个刻意的选择：
 * <ul>
 *   <li>**幂等**：只认摘要为空的明文行，中途失败重启会接着跑；</li>
 *   <li>**关掉更容易**：默认关闭，local 才开。生产要显式置 `YC_PHONE_BACKFILL=true`
 *       并给足回填窗口，避免每次重启都扫一遍；</li>
 *   <li>**只扫未删用户**：逻辑删的行（含已注销）不会有明文——注销写的是 {@code del:{id}}，
 *       历史遗留的明文行都属于正常用户。</li>
 * </ul>
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class PhoneEncryptionBackfill implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PhoneEncryptionBackfill.class);
    private static final int BATCH = 200;

    private final SecurityProperties props;
    private final AppUserMapper userMapper;
    private final UserService userService;

    public PhoneEncryptionBackfill(SecurityProperties props, AppUserMapper userMapper,
                                   UserService userService) {
        this.props = props;
        this.userMapper = userMapper;
        this.userService = userService;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!props.isBackfillEnabled()) {
            return;
        }
        int total = 0;
        while (true) {
            List<AppUserEntity> rows = userMapper.selectList(new LambdaQueryWrapper<AppUserEntity>()
                    .isNull(AppUserEntity::getPhoneHash)
                    .apply("phone REGEXP '^1[3-9][0-9]{9}$'")
                    .last("LIMIT " + BATCH));
            if (rows.isEmpty()) {
                break;
            }
            for (AppUserEntity row : rows) {
                userService.encryptInPlace(row, row.getPhone());
            }
            total += rows.size();
        }
        if (total > 0) {
            log.info("phone encryption backfill done: {} rows", total);
        }
    }
}