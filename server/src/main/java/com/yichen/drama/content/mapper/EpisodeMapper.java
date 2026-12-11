package com.yichen.drama.content.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yichen.drama.content.entity.EpisodeEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface EpisodeMapper extends BaseMapper<EpisodeEntity> {

    /** 一次查出多部剧的可播集数，避免后台列表逐行 count。 */
    @Select("""
            <script>
            SELECT drama_id AS dramaId, COUNT(*) AS readyCount
              FROM episode
             WHERE status = 1 AND drama_id IN
             <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
             GROUP BY drama_id
            </script>
            """)
    List<Map<String, Object>> countReadyByDramaIds(@Param("ids") List<Long> ids);
}
