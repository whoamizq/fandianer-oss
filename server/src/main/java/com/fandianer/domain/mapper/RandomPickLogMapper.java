package com.fandianer.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fandianer.domain.entity.RandomPickLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Mapper
public interface RandomPickLogMapper extends BaseMapper<RandomPickLog> {

    /**
     * 某时段近 N 天各菜被点过几次，timeAffinity 的原始数据。
     * 按点单时间统计偏好，无需等待烹饪完成。
     * 被换掉的明细（is_replaced = 1）不计入，撤销的订单也不计入。
     */
    @Select("""
            SELECT od.dish_id AS dishId, COUNT(*) AS cnt
            FROM meal_order o
            JOIN meal_order_dish od ON od.order_id = o.id
            WHERE o.family_id = #{familyId}
              AND o.meal_type = #{mealType}
              AND o.status <> 4
              AND od.is_replaced = 0
              AND o.order_date >= #{since}
            GROUP BY od.dish_id
            """)
    List<Map<String, Object>> countOrderedByDish(@Param("familyId") Long familyId,
                                                 @Param("mealType") Integer mealType,
                                                 @Param("since") LocalDate since);

    /** 近 N 天各菜被「换掉」的次数，rejectPenalty 的来源 */
    @Select("""
            SELECT dish_id AS dishId, COUNT(*) AS cnt
            FROM random_pick_log
            WHERE family_id = #{familyId}
              AND is_accepted = 0
              AND pick_date >= #{since}
            GROUP BY dish_id
            """)
    List<Map<String, Object>> countRejectedByDish(@Param("familyId") Long familyId,
                                                  @Param("since") LocalDate since);

    /** 今天这顿已经换了几次，用来卡「最多换 5 次」 */
    @Select("""
            SELECT COUNT(*) FROM random_pick_log
            WHERE member_id = #{memberId}
              AND pick_date = #{pickDate}
              AND meal_type = #{mealType}
              AND is_accepted = 0
            """)
    int countRejectedToday(@Param("memberId") Long memberId,
                           @Param("pickDate") LocalDate pickDate,
                           @Param("mealType") Integer mealType);

    /**
     * 今天这一顿已经被换掉的那些菜。
     * 菜谱少的时候（比如晚饭池子只有 7 道），不排掉换过的，轮盘会反复给同一道，
     * 看起来就像「点了没反应」。
     */
    @Select("""
            SELECT DISTINCT dish_id FROM random_pick_log
            WHERE member_id = #{memberId}
              AND pick_date = #{pickDate}
              AND meal_type = #{mealType}
              AND is_accepted = 0
              AND dish_id IS NOT NULL
            """)
    List<Long> listRejectedDishIdsToday(@Param("memberId") Long memberId,
                                        @Param("pickDate") LocalDate pickDate,
                                        @Param("mealType") Integer mealType);
}
