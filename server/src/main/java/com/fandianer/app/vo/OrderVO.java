package com.fandianer.app.vo;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 一餐点单。dishes 只含未被换掉的明细。
 * <p>
 * 计时是顿级的：sessionId / sessionStatus 这一顿所有菜共用一个，
 * actualSeconds 也是「整顿用了多久」，不是单道菜。
 */
public record OrderVO(
        Long id,
        LocalDate orderDate,
        Integer mealType,
        String mealTypeText,
        /** 同一天同一餐的第几顿，1 是第一次，2 是第二顿 */
        Integer round,
        /** 本单份数（1 份 = 1 人份）。用于折算采购量 */
        Integer servings,
        /** 这一餐花的钱（元），0 表示没记 */
        BigDecimal costAmount,
        Integer status,
        String statusText,
        Integer source,
        String note,
        Integer dishCount,
        Long orderBy,
        String orderByName,
        /** 这一餐所有菜预估耗时之和 */
        Integer estimateMinutes,
        /** 这一餐实测用了多久，没做过就是 0 */
        Integer actualSeconds,
        LocalDateTime createTime,
        List<Dish> dishes) {

    public record Dish(
            Long orderDishId,
            Long dishId,
            String name,
            String coverUrl,
            Integer lunchScore,
            Integer spicyLevel,
            Integer estimateMinutes,
            Integer isReplaced,
            Integer rating,
            String ratingNote,
            /** 这一顿的计时会话，所有菜共用；没点开始就是 null */
            Long sessionId,
            Integer sessionStatus,
            /** 这道菜炒好的时刻，没勾就是 null */
            LocalDateTime doneTime) {
    }
}
