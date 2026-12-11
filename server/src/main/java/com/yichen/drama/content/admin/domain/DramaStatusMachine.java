package com.yichen.drama.content.admin.domain;

import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.content.domain.ContentStatus;

/**
 * 剧与集的状态流转表，见 docs/design/P5-02-剧集上架状态机.md。
 * 只允许表里写过的流转，其余一律 60001，避免出现「草稿直接下架」这类脏状态。
 */
public final class DramaStatusMachine {

    private DramaStatusMachine() {
    }

    /** 上架：草稿或下线 → 上线。 */
    public static void requirePublish(int currentStatus) {
        if (currentStatus != ContentStatus.DRAMA_DRAFT && currentStatus != ContentStatus.DRAMA_OFFLINE) {
            throw new BizException(ErrorCode.CONTENT_STATE_INVALID, "只有草稿或下线状态的剧可以上架");
        }
    }

    /** 下架：只有上线 → 下线。 */
    public static void requireOffline(int currentStatus) {
        if (currentStatus != ContentStatus.DRAMA_ONLINE) {
            throw new BizException(ErrorCode.CONTENT_STATE_INVALID, "只有上线状态的剧可以下架");
        }
    }

    /** 单集下架：只有可播 → 已下架。 */
    public static void requireEpisodeOffline(int currentStatus) {
        if (currentStatus != ContentStatus.EPISODE_READY) {
            throw new BizException(ErrorCode.CONTENT_STATE_INVALID, "只有可播的分集可以下架");
        }
    }

    /** 单集恢复：只有已下架 → 可播。 */
    public static void requireEpisodeOnline(int currentStatus) {
        if (currentStatus != ContentStatus.EPISODE_OFFLINE) {
            throw new BizException(ErrorCode.CONTENT_STATE_INVALID, "只有已下架的分集可以恢复");
        }
    }
}