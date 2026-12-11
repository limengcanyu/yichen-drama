package com.yichen.drama.user.favorite.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yichen.drama.user.favorite.entity.FavoriteEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface FavoriteMapper extends BaseMapper<FavoriteEntity> {

    /**
     * 查这一行，不管有没有取消过。
     * 必须手写：全局逻辑删除会让 MP 的 select 自动拼 deleted=0，复活时找不到旧行。
     */
    @Select("""
            SELECT id,
                   uid,
                   drama_id    AS dramaId,
                   deleted,
                   created_at  AS createdAt,
                   updated_at  AS updatedAt
            FROM favorite
            WHERE uid = #{uid}
              AND drama_id = #{dramaId}
            LIMIT 1
            """)
    FavoriteEntity findAny(@Param("uid") long uid, @Param("dramaId") long dramaId);

    /** 收藏/取消只翻这一列，顺带更新时间；created_at 保持首次收藏时间 */
    @Update("UPDATE favorite SET deleted = #{deleted}, updated_at = NOW() WHERE id = #{id}")
    int setDeleted(@Param("id") long id, @Param("deleted") int deleted);

    /** 在线的追剧总数：与分页同口径 join，避免总数和列表对不上 */
    @Select("""
            SELECT COUNT(*)
            FROM favorite f
                     JOIN drama d ON d.id = f.drama_id
            WHERE f.uid = #{uid}
              AND f.deleted = 0
              AND d.status = 1
            """)
    long countOnline(@Param("uid") long uid);

    @Select("""
            SELECT f.drama_id AS dramaId, f.created_at AS favoritedAt
            FROM favorite f
                     JOIN drama d ON d.id = f.drama_id
            WHERE f.uid = #{uid}
              AND f.deleted = 0
              AND d.status = 1
            ORDER BY f.created_at DESC, f.id DESC
            LIMIT #{limit} OFFSET #{offset}
            """)
    List<FavoriteRow> pageOnline(@Param("uid") long uid,
                                 @Param("limit") int limit,
                                 @Param("offset") long offset);
}
