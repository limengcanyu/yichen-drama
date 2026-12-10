package com.yichen.drama.media.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yichen.drama.media.entity.TranscodeTaskEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface TranscodeTaskMapper extends BaseMapper<TranscodeTaskEntity> {

    /**
     * 抢占一条待处理任务。SKIP LOCKED 让多个 Worker 并行取任务时不会互相阻塞，
     * 也不会重复取到同一条；必须在事务内调用。
     */
    @Select("""
            SELECT * FROM transcode_task
             WHERE status = 0 AND retry_count < #{maxRetry}
             ORDER BY id
             LIMIT 1
             FOR UPDATE SKIP LOCKED
            """)
    TranscodeTaskEntity claimNext(@Param("maxRetry") int maxRetry);
}