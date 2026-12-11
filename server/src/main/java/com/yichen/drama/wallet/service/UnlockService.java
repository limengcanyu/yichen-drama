package com.yichen.drama.wallet.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.content.entity.EpisodeEntity;
import com.yichen.drama.content.heat.service.HeatCounter;
import com.yichen.drama.media.play.service.PlayAccessService;
import com.yichen.drama.wallet.api.UnlockResp;
import com.yichen.drama.wallet.entity.UnlockRecordEntity;
import com.yichen.drama.wallet.mapper.CoinAccountMapper;
import com.yichen.drama.wallet.mapper.UnlockRecordMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

/**
 * 解锁编排：校验 → 已解锁/免费直接返回 → 扣币事务。
 * 解锁永久有效，不退款、不因免费集调整而回退（docs/06）。
 */
@Service
public class UnlockService {

    private static final Logger log = LoggerFactory.getLogger(UnlockService.class);

    private final PlayAccessService playAccessService;
    private final UnlockTxService unlockTxService;
    private final UnlockRecordMapper unlockMapper;
    private final CoinAccountMapper accountMapper;
    private final WalletService walletService;
    private final HeatCounter heatCounter;

    public UnlockService(PlayAccessService playAccessService, UnlockTxService unlockTxService,
                         UnlockRecordMapper unlockMapper, CoinAccountMapper accountMapper,
                         WalletService walletService, HeatCounter heatCounter) {
        this.playAccessService = playAccessService;
        this.unlockTxService = unlockTxService;
        this.unlockMapper = unlockMapper;
        this.accountMapper = accountMapper;
        this.walletService = walletService;
        this.heatCounter = heatCounter;
    }

    public UnlockResp unlock(long uid, long dramaId, int episodeNo) {
        PlayAccessService.PlayAccess access = playAccessService.check(dramaId, episodeNo, uid);
        EpisodeEntity episode = access.episode();

        // 免费集、0 金币集、或本来就解锁过：都不扣币
        if (access.unlocked()) {
            return new UnlockResp(dramaId, episode.getId(), episode.getNo(),
                    true, true, 0L, balanceOf(uid));
        }
        if (findRecord(uid, episode.getId()) != null) {
            return new UnlockResp(dramaId, episode.getId(), episode.getNo(),
                    true, true, 0L, balanceOf(uid));
        }

        long price = access.coinPrice();
        if (price <= 0) {
            return new UnlockResp(dramaId, episode.getId(), episode.getNo(),
                    true, true, 0L, balanceOf(uid));
        }

        walletService.account(uid); // 老用户兜底建户，避免扣币影响 0 行被误判成余额不足
        try {
            UnlockTxService.Outcome outcome = unlockTxService.unlock(uid, dramaId, episode, price);
            // 事务已提交，这里才加分；重复解锁走上面的分支，不会进到这一步
            heatCounter.unlock(dramaId);
            return new UnlockResp(dramaId, episode.getId(), episode.getNo(),
                    true, false, outcome.cost(), outcome.balance());
        } catch (DuplicateKeyException e) {
            // 并发重复解锁：另一笔已经成功，本次事务已回滚，按已解锁返回
            log.debug("concurrent unlock uid={} episode={}", uid, episode.getId());
            return new UnlockResp(dramaId, episode.getId(), episode.getNo(),
                    true, true, 0L, balanceOf(uid));
        }
    }

    private UnlockRecordEntity findRecord(long uid, long episodeId) {
        return unlockMapper.selectOne(new LambdaQueryWrapper<UnlockRecordEntity>()
                .eq(UnlockRecordEntity::getUid, uid)
                .eq(UnlockRecordEntity::getEpisodeId, episodeId)
                .last("limit 1"));
    }

    private long balanceOf(long uid) {
        Long balance = accountMapper.selectBalance(uid);
        return balance == null ? 0L : balance;
    }

    /** 详情页批量解锁标记用；空集合直接返回，避免拼出 in () */
    public java.util.Set<Long> unlockedEpisodeIds(long uid, java.util.List<Long> episodeIds) {
        if (episodeIds == null || episodeIds.isEmpty()) {
            return java.util.Set.of();
        }
        return new java.util.HashSet<>(unlockMapper.selectUnlockedEpisodeIds(uid, episodeIds));
    }

    public void ensureAccount(long uid) {
        walletService.account(uid);
    }
}
