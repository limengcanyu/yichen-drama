package com.yichen.drama.wallet.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yichen.drama.common.api.PageResult;
import com.yichen.drama.content.api.PageParams;
import com.yichen.drama.wallet.api.AccountResp;
import com.yichen.drama.wallet.api.FlowItemResp;
import com.yichen.drama.wallet.domain.CoinBizType;
import com.yichen.drama.wallet.domain.CoinRules;
import com.yichen.drama.wallet.entity.CoinAccountEntity;
import com.yichen.drama.wallet.entity.CoinFlowEntity;
import com.yichen.drama.wallet.mapper.CoinAccountMapper;
import com.yichen.drama.wallet.mapper.CoinFlowMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 金币账户与流水。
 * 铁律（docs/06）：余额只能由流水推导，变动一律「条件更新 + 写流水」，且必须同一事务；
 * 任何地方都不允许 UPDATE balance = 固定新值。
 */
@Service
public class WalletService {

    private static final Logger log = LoggerFactory.getLogger(WalletService.class);

    private final CoinAccountMapper accountMapper;
    private final CoinFlowMapper flowMapper;
    private final long registerGiftCoins;

    public WalletService(CoinAccountMapper accountMapper, CoinFlowMapper flowMapper,
                         @Value("${yichen.drama.wallet.register-gift-coins:60}") long registerGiftCoins) {
        this.accountMapper = accountMapper;
        this.flowMapper = flowMapper;
        this.registerGiftCoins = registerGiftCoins;
    }

    /** 读账户，没有则建一个 0 余额的（老用户升级上来的兜底） */
    @Transactional
    public AccountResp account(long uid) {
        ensureAccount(uid);
        return toAccount(uid);
    }

    public AccountResp toAccount(long uid) {
        CoinAccountEntity entity = accountMapper.selectOne(new LambdaQueryWrapper<CoinAccountEntity>()
                .eq(CoinAccountEntity::getUid, uid)
                .last("limit 1"));
        if (entity == null) {
            return new AccountResp(0L, 0L, 0L);
        }
        return new AccountResp(nullSafe(entity.getBalance()), nullSafe(entity.getTotalEarned()),
                nullSafe(entity.getTotalSpent()));
    }

    /**
     * 入账（充值、赠币共用）：同一业务号只发一次，先看流水再动账户，和扣币对称。
     * 必须在事务里调用，账户与流水要么都成、要么都不成。
     */
    @Transactional
    public boolean grant(long uid, long amount, CoinBizType type, String bizId, String remark) {
        if (amount <= 0) {
            return false;
        }
        if (flowExists(type, bizId)) {
            return false;
        }
        ensureAccount(uid);
        accountMapper.add(uid, amount);
        writeFlow(uid, type, bizId, amount, remark);
        return true;
    }

    /**
     * 注册赠币：每次登录都会调，靠流水的唯一键做到只发一次。
     * biz_id 用 uid，重复调用直接返回 false。
     */
    @Transactional
    public boolean grantRegisterGift(long uid) {
        if (registerGiftCoins <= 0) {
            return false;
        }
        try {
            return grant(uid, registerGiftCoins, CoinBizType.REGISTER_GIFT,
                    CoinRules.giftBizId(uid), "新人见面礼");
        } catch (DuplicateKeyException e) {
            // 并发登录：另一条已经发过了，这里回滚掉即可
            log.debug("register gift already granted uid={}", uid);
            return false;
        }
    }

    /**
     * 账号注销时把余额清零。返回被作废的金额（0 表示本来就没钱）。
     * 必须写一条负数流水，否则对账的 `balance = SUM(amount)` 立刻报差异。
     */
    @Transactional
    public long writeOff(long uid, String remark) {
        ensureAccount(uid);
        Long balance = accountMapper.selectBalance(uid);
        if (balance == null || balance <= 0) {
            return 0L;
        }
        if (accountMapper.writeOff(uid) == 0) {
            return 0L;
        }
        writeFlow(uid, CoinBizType.WRITE_OFF, "delete:" + uid, -balance, remark);
        return balance;
    }

    /** 我的金币流水（倒序分页） */
    public PageResult<FlowItemResp> flows(long uid, PageParams params) {
        long total = nullSafe(flowMapper.selectCount(new LambdaQueryWrapper<CoinFlowEntity>()
                .eq(CoinFlowEntity::getUid, uid)));
        if (total == 0) {
            return PageResult.empty(params.page(), params.size());
        }
        long offset = (long) (params.page() - 1) * params.size();
        List<CoinFlowEntity> rows = flowMapper.selectList(new LambdaQueryWrapper<CoinFlowEntity>()
                .eq(CoinFlowEntity::getUid, uid)
                .orderByDesc(CoinFlowEntity::getCreatedAt)
                .orderByDesc(CoinFlowEntity::getId)
                .last("limit " + params.size() + " offset " + offset));
        return PageResult.of(rows.stream().map(this::toFlowItem).toList(), total,
                params.page(), params.size());
    }

    void ensureAccount(long uid) {
        if (accountMapper.selectBalance(uid) != null) {
            return;
        }
        CoinAccountEntity created = new CoinAccountEntity();
        created.setUid(uid);
        created.setBalance(0L);
        created.setTotalEarned(0L);
        created.setTotalSpent(0L);
        created.setVersion(0L);
        created.setCreatedAt(LocalDateTime.now());
        created.setUpdatedAt(LocalDateTime.now());
        try {
            accountMapper.insert(created);
        } catch (DuplicateKeyException e) {
            log.debug("coin account already exists uid={}", uid);
        }
    }

    boolean flowExists(CoinBizType type, String bizId) {
        Long count = flowMapper.selectCount(new LambdaQueryWrapper<CoinFlowEntity>()
                .eq(CoinFlowEntity::getBizType, type.name())
                .eq(CoinFlowEntity::getBizId, bizId));
        return count != null && count > 0;
    }

    void writeFlow(long uid, CoinBizType type, String bizId, long amount, String remark) {
        CoinFlowEntity flow = new CoinFlowEntity();
        flow.setUid(uid);
        flow.setBizType(type.name());
        flow.setBizId(bizId);
        flow.setAmount(amount);
        flow.setBalanceAfter(nullSafe(accountMapper.selectBalance(uid)));
        flow.setRemark(remark);
        flow.setCreatedAt(LocalDateTime.now());
        flowMapper.insert(flow);
    }

    private FlowItemResp toFlowItem(CoinFlowEntity entity) {
        return new FlowItemResp(
                entity.getId(),
                entity.getBizType(),
                entity.getAmount() == null ? 0L : entity.getAmount(),
                entity.getBalanceAfter() == null ? 0L : entity.getBalanceAfter(),
                entity.getRemark(),
                entity.getCreatedAt() == null ? 0L
                        : entity.getCreatedAt().atZone(java.time.ZoneId.systemDefault())
                        .toInstant().toEpochMilli());
    }

    private long nullSafe(Long value) {
        return value == null ? 0L : value;
    }
}
