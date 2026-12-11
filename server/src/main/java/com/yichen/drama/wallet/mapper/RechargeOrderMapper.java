package com.yichen.drama.wallet.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yichen.drama.wallet.entity.RechargeOrderEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface RechargeOrderMapper extends BaseMapper<RechargeOrderEntity> {

    /**
     * 置为已支付：允许 0 待支付与 2 已关闭。
     * 已关闭还能付是故意的——渠道迟到的成功回调意味着钱已经收了，必须发币；
     * 重复回调仍由 status=1 分支与 coin_flow 唯一键兜住。
     */
    @Update("""
            UPDATE recharge_order
            SET status     = 1,
                channel_no = #{channelNo},
                paid_at    = NOW(),
                updated_at = NOW()
            WHERE id = #{id}
              AND status IN (0, 2)
            """)
    int markPaid(@Param("id") long id, @Param("channelNo") String channelNo);

    /**
     * 惰性关单：只关「仍待支付且确实过期」的单，并发下重复调用影响行数会是 0。
     */
    @Update("""
            UPDATE recharge_order
            SET status     = 2,
                updated_at = NOW()
            WHERE id = #{id}
              AND status = 0
              AND expire_at IS NOT NULL
              AND expire_at < NOW()
            """)
    int closeIfExpired(@Param("id") long id);

    /**
     * 批量关单，每次最多 batch 行；返回影响行数，调用方循环到不足 batch 为止。
     * expire_at 为空的历史单不动。
     */
    @Update("""
            UPDATE recharge_order
            SET status     = 2,
                updated_at = NOW()
            WHERE status = 0
              AND expire_at IS NOT NULL
              AND expire_at < NOW()
            ORDER BY expire_at
            LIMIT #{batch}
            """)
    int closeExpiredBatch(@Param("batch") int batch);
}