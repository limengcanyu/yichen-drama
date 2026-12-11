package com.yichen.drama.wallet.service;

import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.content.entity.EpisodeEntity;
import com.yichen.drama.wallet.domain.CoinBizType;
import com.yichen.drama.wallet.domain.CoinRules;
import com.yichen.drama.wallet.entity.UnlockRecordEntity;
import com.yichen.drama.wallet.mapper.CoinAccountMapper;
import com.yichen.drama.wallet.mapper.UnlockRecordMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 真正的扣币事务，单独成 bean 是为了让 UnlockService 能在事务外面接住唯一键冲突：
 * 并发解锁同一集时，一条成功一条回滚，回滚那条再读一次记录按「已解锁」返回。
 */
@Service
public class UnlockTxService {

    private final CoinAccountMapper accountMapper;
    private final UnlockRecordMapper unlockMapper;
    private final WalletService walletService;

    public UnlockTxService(CoinAccountMapper accountMapper, UnlockRecordMapper unlockMapper,
                           WalletService walletService) {
        this.accountMapper = accountMapper;
        this.unlockMapper = unlockMapper;
        this.walletService = walletService;
    }

    @Transactional
    public Outcome unlock(long uid, long dramaId, EpisodeEntity episode, long price) {
        // 1) 条件扣币：影响行数为 0 就是余额不足，不会出现负余额
        if (accountMapper.deduct(uid, price) == 0) {
            throw new BizException(ErrorCode.BALANCE_NOT_ENOUGH);
        }
        // 2) 解锁记录：(uid, episode_id) 唯一，重复即并发重复请求，靠回滚兜住
        UnlockRecordEntity record = new UnlockRecordEntity();
        record.setUid(uid);
        record.setDramaId(dramaId);
        record.setEpisodeId(episode.getId());
        record.setEpisodeNo(episode.getNo());
        record.setCoinPrice(price);
        record.setCreatedAt(LocalDateTime.now());
        unlockMapper.insert(record);
        // 3) 流水：余额快照取扣完后的值，金额记负
        walletService.writeFlow(uid, CoinBizType.EPISODE_UNLOCK,
                CoinRules.unlockBizId(uid, episode.getId()), -price,
                "解锁第" + episode.getNo() + "集");
        long balance = accountMapper.selectBalance(uid) == null ? 0L : accountMapper.selectBalance(uid);
        return new Outcome(price, balance);
    }

    public record Outcome(long cost, long balance) {
    }
}
