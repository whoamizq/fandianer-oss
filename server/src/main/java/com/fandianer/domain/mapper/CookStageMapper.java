package com.fandianer.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fandianer.domain.entity.CookStage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface CookStageMapper extends BaseMapper<CookStage> {

    /** 当前还没结束的那一条，切阶段时关它 */
    @Select("""
            SELECT * FROM cook_stage
            WHERE session_id = #{sessionId} AND end_time IS NULL
            ORDER BY id DESC LIMIT 1
            """)
    CookStage selectOpenStage(@Param("sessionId") Long sessionId);

    @Select("SELECT * FROM cook_stage WHERE session_id = #{sessionId} ORDER BY stage_type, id")
    List<CookStage> selectBySession(@Param("sessionId") Long sessionId);

    /** 一批会话的阶段明细，记录页一次取回，避免按条循环查 */
    @Select("""
            <script>
            SELECT * FROM cook_stage WHERE session_id IN
            <foreach collection="sessionIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            ORDER BY session_id, stage_type, id
            </script>
            """)
    List<CookStage> selectBySessionIds(@Param("sessionIds") List<Long> sessionIds);
}
