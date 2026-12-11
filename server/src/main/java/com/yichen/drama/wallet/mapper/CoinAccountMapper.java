package com.yichen.drama.wallet.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yichen.drama.wallet.entity.CoinAccountEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface CoinAccountMapper extends BaseMapper<CoinAccountEntity> {

    /** 扣币：条件更新，绝不「读出来减一减再写回」。影响行数为 0 就是余额不足。 */
    @Update("""
            UPDATE coin_account
            SET balance      = balance - #{amount},
                total_spent  = total_spent + #{amount},
                version      = version + 1,
                updated_at   = NOW()
            WHERE uid = #{uid}
              AND balance >= #{amount}
            """)
    int deduct(@Param("uid") long uid, @Param("amount") long amount);

    @Update("""
            UPDATE coin_account
            SET balance      = balance + #{amount},
                total_earned = total_earned + #{amount},
                version      = version + 1,
                updated_at   = NOW()
            WHERE uid = #{uid}
            """)
    int add(@Param("uid") long uid, @Param("amount") long amount);

    @Select("SELECT balance FROM coin_account WHERE uid = #{uid}")
    Long selectBalance(@Param("uid") long uid);

    /**
     * 注销清零：余额并入 total_spent 后归零。条件里带 balance &gt; 0，
     * 并发重复调用只有一次能命中，返回 0 就不再写流水。
     */
    @Update("""
            UPDATE coin_account
            SET total_spent = total_spent + balance,
                balance     = 0,
                version     = version + 1,
                updated_at  = NOW()
            WHERE uid = #{uid}
              AND balance > 0
            """)
    int writeOff(@Param("uid") long uid);
}
