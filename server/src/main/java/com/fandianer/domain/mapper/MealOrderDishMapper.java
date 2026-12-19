package com.fandianer.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fandianer.domain.entity.MealOrderDish;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface MealOrderDishMapper extends BaseMapper<MealOrderDish> {

    /**
     * 一批订单的明细 + 菜名，一次查回再做内存分组。
     * 不要按订单循环查明细——一屏两餐就是 2 次多余往返。
     */
    @Select("""
            <script>
            SELECT od.id AS orderDishId, od.order_id AS orderId, od.dish_id AS dishId,
                   od.sort_no AS sortNo, od.is_replaced AS isReplaced, od.rating AS rating, od.rating_note AS ratingNote,
                   od.done_time AS doneTime,
                   d.name AS dishName, d.cover_url AS coverUrl, d.lunch_score AS lunchScore,
                   d.spicy_level AS spicyLevel, d.estimate_minutes AS estimateMinutes,
                   s.id AS sessionId, s.status AS sessionStatus
            FROM meal_order_dish od
            LEFT JOIN dish d ON d.id = od.dish_id
            LEFT JOIN cook_session s ON s.order_id = od.order_id
            WHERE od.order_id IN
            <foreach collection="orderIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            ORDER BY od.order_id, od.sort_no, od.id
            </script>
            """)
    List<Map<String, Object>> selectDetailByOrderIds(@Param("orderIds") List<Long> orderIds);

    /** 各菜的历史评分均值，一次查回，用于随机点菜的 cravingFactor */
    @Select("""
            SELECT od.dish_id AS dishId, AVG(od.rating) AS avgRating
            FROM meal_order_dish od
            JOIN meal_order o ON o.id = od.order_id
            WHERE o.family_id = #{familyId} AND od.rating > 0
            GROUP BY od.dish_id
            """)
    List<Map<String, Object>> selectAvgRatingByDish(@Param("familyId") Long familyId);
}
