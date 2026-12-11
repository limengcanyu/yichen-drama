package com.yichen.drama.content.admin;

import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.content.admin.domain.DramaStatusMachine;
import com.yichen.drama.content.domain.ContentStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 状态机：只放行文档里画过的箭头，其余一律 60001。 */
@DisplayName("P5-02 剧集状态机")
class DramaStatusMachineTest {

    @Test
    @DisplayName("草稿和下线都能上架")
    void publishAllowsDraftAndOffline() {
        DramaStatusMachine.requirePublish(ContentStatus.DRAMA_DRAFT);
        DramaStatusMachine.requirePublish(ContentStatus.DRAMA_OFFLINE);
    }

    @Test
    @DisplayName("已上线的剧不能再上架")
    void publishRejectsOnline() {
        assertStateInvalid(() -> DramaStatusMachine.requirePublish(ContentStatus.DRAMA_ONLINE));
    }

    @Test
    @DisplayName("只有上线能下架，草稿不能直接下架")
    void offlineOnlyFromOnline() {
        DramaStatusMachine.requireOffline(ContentStatus.DRAMA_ONLINE);
        assertStateInvalid(() -> DramaStatusMachine.requireOffline(ContentStatus.DRAMA_DRAFT));
        assertStateInvalid(() -> DramaStatusMachine.requireOffline(ContentStatus.DRAMA_OFFLINE));
    }

    @Test
    @DisplayName("只有可播能下架，待转码不行")
    void episodeOfflineOnlyFromReady() {
        DramaStatusMachine.requireEpisodeOffline(ContentStatus.EPISODE_READY);
        assertStateInvalid(() -> DramaStatusMachine.requireEpisodeOffline(ContentStatus.EPISODE_PENDING));
        assertStateInvalid(() -> DramaStatusMachine.requireEpisodeOffline(ContentStatus.EPISODE_OFFLINE));
    }

    @Test
    @DisplayName("只有已下架能恢复，其余不行")
    void episodeOnlineOnlyFromOffline() {
        DramaStatusMachine.requireEpisodeOnline(ContentStatus.EPISODE_OFFLINE);
        assertStateInvalid(() -> DramaStatusMachine.requireEpisodeOnline(ContentStatus.EPISODE_READY));
        assertStateInvalid(() -> DramaStatusMachine.requireEpisodeOnline(ContentStatus.EPISODE_FAILED));
    }

    private void assertStateInvalid(Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOf(BizException.class)
                .satisfies(e -> org.assertj.core.api.Assertions
                        .assertThat(((BizException) e).errorCode()).isEqualTo(ErrorCode.CONTENT_STATE_INVALID));
    }
}