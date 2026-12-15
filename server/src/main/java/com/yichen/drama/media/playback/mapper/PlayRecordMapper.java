package com.yichen.drama.media.playback.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yichen.drama.media.playback.entity.PlayRecordEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface PlayRecordMapper extends BaseMapper<PlayRecordEntity> {

    /**
     * 每部剧只取最近的一条记录，再按最近观看倒序分页（MySQL 8 窗口函数）。
     *
     * <p>`position_sec > 0` 是「看过」的门槛：点开就退出的那次上报 position 为 0，
     * 拿它当历史会在列表里留一张「看到 0:00」的卡，点进去还是从头开始，没有任何意义。
     * 写入侧照记（后台播放明细要的是真实事件），只在读取侧筛。
     */
    @Select("""
            select id, uid, drama_id, episode_id, episode_no, position_sec, duration_sec,
                   finished, created_at, updated_at
            from (
                select p.*,
                       row_number() over (partition by p.drama_id order by p.updated_at desc, p.id desc) as rn
                from play_record p
                where p.uid = #{uid} and p.position_sec > 0
            ) t
            where t.rn = 1
            order by updated_at desc, id desc
            limit #{limit} offset #{offset}
            """)
    List<PlayRecordEntity> selectLatestPerDrama(@Param("uid") long uid,
                                                @Param("limit") int limit,
                                                @Param("offset") long offset);

    /** 看过的剧数，历史分页的 total 就是它，不是记录条数；口径与上一条一致。 */
    @Select("select count(distinct drama_id) from play_record where uid = #{uid} and position_sec > 0")
    long countDramas(@Param("uid") long uid);
}
