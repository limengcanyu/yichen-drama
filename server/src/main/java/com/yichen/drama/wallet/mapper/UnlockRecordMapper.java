package com.yichen.drama.wallet.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yichen.drama.wallet.entity.UnlockRecordEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface UnlockRecordMapper extends BaseMapper<UnlockRecordEntity> {

    /** 一次查出一批集的解锁状态，避免详情页按集数发 N 次查询 */
    @Select("""
            <script>
            SELECT episode_id FROM unlock_record
            WHERE uid = #{uid}
              AND episode_id IN
              <foreach collection="episodeIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    List<Long> selectUnlockedEpisodeIds(@Param("uid") long uid,
                                        @Param("episodeIds") List<Long> episodeIds);
}
