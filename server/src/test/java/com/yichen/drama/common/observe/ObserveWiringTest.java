package com.yichen.drama.common.observe;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 装配测试：验证观察模块的类能被 Spring 真正实例化。
 * <p>
 * 起因：RequestStats 有多个构造器时，Spring 不会自动挑唯一带参构造，直接启动失败（No default constructor found）。
 * 单元测试里全是 new，发现不了这类问题，所以这里用 ApplicationContextRunner 真跑一次容器装配。
 */
class ObserveWiringTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(ObserveConfig.class, StatsOnlyConfig.class);

    @Configuration
    @EnableConfigurationProperties(ObserveProperties.class)
    static class StatsOnlyConfig {
    }

    @Test
    @DisplayName("RequestStats 与 MetricsFilter 可以按构造器装配，且窗口取自配置")
    void wiresByConstructor() {
        runner.withPropertyValues("yichen.drama.observe.http-window-minutes=7")
                .withBean(RequestStats.class)
                .withBean(MetricsFilter.class)
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    assertThat(ctx).hasSingleBean(RequestStats.class);
                    assertThat(ctx.getBean(MetricsFilter.class)).isNotNull();
                    // 窗口 7 分钟 → 保留 8 分钟（窗口 +1 冗余）；这里只验证桶按配置生效
                    RequestStats stats = ctx.getBean(RequestStats.class);
                    stats.record(500, 10, 1000);
                    assertThat(stats.window(7).errors()).isEqualTo(1);
                });
    }

    @Test
    @DisplayName("配置留空时观测模块仍能装配（cron/冷却/webhook 回落默认）")
    void toleratesBlankProperties() {
        runner.withPropertyValues(
                        "yichen.drama.observe.alert-cron=",
                        "yichen.drama.observe.alert-cooldown=",
                        "yichen.drama.observe.alert-webhook=  ")
                .withBean(RequestStats.class)
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    ObserveProperties props = ctx.getBean(ObserveProperties.class);
                    assertThat(props.getAlertCron()).isNotBlank();
                    assertThat(props.getAlertCooldown()).isNotNull();
                    assertThat(props.getAlertWebhook()).isEmpty();
                });
    }
}