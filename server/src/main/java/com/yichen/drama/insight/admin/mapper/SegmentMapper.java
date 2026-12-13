package com.yichen.drama.insight.admin.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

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
                           WHEN COALESCE(r.cents, 0) = 0 AND COALESCE(p.plays, 0) = 0 THEN 'silent'
                           WHEN COALESCE(r.cents, 0) = 0 THEN 'free_viewer'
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