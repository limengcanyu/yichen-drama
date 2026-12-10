package com.yichen.drama.media.play.service;

import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.content.domain.ContentStatus;
import com.yichen.drama.content.domain.UnlockPolicy;
import com.yichen.drama.content.entity.DramaEntity;
import com.yichen.drama.content.entity.EpisodeEntity;
import com.yichen.drama.content.mapper.DramaMapper;
import com.yichen.drama.content.mapper.EpisodeMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 放行判定的分支全在 service 里，不打数据库也能测干净。 */
class PlayAccessServiceTest {

    private static final long UID = 1001L;

    private final DramaMapper dramaMapper = mock(DramaMapper.class);
    private final EpisodeMapper episodeMapper = mock(EpisodeMapper.class);

    @Test
    @DisplayName("剧不存在、草稿、下架一律 30001，不区分")
    void dramaChecks() {
        assertThat(code(() -> service((uid, ep) -> true).check(1L, 1, null)))
                .isEqualTo(ErrorCode.DRAMA_NOT_FOUND);

        when(dramaMapper.selectById(1L)).thenReturn(drama(ContentStatus.DRAMA_DRAFT));
        assertThat(code(() -> service((uid, ep) -> true).check(1L, 1, null)))
                .isEqualTo(ErrorCode.DRAMA_NOT_FOUND);

        when(dramaMapper.selectById(1L)).thenReturn(drama(ContentStatus.DRAMA_OFFLINE));
        assertThat(code(() -> service((uid, ep) -> true).check(1L, 1, null)))
                .isEqualTo(ErrorCode.DRAMA_NOT_FOUND);
    }

    @Test
    @DisplayName("分集不存在 30003，已下架 30004，未就绪 50001")
    void episodeChecks() {
        when(dramaMapper.selectById(1L)).thenReturn(drama(ContentStatus.DRAMA_ONLINE));

        assertThat(code(() -> service((uid, ep) -> true).check(1L, 9, null)))
                .isEqualTo(ErrorCode.EPISODE_NOT_FOUND);

        when(episodeMapper.selectOne(any())).thenReturn(episode(ContentStatus.EPISODE_OFFLINE, 0, 0));
        assertThat(code(() -> service((uid, ep) -> true).check(1L, 1, null)))
                .isEqualTo(ErrorCode.EPISODE_OFFLINE);

        when(episodeMapper.selectOne(any())).thenReturn(episode(ContentStatus.EPISODE_PENDING, 0, 0));
        assertThat(code(() -> service((uid, ep) -> true).check(1L, 1, null)))
                .isEqualTo(ErrorCode.TRANSCODING);

        when(episodeMapper.selectOne(any())).thenReturn(episode(ContentStatus.EPISODE_FAILED, 0, 0));
        assertThat(code(() -> service((uid, ep) -> true).check(1L, 1, null)))
                .isEqualTo(ErrorCode.TRANSCODING);
    }

    @Test
    @DisplayName("免费集放行且价格归零，不管策略怎么说")
    void freeEpisodeUnlocked() {
        when(dramaMapper.selectById(1L)).thenReturn(drama(ContentStatus.DRAMA_ONLINE));
        when(episodeMapper.selectOne(any())).thenReturn(episode(ContentStatus.EPISODE_READY, 1, 30));

        PlayAccessService.PlayAccess access = service((uid, ep) -> ep.getFree() == 1).check(1L, 1, null);

        assertThat(access.unlocked()).isTrue();
        assertThat(access.locked()).isFalse();
        assertThat(access.coinPrice()).isZero();
    }

    @Test
    @DisplayName("付费集未解锁：锁定并回原价，匿名也照此返回（由控制器决定 401）")
    void paidEpisodeLocked() {
        when(dramaMapper.selectById(1L)).thenReturn(drama(ContentStatus.DRAMA_ONLINE));
        when(episodeMapper.selectOne(any())).thenReturn(episode(ContentStatus.EPISODE_READY, 0, 30));

        PlayAccessService.PlayAccess access = service((uid, ep) -> ep.getFree() == 1).check(1L, 1, UID);

        assertThat(access.locked()).isTrue();
        assertThat(access.coinPrice()).isEqualTo(30L);
    }

    @Test
    @DisplayName("P4 换上真策略后，已解锁的付费集直接放行")
    void paidEpisodeUnlockedByPolicy() {
        when(dramaMapper.selectById(1L)).thenReturn(drama(ContentStatus.DRAMA_ONLINE));
        when(episodeMapper.selectOne(any())).thenReturn(episode(ContentStatus.EPISODE_READY, 0, 30));

        PlayAccessService.PlayAccess access = service((uid, ep) -> true).check(1L, 1, UID);

        assertThat(access.unlocked()).isTrue();
        assertThat(access.coinPrice()).isZero();
    }

    @Test
    @DisplayName("uid 原样传给策略：匿名是 null，登录是本人")
    void uidPassedToPolicy() {
        when(dramaMapper.selectById(1L)).thenReturn(drama(ContentStatus.DRAMA_ONLINE));
        when(episodeMapper.selectOne(any())).thenReturn(episode(ContentStatus.EPISODE_READY, 0, 30));

        Long[] seen = new Long[2];
        UnlockPolicy policy = (requestUid, episode) -> {
            seen[0] = seen[1];
            seen[1] = requestUid;
            return false;
        };
        PlayAccessService svc = new PlayAccessService(dramaMapper, episodeMapper, policy);
        svc.check(1L, 1, null);
        svc.check(1L, 1, UID);

        assertThat(seen[0]).isNull();
        assertThat(seen[1]).isEqualTo(UID);
    }

    private PlayAccessService service(UnlockPolicy policy) {
        return new PlayAccessService(dramaMapper, episodeMapper, policy);
    }

    private ErrorCode code(Runnable call) {
        try {
            call.run();
        } catch (BizException e) {
            return e.errorCode();
        }
        throw new AssertionError("应当抛 BizException");
    }

    private DramaEntity drama(int status) {
        DramaEntity d = new DramaEntity();
        d.setId(1L);
        d.setStatus(status);
        return d;
    }

    private EpisodeEntity episode(int status, int free, long price) {
        EpisodeEntity e = new EpisodeEntity();
        e.setId(1L);
        e.setDramaId(1L);
        e.setNo(1);
        e.setStatus(status);
        e.setFree(free);
        e.setCoinPrice(price);
        return e;
    }
}