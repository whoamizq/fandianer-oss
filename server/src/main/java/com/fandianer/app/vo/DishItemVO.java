package com.fandianer.app.vo;

/**
 * 菜谱列表项，只带卡片要展示的字段，不查食材。
 *
 * @param template true = 公用推荐库里的模板（family_id = 0，只读，想改先「加进我家」）
 */
public record DishItemVO(
        Long id,
        String name,
        String coverUrl,
        Integer lunchScore,
        Integer spicyLevel,
        Integer meatType,
        Integer estimateMinutes,
        String tasteTags,
        Integer mealTimeMask,
        Integer status,
        Boolean template
) {
}
