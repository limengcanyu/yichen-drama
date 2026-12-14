package com.yichen.drama.insight.admin.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 专题效果取数。
 *
 * 两件事分开查：次数与人数用分组聚合（一次一条 SQL），「点过的人」与「看过的人」
 * 用 (drama_id, uid) 对拉回来在 Service 里做交集——严格交集写成 SQL 要自关联两次，
 * 规模小的时候在内存里做更清楚，也跟 P10-02 漏斗的做法一致。
 *
 * 所有查询都带 collection_id 与时间区间，走 idx_event_collection_time。
 * 匿名（uid = 0）在人数统计里排除，在次数里保留（与 P10-02 同口径）。
 */
@Mapper
public interface CollectionInsightMapper {

    /** 三个事件各自的次数与去重人数；没有数据的事件不会出现在结果里，由 Service 补 0。 */
    @Select("""
            SELECT name, COUNT(*) AS cnt,
                   COUNT(DISTINCT CASE WHEN uid > 0 THEN uid END) AS users
            FROM app_event
            WHERE collection_id = #{collectionId} AND created_at >= #{from} AND created_at < #{to}
              AND name IN ('collection_show', 'collection_view', 'collection_click')
            GROUP BY name
            """)
    List<EventAgg> eventAggs(@Param("collectionId") long collectionId,
                             @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** 每日次数。COUNT(CASE...) 而不是 SUM(条件)：SUM 在 MySQL 里回的是 DECIMAL，映射到 long 要多一步。 */
    @Select("""
            SELECT DATE(created_at) AS day,
                   COUNT(CASE WHEN name = 'collection_show' THEN 1 END) AS shows,
                   COUNT(CASE WHEN name = 'collection_view' THEN 1 END) AS views,
                   COUNT(CASE WHEN name = 'collection_click' THEN 1 END) AS clicks
            FROM app_event
            WHERE collection_id = #{collectionId} AND created_at >= #{from} AND created_at < #{to}
              AND name IN ('collection_show', 'collection_view', 'collection_click')
            GROUP BY DATE(created_at)
            ORDER BY day
            """)
    List<DayClicks> daily(@Param("collectionId") long collectionId,
                          @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** 每部成员剧的点击数与被点数。次数要 count(*)，所以单独查，不能拿下面的 (剧, 人) 对去数。 */
    @Select("""
            SELECT drama_id AS dramaId, COUNT(*) AS cnt,
                   COUNT(DISTINCT CASE WHEN uid > 0 THEN uid END) AS users
            FROM app_event
            WHERE collection_id = #{collectionId} AND name = 'collection_click'
              AND created_at >= #{from} AND created_at < #{to}
            GROUP BY drama_id
            """)
    List<DramaClickAgg> clicksByDrama(@Param("collectionId") long collectionId,
                                      @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** 点过本题任一成员剧的人（uid, drama_id 对）。 */
    @Select("""
            SELECT drama_id AS dramaId, uid
            FROM app_event
            WHERE collection_id = #{collectionId} AND name = 'collection_click' AND uid > 0
              AND created_at >= #{from} AND created_at < #{to}
            GROUP BY drama_id, uid
            """)
    List<DramaUid> clickPairs(@Param("collectionId") long collectionId,
                              @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** 看过本题任一成员剧的人（uid, drama_id 对）。播放本身是业务表，不埋点。 */
    @Select("""
            <script>
            SELECT drama_id AS dramaId, uid
            FROM play_log
            WHERE started_at &gt;= #{from} AND started_at &lt; #{to}
              AND drama_id IN
              <foreach collection="dramaIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            GROUP BY drama_id, uid
            </script>
            """)
    List<DramaUid> playPairs(@Param("dramaIds") List<Long> dramaIds,
                             @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** 一览表：一次把本区间内所有专题的三个事件聚出来，再在 Service 里合并专题名。 */
    @Select("""
            SELECT collection_id AS collectionId,
                   COUNT(CASE WHEN name = 'collection_show' THEN 1 END) AS shows,
                   COUNT(CASE WHEN name = 'collection_view' THEN 1 END) AS views,
                   COUNT(CASE WHEN name = 'collection_click' THEN 1 END) AS clicks,
                   COUNT(DISTINCT CASE WHEN uid > 0 THEN uid END) AS users
            FROM app_event
            WHERE collection_id > 0 AND created_at >= #{from} AND created_at < #{to}
              AND name IN ('collection_show', 'collection_view', 'collection_click')
            GROUP BY collection_id
            """)
    List<CollectionAgg> overview(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** 单个事件的次数与人数 */
    class EventAgg {
        private String name;
        private Long cnt;
        private Long users;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public Long getCnt() {
            return cnt;
        }

        public void setCnt(Long cnt) {
            this.cnt = cnt;
        }

        public Long getUsers() {
            return users;
        }

        public void setUsers(Long users) {
            this.users = users;
        }
    }

    /** 单日次数 */
    class DayClicks {
        private LocalDate day;
        private Long shows;
        private Long views;
        private Long clicks;

        public LocalDate getDay() {
            return day;
        }

        public void setDay(LocalDate day) {
            this.day = day;
        }

        public Long getShows() {
            return shows;
        }

        public void setShows(Long shows) {
            this.shows = shows;
        }

        public Long getViews() {
            return views;
        }

        public void setViews(Long views) {
            this.views = views;
        }

        public Long getClicks() {
            return clicks;
        }

        public void setClicks(Long clicks) {
            this.clicks = clicks;
        }
    }

    /** 单剧的点击数与被点数 */
    class DramaClickAgg {
        private Long dramaId;
        private Long cnt;
        private Long users;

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

        public Long getUsers() {
            return users;
        }

        public void setUsers(Long users) {
            this.users = users;
        }
    }

    /** 剧与用户的一对 */
    class DramaUid {
        private Long dramaId;
        private Long uid;

        public Long getDramaId() {
            return dramaId;
        }

        public void setDramaId(Long dramaId) {
            this.dramaId = dramaId;
        }

        public Long getUid() {
            return uid;
        }

        public void setUid(Long uid) {
            this.uid = uid;
        }
    }

    /** 一览表的一行 */
    class CollectionAgg {
        private Long collectionId;
        private Long shows;
        private Long views;
        private Long clicks;
        private Long users;

        public Long getCollectionId() {
            return collectionId;
        }

        public void setCollectionId(Long collectionId) {
            this.collectionId = collectionId;
        }

        public Long getShows() {
            return shows;
        }

        public void setShows(Long shows) {
            this.shows = shows;
        }

        public Long getViews() {
            return views;
        }

        public void setViews(Long views) {
            this.views = views;
        }

        public Long getClicks() {
            return clicks;
        }

        public void setClicks(Long clicks) {
            this.clicks = clicks;
        }

        public Long getUsers() {
            return users;
        }

        public void setUsers(Long users) {
            this.users = users;
        }
    }
}