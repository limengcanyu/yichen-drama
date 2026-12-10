package com.yichen.drama.content.service;

import com.yichen.drama.content.domain.UnlockPolicy;
import com.yichen.drama.content.entity.EpisodeEntity;
import org.springframework.stereotype.Component;

/**
 * P2-03 阶段：没有钱包与解锁表，只有免费集算解锁。
 * P4 换成 DbUnlockPolicy 时删掉本类的 @Component 即可，调用方无感。
 */
@Component
public class FreeEpisodeUnlockPolicy implements UnlockPolicy {

    @Override
    public boolean isUnlocked(Long uid, EpisodeEntity episode) {
        return episode != null && episode.getFree() != null && episode.getFree() == 1;
    }
}
