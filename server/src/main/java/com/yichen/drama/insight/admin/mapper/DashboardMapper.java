package com.yichen.drama.insight.admin.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 看板聚合查询。每类指标一条 SQL，按天 GROUP BY，由 Service 合并成连续日期序列；
 * 不做 7×6 次查询，也不在 SQL 里拼日期补洞。
 */
@Mapper
public interface DashboardMapper {

    @Select("""
            SELECT DATE(paid_at) AS day, SUM(amount_cents) AS amount, COUNT(*) AS cnt
            FROM recharge_order
            WHERE status = 1 AND paid_at >= #{from} AND paid_at < #{to}
            GROUP BY DATE(paid_at)
            """)
    List<DayAmount> revenueByDay(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Select("""
            SELECT DATE(created_at) AS day, COUNT(*) AS cnt
            FROM unlock_record
            WHERE created_at >= #{from} AND created_at < #{to}
            GROUP BY DATE(created_at)
            """)
    List<DayCount> unlocksByDay(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Select("""
            SELECT DATE(created_at) AS day, COUNT(*) AS cnt
            FROM app_user
            WHERE created_at >= #{from} AND created_at < #{to}
            GROUP BY DATE(created_at)
            """)
    List<DayCount> newUsersByDay(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /**
     * 播放明细（P3-07 起）：一行 = 一次播放会话，所以 COUNT(*) 就是播放次数；
     * episodes 是「用户 × 集」去重，用来衡量真实看过的集数，不受重复进入影响。
     */
    @Select("""
            SELECT DATE(started_at) AS day, COUNT(*) AS plays, SUM(finished) AS finishes,
                   COUNT(DISTINCT uid, episode_id) AS episodes
            FROM play_log
            WHERE started_at >= #{from} AND started_at < #{to}
            GROUP BY DATE(started_at)
            """)
    List<DayPlays> playsByDay(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Select("""
            SELECT drama_id AS dramaId, COUNT(*) AS plays, SUM(finished) AS finishes,
                   COUNT(DISTINCT uid, episode_id) AS episodes
            FROM play_log
            WHERE started_at >= #{from} AND started_at < #{to}
            GROUP BY drama_id
            ORDER BY plays DESC, drama_id ASC
            LIMIT #{limit}
            """)
    List<DramaPlays> topDramas(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                               @Param("limit") int limit);

    @Select("""
            SELECT drama_id AS dramaId, COUNT(*) AS cnt
            FROM unlock_record
            WHERE created_at >= #{from} AND created_at < #{to}
            GROUP BY drama_id
            """)
    List<DramaCount> unlocksByDrama(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** 单日金额与条数（充值） */
    class DayAmount {
        private LocalDate day;
        private Long amount;
        private Long cnt;

        public LocalDate getDay() {
            return day;
        }

        public void setDay(LocalDate day) {
            this.day = day;
        }

        public Long getAmount() {
            return amount;
        }

        public void setAmount(Long amount) {
            this.amount = amount;
        }

        public Long getCnt() {
            return cnt;
        }

        public void setCnt(Long cnt) {
            this.cnt = cnt;
        }
    }

    /** 单日条数（解锁、新增用户） */
    class DayCount {
        private LocalDate day;
        private Long cnt;

        public LocalDate getDay() {
            return day;
        }

        public void setDay(LocalDate day) {
            this.day = day;
        }

        public Long getCnt() {
            return cnt;
        }

        public void setCnt(Long cnt) {
            this.cnt = cnt;
        }
    }

    /** 单日播放与完播 */
    class DayPlays {
        private LocalDate day;
        private Long plays;
        private Long finishes;
        private Long episodes;

        public LocalDate getDay() {
            return day;
        }

        public void setDay(LocalDate day) {
            this.day = day;
        }

        public Long getPlays() {
            return plays;
        }

        public void setPlays(Long plays) {
            this.plays = plays;
        }

        public Long getFinishes() {
            return finishes;
        }

        public void setFinishes(Long finishes) {
            this.finishes = finishes;
        }

        public Long getEpisodes() {
            return episodes;
        }

        public void setEpisodes(Long episodes) {
            this.episodes = episodes;
        }
    }

    /** 每部剧的播放与完播 */
    class DramaPlays {
        private Long dramaId;
        private Long plays;
        private Long finishes;
        private Long episodes;

        public Long getDramaId() {
            return dramaId;
        }

        public void setDramaId(Long dramaId) {
            this.dramaId = dramaId;
        }

        public Long getPlays() {
            return plays;
        }

        public void setPlays(Long plays) {
            this.plays = plays;
        }

        public Long getFinishes() {
            return finishes;
        }

        public void setFinishes(Long finishes) {
            this.finishes = finishes;
        }

        public Long getEpisodes() {
            return episodes;
        }

        public void setEpisodes(Long episodes) {
            this.episodes = episodes;
        }
    }

    /** 每部剧的解锁数 */
    class DramaCount {
        private Long dramaId;
        private Long cnt;

        public Long getDramaId() {
            return dramaId;
        }

        public void setDramaId(Long dramaId) {
            this.dramaId = dramaId;
        }

        public Long getCnt() {
            return cnt;
        }

        public void setCnt(Long cnt) {
            this.cnt = cnt;
        }
    }
}
