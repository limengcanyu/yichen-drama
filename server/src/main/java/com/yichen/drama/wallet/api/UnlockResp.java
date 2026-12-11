package com.yichen.drama.wallet.api;

/**
 * 解锁结果。
 * alreadyUnlocked=true 表示这次没扣币（免费集、0 金币集或之前已解锁），前端可直接开播。
 */
public record UnlockResp(
        long dramaId,
        long episodeId,
        int episodeNo,
        boolean unlocked,
        boolean alreadyUnlocked,
        long cost,
        long balance) {
}
