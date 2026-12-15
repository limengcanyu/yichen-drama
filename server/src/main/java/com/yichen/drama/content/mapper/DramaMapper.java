package com.yichen.drama.content.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yichen.drama.content.domain.TheaterDramaRow;
import com.yichen.drama.content.entity.DramaEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface DramaMapper extends BaseMapper<DramaEntity> {

    /** 热度增量累加：用 SQL 自增而不是「读出来加完再写回」，避免并发批次互相覆盖 */
    @Update("UPDATE drama SET heat = heat + #{delta} WHERE id = #{id}")
    int addHeat(@Param("id") long id, @Param("delta") long delta);

    /** 排序分整体重算后覆盖 */
    @Update("UPDATE drama SET hot_score = #{score} WHERE id = #{id}")
    int updateHotScore(@Param("id") long id, @Param("score") int score);

    /**
     * 剧场聚合：一次取回每个分类的前 N 部（按排序分），同时带上该分类的上线剧总数。
     * 用窗口函数而不是「先查分类再逐类查列表」，避免 N+1；命中 idx_drama_category (category_id, status)。
     */
    @Select("""
            SELECT id, title, slug, subtitle, cover_key, total_episodes, heat, hot_score, category_id, rn, cnt
            FROM (
                SELECT d.id, d.title, d.slug, d.subtitle, d.cover_key, d.total_episodes, d.heat, d.hot_score, d.category_id,
                       ROW_NUMBER() OVER (PARTITION BY d.category_id ORDER BY d.hot_score DESC, d.id DESC) AS rn,
                       COUNT(*) OVER (PARTITION BY d.category_id) AS cnt
                FROM drama d
                WHERE d.status = 1 AND d.category_id IS NOT NULL
            ) t
            WHERE t.rn <= #{perCategory}
            ORDER BY t.category_id, t.rn
            """)
    List<TheaterDramaRow> selectTheaterRows(@Param("perCategory") int perCategory);

    /**
     * 相关推荐：同分类优先，其余按排序分补足。
     * (category_id <=> #{categoryId}) 是 NULL 安全等值——当前剧没有分类时整列退化为 0，
     * 排序自动回到纯热度，不用写两段 UNION。
     * 索引只能覆盖 status 过滤，排序会 filesort；千级表、每次 6 行可接受（见 P9-01 D-02）。
     */
    @Select("""
            SELECT id, title, slug, subtitle, cover_key, total_episodes, heat, hot_score
            FROM drama
            WHERE status = 1 AND id <> #{id}
            ORDER BY (category_id <=> #{categoryId}) DESC, hot_score DESC, id DESC
            LIMIT #{limit}
            """)
    List<DramaEntity> selectRelated(@Param("id") long id, @Param("categoryId") Long categoryId,
                                    @Param("limit") int limit);
}
