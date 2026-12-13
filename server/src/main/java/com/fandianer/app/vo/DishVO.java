package com.fandianer.app.vo;

import java.math.BigDecimal;
import java.util.List;

/**
 * 菜谱详情。coverUrl 是绝对地址，前端 <image> 直接能用。
 */
public record DishVO(
        Long id,
        String name,
        String coverUrl,
        Integer lunchScore,
        Integer spicyLevel,
        Integer meatType,
        Integer veggieRatio,
        Integer cookingMethod,
        Integer oilLevel,
        String tasteTags,
        Integer mealTimeMask,
        Integer estimateMinutes,
        Integer avgPrepSeconds,
        Integer avgCookSeconds,
        Integer cookCount,
        Integer canPrepAhead,
        Integer status,
        /** 是否为只读公用模板 */
        Boolean template,
        /** 最近做过的日期，yyyy-MM-dd，没做过为 null */
        String lastCookDate,
        List<IngredientVO> ingredients
) {
    public record IngredientVO(Long ingredientId, String name, BigDecimal amount, String unit) {
    }
}
