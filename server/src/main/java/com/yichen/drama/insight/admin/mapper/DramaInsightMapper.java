package com.yichen.drama.insight.admin.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 单剧洞察聚合（P10-01）。全部查询都带 drama_id 与 started_at 区间，
 * 走 idx_play_log_drama_started 并按月分区裁剪；不在这里补日期洞，补 0 在 Service 做。
 *
 * 注意：COUNT(DISTINCT uid, episode_id) 是 MySQL 的多列去重写法，等价于「用户 × 集」。
 */
@Mapper
public interface DramaInsightMapper {

    /** 单剧每日：会话数、去重人数、用户×集、完播数。 */
    @Select("""
            SELECT DATE(started_at) AS day, COUNT(*) AS plays, SUM(finished) AS finishes,
                   COUNT(DISTINCT uid) AS users, COUNT(DISTINCT uid, episode_id) AS episodes
            FROM play_log
            WHERE drama_id = #{dramaId} AND started_at >= #{from} AND started_at < #{to}
            GROUP BY DATE(started_at)
            """)
    List<DramaDaily> daily(@Param("dramaId") long dramaId, @Param("from") LocalDateTime from,
                           @Param("to") LocalDateTime to);

    /** 区间汇总一行。avgProgress 在 duration_sec = 0 时不计入，且封顶 1.0。 */
    @Select("""
            SELECT COUNT(*) AS plays, SUM(finished) AS finishes, COUNT(DISTINCT uid) AS users,
                   COUNT(DISTINCT uid, episode_id) AS episodes,
                   AVG(CASE WHEN duration_sec > 0
                            THEN LEAST(max_position_sec / duration_sec, 1) END) AS avg_progress
            FROM play_log
            WHERE drama_id = #{dramaId} AND started_at >= #{from} AND started_at < #{to}
            """)
    DramaTotals totals(@Param("dramaId") long dramaId, @Param("from") LocalDateTime from,
                       @Param("to") LocalDateTime to);

    /** 分集：只返回有播放记录的集，没播的集由 Service 按 episode 表补 0。 */
    @Select("""
            SELECT episode_no AS no, COUNT(*) AS plays, SUM(finished) AS finishes,
                   COUNT(DISTINCT uid) AS users,
                   AVG(CASE WHEN duration_sec > 0
                            THEN LEAST(max_position_sec / duration_sec, 1) END) AS avg_progress
            FROM play_log
            WHERE drama_id = #{dramaId} AND started_at >= #{from} AND started_at < #{to}
            GROUP BY episode_no
            """)
    List<EpisodeStats> episodes(@Param("dramaId") long dramaId, @Param("from") LocalDateTime from,
                                @Param("to") LocalDateTime to);

    /** 单剧每日解锁。 */
    @Select("""
            SELECT DATE(created_at) AS day, COUNT(*) AS cnt
            FROM unlock_record
            WHERE drama_id = #{dramaId} AND created_at >= #{from} AND created_at < #{to}
            GROUP BY DATE(created_at)
            """)
    List<DayCount> unlocksByDay(@Param("dramaId") long dramaId, @Param("from") LocalDateTime from,
                                @Param("to") LocalDateTime to);

    /** 单剧按集解锁。 */
    @Select("""
            SELECT episode_no AS no, COUNT(*) AS cnt
            FROM unlock_record
            WHERE drama_id = #{dramaId} AND created_at >= #{from} AND created_at < #{to}
            GROUP BY episode_no
            """)
    List<EpisodeCount> unlocksByEpisode(@Param("dramaId") long dramaId,
                                        @Param("from") LocalDateTime from,
                                        @Param("to") LocalDateTime to);

    /** 单剧每天 */
    class DramaDaily {
        private LocalDate day;
        private Long plays;
        private Long finishes;
        private Long users;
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

        public Long getUsers() {
            return users;
        }

        public void setUsers(Long users) {
            this.users = users;
        }

        public Long getEpisodes() {
            return episodes;
        }

        public void setEpisodes(Long episodes) {
            this.episodes = episodes;
        }
    }

    /** 区间汇总 */
    class DramaTotals {
        private Long plays;
        private Long finishes;
        private Long users;
        private Long episodes;
        private Double avgProgress;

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

        public Long getUsers() {
            return users;
        }

        public void setUsers(Long users) {
            this.users = users;
        }

        public Long getEpisodes() {
            return episodes;
        }

        public void setEpisodes(Long episodes) {
            this.episodes = episodes;
        }

        public Double getAvgProgress() {
            return avgProgress;
        }

        public void setAvgProgress(Double avgProgress) {
            this.avgProgress = avgProgress;
        }
    }

    /** 分集播放 */
    class EpisodeStats {
        private Integer no;
        private Long plays;
        private Long finishes;
        private Long users;
        private Double avgProgress;

        public Integer getNo() {
            return no;
        }

        public void setNo(Integer no) {
            this.no = no;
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

        public Long getUsers() {
            return users;
        }

        public void setUsers(Long users) {
            this.users = users;
        }

        public Double getAvgProgress() {
            return avgProgress;
        }

        public void setAvgProgress(Double avgProgress) {
            this.avgProgress = avgProgress;
        }
    }

    /** 单日条数 */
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

    /** 单集条数 */
    class EpisodeCount {
        private Integer no;
        private Long cnt;

        public Integer getNo() {
            return no;
        }

        public void setNo(Integer no) {
            this.no = no;
        }

        public Long getCnt() {
            return cnt;
        }

        public void setCnt(Long cnt) {
            this.cnt = cnt;
        }
    }
}