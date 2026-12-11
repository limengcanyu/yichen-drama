package com.yichen.drama.content.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yichen.drama.content.domain.UnlockPolicy;
import com.yichen.drama.content.entity.EpisodeEntity;
import com.yichen.drama.wallet.entity.UnlockRecordEntity;
import com.yichen.drama.wallet.mapper.UnlockRecordMapper;
import org.springframework.stereotype.Component;

/**
 * P3-04 起的解锁判定：免费集恒开，付费集看 unlock_record。
 * 未登录（uid 为空）时付费集一律锁着，不查库。
 */
@Component
public class DbUnlockPolicy implements UnlockPolicy {

    private final UnlockRecordMapper unlockMapper;

    public DbUnlockPolicy(UnlockRecordMapper unlockMapper) {
        this.unlockMapper = unlockMapper;
    }

    @Override
    public boolean isUnlocked(Long uid, EpisodeEntity episode) {
        if (episode == null) {
            return false;
        }
        if (episode.getFree() != null && episode.getFree() == 1) {
            return true;
        }
        if (uid == null) {
            return false;
        }
        Long count = unlockMapper.selectCount(new LambdaQueryWrapper<UnlockRecordEntity>()
                .eq(UnlockRecordEntity::getUid, uid)
                .eq(UnlockRecordEntity::getEpisodeId, episode.getId()));
        return count != null && count > 0;
    }
}
