package com.yichen.drama.media.playback.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yichen.drama.media.playback.entity.PlayLogEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

@Mapper
public interface PlayLogMapper extends BaseMapper<PlayLogEntity> {

    /**
     * 续写会话：位置、时长取历史最大，完播只升不降。
     * 必须带 started_at，否则分区表无法定位到具体分区。
     */
    @Update("""
            UPDATE play_log
            SET last_at          = #{lastAt},
                max_position_sec = GREATEST(max_position_sec, #{positionSec}),
                duration_sec     = GREATEST(duration_sec, #{durationSec}),
                finished         = GREATEST(finished, #{finished})
            WHERE id = #{id}
              AND started_at = #{startedAt}
            """)
    int touch(@Param("id") long id,
              @Param("startedAt") LocalDateTime startedAt,
              @Param("lastAt") LocalDateTime lastAt,
              @Param("positionSec") int positionSec,
              @Param("durationSec") int durationSec,
              @Param("finished") int finished);
}