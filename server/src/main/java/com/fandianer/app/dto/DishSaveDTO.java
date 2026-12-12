package com.fandianer.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 菜谱新增/编辑入参。前端一次性把标签和食材都带上，后端整体覆盖。
 */
@Data
public class DishSaveDTO {

    /** 为空表示新增 */
    private Long id;

    @NotBlank(message = "菜名不能空")
    @Size(max = 20, message = "菜名最多 20 个字")
    private String name;

    /** 相对路径 /api/app/file/xxx，也接受完整 http 地址 */
    private String coverUrl;

    private Integer lunchScore;

    private Integer spicyLevel;

    private Integer meatType;

    private Integer veggieRatio;

    private Integer cookingMethod;

    private Integer oilLevel;

    /** 逗号分隔：下饭,香辣 */
    private String tasteTags;

    /** 位标记 1早 2午 4晚 8夜 */
    private Integer mealTimeMask;

    private Integer estimateMinutes;

    private Integer canPrepAhead;

    private List<Item> ingredients;

    @Data
    public static class Item {
        private Long ingredientId;
        private BigDecimal amount;
        private String unit;
    }
}
