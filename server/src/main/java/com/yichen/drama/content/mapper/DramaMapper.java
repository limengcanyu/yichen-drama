package com.yichen.drama.content.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yichen.drama.content.entity.DramaEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface DramaMapper extends BaseMapper<DramaEntity> {

    /** 热度增量累加：用 SQL 自增而不是「读出来加完再写回」，避免并发批次互相覆盖 */
    @Update("UPDATE drama SET heat = heat + #{delta} WHERE id = #{id}")
    int addHeat(@Param("id") long id, @Param("delta") long delta);

    /** 排序分整体重算后覆盖 */
    @Update("UPDATE drama SET hot_score = #{score} WHERE id = #{id}")
    int updateHotScore(@Param("id") long id, @Param("score") int score);
}