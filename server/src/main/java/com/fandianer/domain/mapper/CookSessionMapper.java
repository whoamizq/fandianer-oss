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

    /**
     * 某道菜第一次做成的耗时。周报第三句话拿它和最近一次比。
     * 排除手动补录，补录的时长不进均值也不该当基准。
     */
    @Select("""
            SELECT * FROM cook_session
            WHERE family_id = #{familyId} AND dish_id = #{dishId}
              AND status = 4 AND is_abnormal = 0 AND is_manual = 0 AND total_seconds > 0
            ORDER BY start_time ASC LIMIT 1
            """)
    CookSession selectFirstDoneByDish(@Param("familyId") Long familyId, @Param("dishId") Long dishId);

    @Select("""
            SELECT * FROM cook_session
            WHERE family_id = #{familyId} AND dish_id = #{dishId}
              AND status = 4 AND is_abnormal = 0 AND is_manual = 0 AND total_seconds > 0
            ORDER BY start_time DESC LIMIT 1
            """)
    CookSession selectLastDoneByDish(@Param("familyId") Long familyId, @Param("dishId") Long dishId);

    /**
     * 某道菜在指定时间之前（不含）的最近一次。
     * 周报算「比第一次快了多少」必须用这个：翻看历史周时，
     * 不能拿本周之后才做的那次当基准，否则会出现「还没做就快了 15 分钟」。
     */
    @Select("""
            SELECT * FROM cook_session
            WHERE family_id = #{familyId} AND dish_id = #{dishId}
              AND status = 4 AND is_abnormal = 0 AND is_manual = 0 AND total_seconds > 0
              AND start_time < #{before}
            ORDER BY start_time DESC LIMIT 1
            """)
    CookSession selectLastDoneByDishBefore(@Param("familyId") Long familyId,
                                           @Param("dishId") Long dishId,
                                           @Param("before") LocalDateTime before);
}
