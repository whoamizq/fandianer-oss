package com.fandianer.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fandianer.domain.entity.Dish;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface DishMapper extends BaseMapper<Dish> {

    /** 近 N 天各菜做过几次，用于推荐降权。一次查回，别在循环里查 */
    @Select("""
            SELECT dish_id AS dishId, COUNT(*) AS cnt
            FROM cook_session
            WHERE family_id = #{familyId}
              AND status = 4
              AND start_time >= #{since}
            GROUP BY dish_id
            """)
    List<Map<String, Object>> countRecentCooks(@Param("familyId") Long familyId,
                                               @Param("since") LocalDateTime since);

    /** 这道菜最近一次做完是哪天 */
    @Select("""
            SELECT MAX(end_time) FROM cook_session
            WHERE dish_id = #{dishId} AND status = 4
            """)
    LocalDateTime selectLastCookTime(@Param("dishId") Long dishId);
}
