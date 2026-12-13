package com.yichen.drama.insight.admin.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 漏斗取数：每一步只取「去重 uid」，交集在 Service 里做。
 * 每一步都带 drama_id 与时间区间，走各自的时间索引；匿名（uid = 0）在这里就排除。
 */
@Mapper
public interface FunnelMapper {

    @Select("""
            SELECT DISTINCT uid FROM app_event
            WHERE name = 'detail_view' AND drama_id = #{dramaId} AND uid > 0
              AND created_at >= #{from} AND created_at < #{to}
            LIMIT 50001
            """)
    List<Long> detailViewUsers(@Param("dramaId") long dramaId, @Param("from") LocalDateTime from,
                               @Param("to") LocalDateTime to);

    @Select("""
            SELECT DISTINCT uid FROM play_log
            WHERE drama_id = #{dramaId} AND started_at >= #{from} AND started_at < #{to}
            LIMIT 50001
            """)
    List<Long> playUsers(@Param("dramaId") long dramaId, @Param("from") LocalDateTime from,
                         @Param("to") LocalDateTime to);

    @Select("""
            SELECT DISTINCT uid FROM app_event
            WHERE name = #{name} AND drama_id = #{dramaId} AND uid > 0
              AND created_at >= #{from} AND created_at < #{to}
            LIMIT 50001
            """)
    List<Long> eventUsers(@Param("name") String name, @Param("dramaId") long dramaId,
                          @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Select("""
            SELECT DISTINCT uid FROM unlock_record
            WHERE drama_id = #{dramaId} AND created_at >= #{from} AND created_at < #{to}
            LIMIT 50001
            """)
    List<Long> unlockUsers(@Param("dramaId") long dramaId, @Param("from") LocalDateTime from,
                           @Param("to") LocalDateTime to);

    /** 充值本身不区分剧，所以只给「区间内付过钱的人」，由 Service 与上一步取交集。 */
    @Select("""
            SELECT DISTINCT uid FROM recharge_order
            WHERE status = 1 AND paid_at >= #{from} AND paid_at < #{to}
            LIMIT 50001
            """)
    List<Long> paidUsers(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);
}