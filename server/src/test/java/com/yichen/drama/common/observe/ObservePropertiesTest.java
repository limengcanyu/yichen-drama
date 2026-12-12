package com.yichen.drama.common.observe;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 配置绑定的防御：.env 里留空（YC_ALERT_CRON=）会把空白/ null 绑进来。
 * 这些值一旦生效，轻则告警任务不跑，重则 @Scheduled 启动失败——所以要验证空值被忽略。
 */
class ObservePropertiesTest {

    @Test
    @DisplayName("空白 cron 被忽略，保留默认值")
    void blankCronFallsBack() {
        ObserveProperties props = new ObserveProperties();

        props.setAlertCron("");
        props.setAlertCron("   ");
        props.setAlertCron(null);

        assertThat(props.getAlertCron()).isEqualTo("0 */5 * * * *");

        props.setAlertCron("0 */10 * * * *");
        assertThat(props.getAlertCron()).isEqualTo("0 */10 * * * *");
    }

    @Test
    @DisplayName("null 冷却时间被忽略，不会让冷却判断 NPE")
    void nullCooldownFallsBack() {
        ObserveProperties props = new ObserveProperties();

        props.setAlertCooldown(null);

        assertThat(props.getAlertCooldown()).isEqualTo(Duration.ofMinutes(30));
    }

    @Test
    @DisplayName("webhook 空值统一成空串并去空白")
    void webhookTrimmed() {
        ObserveProperties props = new ObserveProperties();

        props.setAlertWebhook(null);
        assertThat(props.getAlertWebhook()).isEmpty();

        props.setAlertWebhook("  https://im.example.com/hook  ");
        assertThat(props.getAlertWebhook()).isEqualTo("https://im.example.com/hook");
    }
}