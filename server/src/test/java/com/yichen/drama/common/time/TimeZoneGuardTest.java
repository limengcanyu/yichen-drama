package com.yichen.drama.common.time;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.ZoneId;
import java.util.TimeZone;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 时区守卫：业务时间与数据库会话都按 Asia/Shanghai 计算。
 *
 * <p>MySQL 容器用 {@code --default-time-zone=+08:00}，生产镜像也带 {@code -Duser.timezone=Asia/Shanghai}，
 * 而 CI runner 默认是 UTC。只要测试 JVM 的时区是 UTC，Java 写入的 created_at / expire_at 就会比
 * 库里的 NOW() 少 8 小时：订单超时用例会认为单子还没到期、流水按时间倒序会排错，
 * 报出来的却像业务代码有 bug。这条用例把「测试环境必须与生产同一时区」钉住。
 */
@DisplayName("业务时区一致")
class TimeZoneGuardTest {

    private static final String BUSINESS_ZONE = "Asia/Shanghai";

    @Test
    @DisplayName("JVM 默认时区就是业务时区（由 pom 的 surefire 配置保证）")
    void jvmDefaultZoneIsBusinessZone() {
        assertThat(ZoneId.systemDefault().getId())
                .as("pom.xml 里 surefire 的 -Duser.timezone 丢了？")
                .isEqualTo(BUSINESS_ZONE);
        assertThat(TimeZone.getDefault().getID()).isEqualTo(BUSINESS_ZONE);
    }

    @Test
    @DisplayName("与数据库会话时区（+08:00）同一偏移")
    void offsetMatchesDatabaseSession() {
        int hours = ZoneId.of(BUSINESS_ZONE).getRules().getOffset(java.time.Instant.now()).getTotalSeconds() / 3600;
        assertThat(hours).as("MySQL --default-time-zone=+08:00").isEqualTo(8);
    }
}