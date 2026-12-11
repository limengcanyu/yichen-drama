package com.yichen.drama.wallet.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yichen.drama.wallet.entity.RechargeOrderEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface RechargeOrderMapper extends BaseMapper<RechargeOrderEntity> {

    /**
     * 置为已支付：带上 status = 0 条件，重复回调只有一个能改成功。
     * 影响行数为 0 说明已经支付或已关闭，由调用方回读判断。
     */
    @Update("""
            UPDATE recharge_order
            SET status     = 1,
                channel_no = #{channelNo},
                paid_at    = NOW(),
                updated_at = NOW()
            WHERE id = #{id}
              AND status = 0
            """)
    int markPaid(@Param("id") long id, @Param("channelNo") String channelNo);
}
