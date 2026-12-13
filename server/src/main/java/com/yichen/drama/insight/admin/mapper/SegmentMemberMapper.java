package com.yichen.drama.insight.admin.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 分群名单取数（P12-02）。分桶判定必须与 {@link SegmentMapper} 的 CASE 完全一致，
 * 否则点开名单的人数会和分群页那一行对不上——这是本组件唯一的硬约束。
 *
 * <p>窗口口径从「窗口内用户」并集出发，累计口径从 app_user 出发，与 P12-01 的两条分布 SQL 同源。
 * 一条 SQL 同时接受档位 key 与行为群 key：把两个 CASE 都算出来，命中任一即可。
 */
@Mapper
public interface SegmentMemberMapper {

    @Select("""
            SELECT COUNT(*)
            FROM (
                SELECT uid FROM recharge_order
                WHERE status = 1 AND paid_at >= #{from} AND paid_at < #{to}
                UNION
                SELECT uid FROM unlock_record
                WHERE created_at >= #{from} AND created_at < #{to}
                UNION
                SELECT uid FROM play_log
                WHERE started_at >= #{from} AND started_at < #{to}
                UNION
                SELECT id AS uid FROM app_user
                WHERE created_at >= #{from} AND created_at < #{to}
                  AND status = 1 AND deleted = 0
            ) w
            JOIN app_user u ON u.id = w.uid AND u.status = 1 AND u.deleted = 0
            LEFT JOIN (
                SELECT uid, SUM(amount_cents) AS cents
                FROM recharge_order
                WHERE status = 1 AND paid_at >= #{from} AND paid_at < #{to}
                GROUP BY uid
            ) r ON r.uid = w.uid
            LEFT JOIN (
                SELECT uid, COUNT(DISTINCT episode_id) AS unlocks
                FROM unlock_record
                WHERE created_at >= #{from} AND created_at < #{to}
                GROUP BY uid
            ) l ON l.uid = w.uid
            LEFT JOIN (
                SELECT uid, COUNT(*) AS plays
                FROM play_log
                WHERE started_at >= #{from} AND started_at < #{to}
                GROUP BY uid
            ) p ON p.uid = w.uid
            WHERE (
                CASE
                    WHEN COALESCE(r.cents, 0) = 0 THEN 'free'
                    WHEN r.cents < 1000 THEN 't1'
                    WHEN r.cents < 5000 THEN 't2'
                    WHEN r.cents < 10000 THEN 't3'
                    ELSE 't4'
                END = #{segment}
                OR CASE
                    WHEN COALESCE(r.cents, 0) = 0 AND COALESCE(p.plays, 0) = 0
                         AND COALESCE(l.unlocks, 0) = 0 THEN 'silent'
                    WHEN COALESCE(r.cents, 0) = 0 AND COALESCE(l.unlocks, 0) = 0 THEN 'free_viewer'
                    WHEN COALESCE(l.unlocks, 0) = 0 THEN 'topup_idle'
                    WHEN l.unlocks <= 2 THEN 'light_payer'
                    ELSE 'heavy_payer'
                END = #{segment}
            )
            """)
    long countWindow(@Param("segment") String segment,
                     @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Select("""
            SELECT u.id AS uid,
                   u.nickname AS nickname,
                   u.status AS status,
                   u.created_at AS registered_at,
                   COALESCE(r.cents, 0) AS window_cents,
                   COALESCE(t.cents, 0) AS total_cents,
                   COALESCE(l.unlocks, 0) AS window_unlocks,
                   COALESCE(tl.unlocks, 0) AS total_unlocks,
                   p.last_play AS last_play_at
            FROM (
                SELECT uid FROM recharge_order
                WHERE status = 1 AND paid_at >= #{from} AND paid_at < #{to}
                UNION
                SELECT uid FROM unlock_record
                WHERE created_at >= #{from} AND created_at < #{to}
                UNION
                SELECT uid FROM play_log
                WHERE started_at >= #{from} AND started_at < #{to}
                UNION
                SELECT id AS uid FROM app_user
                WHERE created_at >= #{from} AND created_at < #{to}
                  AND status = 1 AND deleted = 0
            ) w
            JOIN app_user u ON u.id = w.uid AND u.status = 1 AND u.deleted = 0
            LEFT JOIN (
                SELECT uid, SUM(amount_cents) AS cents
                FROM recharge_order
                WHERE status = 1 AND paid_at >= #{from} AND paid_at < #{to}
                GROUP BY uid
            ) r ON r.uid = w.uid
            LEFT JOIN (
                SELECT uid, COUNT(DISTINCT episode_id) AS unlocks
                FROM unlock_record
                WHERE created_at >= #{from} AND created_at < #{to}
                GROUP BY uid
            ) l ON l.uid = w.uid
            LEFT JOIN (
                SELECT uid, COUNT(*) AS plays, MAX(started_at) AS last_play
                FROM play_log
                WHERE started_at >= #{from} AND started_at < #{to}
                GROUP BY uid
            ) p ON p.uid = w.uid
            LEFT JOIN (
                SELECT uid, SUM(amount_cents) AS cents
                FROM recharge_order
                WHERE status = 1
                GROUP BY uid
            ) t ON t.uid = w.uid
            LEFT JOIN (
                SELECT uid, COUNT(DISTINCT episode_id) AS unlocks
                FROM unlock_record
                GROUP BY uid
            ) tl ON tl.uid = w.uid
            WHERE (
                CASE
                    WHEN COALESCE(r.cents, 0) = 0 THEN 'free'
                    WHEN r.cents < 1000 THEN 't1'
                    WHEN r.cents < 5000 THEN 't2'
                    WHEN r.cents < 10000 THEN 't3'
                    ELSE 't4'
                END = #{segment}
                OR CASE
                    WHEN COALESCE(r.cents, 0) = 0 AND COALESCE(p.plays, 0) = 0
                         AND COALESCE(l.unlocks, 0) = 0 THEN 'silent'
                    WHEN COALESCE(r.cents, 0) = 0 AND COALESCE(l.unlocks, 0) = 0 THEN 'free_viewer'
                    WHEN COALESCE(l.unlocks, 0) = 0 THEN 'topup_idle'
                    WHEN l.unlocks <= 2 THEN 'light_payer'
                    ELSE 'heavy_payer'
                END = #{segment}
            )
            ORDER BY window_cents DESC, u.created_at DESC, u.id DESC
            LIMIT #{size} OFFSET #{offset}
            """)
    List<MemberRow> windowMembers(@Param("segment") String segment,
                                  @Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                  @Param("size") int size, @Param("offset") long offset);

    @Select("""
            SELECT COUNT(*)
            FROM app_user u
            LEFT JOIN (
                SELECT uid, SUM(amount_cents) AS cents
                FROM recharge_order
                WHERE status = 1
                GROUP BY uid
            ) r ON r.uid = u.id
            LEFT JOIN (
                SELECT uid, COUNT(DISTINCT episode_id) AS unlocks
                FROM unlock_record
                GROUP BY uid
            ) l ON l.uid = u.id
            LEFT JOIN (
                SELECT uid, COUNT(*) AS plays
                FROM play_log
                GROUP BY uid
            ) p ON p.uid = u.id
            WHERE u.status = 1 AND u.deleted = 0
              AND (
                CASE
                    WHEN COALESCE(r.cents, 0) = 0 THEN 'free'
                    WHEN r.cents < 1000 THEN 't1'
                    WHEN r.cents < 5000 THEN 't2'
                    WHEN r.cents < 10000 THEN 't3'
                    ELSE 't4'
                END = #{segment}
                OR CASE
                    WHEN COALESCE(r.cents, 0) = 0 AND COALESCE(p.plays, 0) = 0
                         AND COALESCE(l.unlocks, 0) = 0 THEN 'silent'
                    WHEN COALESCE(r.cents, 0) = 0 AND COALESCE(l.unlocks, 0) = 0 THEN 'free_viewer'
                    WHEN COALESCE(l.unlocks, 0) = 0 THEN 'topup_idle'
                    WHEN l.unlocks <= 2 THEN 'light_payer'
                    ELSE 'heavy_payer'
                END = #{segment}
              )
            """)
    long countAll(@Param("segment") String segment);

    @Select("""
            SELECT u.id AS uid,
                   u.nickname AS nickname,
                   u.status AS status,
                   u.created_at AS registered_at,
                   COALESCE(r.cents, 0) AS window_cents,
                   COALESCE(r.cents, 0) AS total_cents,
                   COALESCE(l.unlocks, 0) AS window_unlocks,
                   COALESCE(l.unlocks, 0) AS total_unlocks,
                   p.last_play AS last_play_at
            FROM app_user u
            LEFT JOIN (
                SELECT uid, SUM(amount_cents) AS cents
                FROM recharge_order
                WHERE status = 1
                GROUP BY uid
            ) r ON r.uid = u.id
            LEFT JOIN (
                SELECT uid, COUNT(DISTINCT episode_id) AS unlocks
                FROM unlock_record
                GROUP BY uid
            ) l ON l.uid = u.id
            LEFT JOIN (
                SELECT uid, COUNT(*) AS plays, MAX(started_at) AS last_play
                FROM play_log
                GROUP BY uid
            ) p ON p.uid = u.id
            WHERE u.status = 1 AND u.deleted = 0
              AND (
                CASE
                    WHEN COALESCE(r.cents, 0) = 0 THEN 'free'
                    WHEN r.cents < 1000 THEN 't1'
                    WHEN r.cents < 5000 THEN 't2'
                    WHEN r.cents < 10000 THEN 't3'
                    ELSE 't4'
                END = #{segment}
                OR CASE
                    WHEN COALESCE(r.cents, 0) = 0 AND COALESCE(p.plays, 0) = 0
                         AND COALESCE(l.unlocks, 0) = 0 THEN 'silent'
                    WHEN COALESCE(r.cents, 0) = 0 AND COALESCE(l.unlocks, 0) = 0 THEN 'free_viewer'
                    WHEN COALESCE(l.unlocks, 0) = 0 THEN 'topup_idle'
                    WHEN l.unlocks <= 2 THEN 'light_payer'
                    ELSE 'heavy_payer'
                END = #{segment}
              )
            ORDER BY window_cents DESC, u.created_at DESC, u.id DESC
            LIMIT #{size} OFFSET #{offset}
            """)
    List<MemberRow> allMembers(@Param("segment") String segment,
                               @Param("size") int size, @Param("offset") long offset);

    /** 名单行：金额单位为分，时间字段由数据库原样带出。 */
    class MemberRow {
        private Long uid;
        private String nickname;
        private Integer status;
        private LocalDateTime registeredAt;
        private Long windowCents;
        private Long totalCents;
        private Long windowUnlocks;
        private Long totalUnlocks;
        private LocalDateTime lastPlayAt;

        public Long getUid() {
            return uid;
        }

        public void setUid(Long uid) {
            this.uid = uid;
        }

        public String getNickname() {
            return nickname;
        }

        public void setNickname(String nickname) {
            this.nickname = nickname;
        }

        public Integer getStatus() {
            return status;
        }

        public void setStatus(Integer status) {
            this.status = status;
        }

        public LocalDateTime getRegisteredAt() {
            return registeredAt;
        }

        public void setRegisteredAt(LocalDateTime registeredAt) {
            this.registeredAt = registeredAt;
        }

        public Long getWindowCents() {
            return windowCents;
        }

        public void setWindowCents(Long windowCents) {
            this.windowCents = windowCents;
        }

        public Long getTotalCents() {
            return totalCents;
        }

        public void setTotalCents(Long totalCents) {
            this.totalCents = totalCents;
        }

        public Long getWindowUnlocks() {
            return windowUnlocks;
        }

        public void setWindowUnlocks(Long windowUnlocks) {
            this.windowUnlocks = windowUnlocks;
        }

        public Long getTotalUnlocks() {
            return totalUnlocks;
        }

        public void setTotalUnlocks(Long totalUnlocks) {
            this.totalUnlocks = totalUnlocks;
        }

        public LocalDateTime getLastPlayAt() {
            return lastPlayAt;
        }

        public void setLastPlayAt(LocalDateTime lastPlayAt) {
            this.lastPlayAt = lastPlayAt;
        }
    }
}