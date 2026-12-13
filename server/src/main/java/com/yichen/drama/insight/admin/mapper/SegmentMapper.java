package com.yichen.drama.insight.admin.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 用户分群取数（P10-03）。分桶放在 SQL 里做：Java 侧只要 5 行，
 * 用户量上去也不会把每用户明细全拉回内存。
 *
 * 两条 SQL 都以 app_user 为左表，所以「没充值、没解锁、没播放」的用户也会被算进
 * 沉默群，而不是凭空消失——分母必须是全部正常用户。
 */
@Mapper
public interface SegmentMapper {

    @Select("""
            SELECT t.tier AS bucket, COUNT(*) AS users,
                   COALESCE(SUM(t.cents), 0) AS cents,
                   COALESCE(SUM(t.unlocks), 0) AS unlocks
            FROM (
                SELECT u.id AS uid,
                       CASE
                           WHEN COALESCE(r.cents, 0) = 0 THEN 'free'
                           WHEN r.cents < 1000 THEN 't1'
                           WHEN r.cents < 5000 THEN 't2'
                           WHEN r.cents < 10000 THEN 't3'
                           ELSE 't4'
                       END AS tier,
                       COALESCE(r.cents, 0) AS cents,
                       COALESCE(l.unlocks, 0) AS unlocks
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
                WHERE u.status = 1 AND u.deleted = 0
            ) t
            GROUP BY t.tier
            """)
    List<BucketRow> tiers();

    @Select("""
            SELECT t.seg AS bucket, COUNT(*) AS users,
                   COALESCE(SUM(t.cents), 0) AS cents,
                   COALESCE(SUM(t.unlocks), 0) AS unlocks
            FROM (
                SELECT u.id AS uid,
                       CASE
                           WHEN COALESCE(r.cents, 0) = 0 AND COALESCE(p.plays, 0) = 0
                                AND COALESCE(l.unlocks, 0) = 0 THEN 'silent'
                           WHEN COALESCE(r.cents, 0) = 0 AND COALESCE(l.unlocks, 0) = 0 THEN 'free_viewer'
                           WHEN COALESCE(l.unlocks, 0) = 0 THEN 'topup_idle'
                           WHEN l.unlocks <= 2 THEN 'light_payer'
                           ELSE 'heavy_payer'
                       END AS seg,
                       COALESCE(r.cents, 0) AS cents,
                       COALESCE(l.unlocks, 0) AS unlocks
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
            ) t
            GROUP BY t.seg
            """)
    List<BucketRow> behaviors();

    /**
     * 窗口口径的档位分布（P12-01）。起点是「窗口内用户」= 注册 ∪ 播放 ∪ 解锁 ∪ 已支付，
     * 再 join app_user 排掉封禁与注销；金额与 unlock 数也只算窗口内的。
     *
     * <p>不能像累计口径那样从 app_user 出发左连三张表：窗口口径下「半年前注册、这段时间
     * 什么都没干」的人不该进分母，否则近 30 天的付费率永远被历史用户摊薄。
     */
    @Select("""
            SELECT t.tier AS bucket, COUNT(*) AS users,
                   COALESCE(SUM(t.cents), 0) AS cents,
                   COALESCE(SUM(t.unlocks), 0) AS unlocks
            FROM (
                SELECT w.uid AS uid,
                       CASE
                           WHEN COALESCE(r.cents, 0) = 0 THEN 'free'
                           WHEN r.cents < 1000 THEN 't1'
                           WHEN r.cents < 5000 THEN 't2'
                           WHEN r.cents < 10000 THEN 't3'
                           ELSE 't4'
                       END AS tier,
                       COALESCE(r.cents, 0) AS cents,
                       COALESCE(l.unlocks, 0) AS unlocks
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
            ) t
            GROUP BY t.tier
            """)
    List<BucketRow> windowTiers(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /**
     * 窗口口径的行为分群（P12-01）。判定顺序与累计口径一致：
     * 没充没看 → 沉默；没充但看过 → 只看不付；充了没解锁 → 充值未消费；解锁 1–2 集 → 轻度；3 集+ → 重度。
     * 窗口口径下的「沉默」只可能来自「窗口内注册、零动作」的新用户。
     */
    @Select("""
            SELECT t.seg AS bucket, COUNT(*) AS users,
                   COALESCE(SUM(t.cents), 0) AS cents,
                   COALESCE(SUM(t.unlocks), 0) AS unlocks
            FROM (
                SELECT w.uid AS uid,
                       CASE
                           WHEN COALESCE(r.cents, 0) = 0 AND COALESCE(p.plays, 0) = 0
                                AND COALESCE(l.unlocks, 0) = 0 THEN 'silent'
                           WHEN COALESCE(r.cents, 0) = 0 AND COALESCE(l.unlocks, 0) = 0 THEN 'free_viewer'
                           WHEN COALESCE(l.unlocks, 0) = 0 THEN 'topup_idle'
                           WHEN l.unlocks <= 2 THEN 'light_payer'
                           ELSE 'heavy_payer'
                       END AS seg,
                       COALESCE(r.cents, 0) AS cents,
                       COALESCE(l.unlocks, 0) AS unlocks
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
            ) t
            GROUP BY t.seg
            """)
    List<BucketRow> windowBehaviors(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** 窗口内注册的正常用户数（首充率的分母）。 */
    @Select("""
            SELECT COUNT(*) FROM app_user
            WHERE created_at >= #{from} AND created_at < #{to}
              AND status = 1 AND deleted = 0
            """)
    long newUsers(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /**
     * 窗口内「首次付费」人数（P12-01 D-07）：取每个用户全部已支付订单里最早的 paid_at，
     * 只有这一单落在窗口内才算新增付费——否则老用户复购会被算成新客。
     */
    @Select("""
            SELECT COUNT(*) FROM (
                SELECT uid, MIN(paid_at) AS first_paid
                FROM recharge_order
                WHERE status = 1
                GROUP BY uid
                HAVING MIN(paid_at) >= #{from} AND MIN(paid_at) < #{to}
            ) f
            JOIN app_user u ON u.id = f.uid AND u.status = 1 AND u.deleted = 0
            """)
    long firstPayers(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** 两条 SQL 的行结构一样：桶名、人数、充值总额（分）、解锁集数总和。 */
    class BucketRow {
        private String bucket;
        private Long users;
        private Long cents;
        private Long unlocks;

        public String getBucket() {
            return bucket;
        }

        public void setBucket(String bucket) {
            this.bucket = bucket;
        }

        public Long getUsers() {
            return users;
        }

        public void setUsers(Long users) {
            this.users = users;
        }

        public Long getCents() {
            return cents;
        }

        public void setCents(Long cents) {
            this.cents = cents;
        }

        public Long getUnlocks() {
            return unlocks;
        }

        public void setUnlocks(Long unlocks) {
            this.unlocks = unlocks;
        }
    }
}