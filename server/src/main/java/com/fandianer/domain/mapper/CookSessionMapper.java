package com.fandianer.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fandianer.domain.entity.CookSession;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface CookSessionMapper extends BaseMapper<CookSession> {

    /**
     * 超过 N 小时还没结束的会话。定时任务用它兜底，
     * 否则用户忘了点完成，数据里会躺一个 3000 分钟的会话，均值全毁。
     */
    @Select("""
            SELECT * FROM cook_session
            WHERE status IN (1, 2, 3)
              AND start_time IS NOT NULL
              AND start_time < #{deadline}
            """)
    List<CookSession> selectTimedOut(@Param("deadline") LocalDateTime deadline);

    /** 某天已完成的会话，供日聚合重算 */
    @Select("""
            SELECT * FROM cook_session
            WHERE family_id = #{familyId}
              AND status = 4
              AND is_abnormal = 0
              AND start_time >= #{dayStart} AND start_time < #{dayEnd}
            """)
    List<CookSession> selectDoneByDay(@Param("familyId") Long familyId,
                                      @Param("dayStart") LocalDateTime dayStart,
                                      @Param("dayEnd") LocalDateTime dayEnd);

    /** 一段时间内已完成的会话，周报用 */
    @Select("""
            SELECT * FROM cook_session
            WHERE family_id = #{familyId}
              AND status = 4
              AND is_abnormal = 0
              AND start_time >= #{start} AND start_time < #{end}
            ORDER BY start_time
            """)
    List<CookSession> selectDoneInRange(@Param("familyId") Long familyId,
                                        @Param("start") LocalDateTime start,
                                        @Param("end") LocalDateTime end);
}
