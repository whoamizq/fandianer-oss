package com.fandianer.app.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** 给某道菜评分 */
@Data
public class RateDTO {

    @NotNull(message = "缺 orderDishId")
    private Long orderDishId;

    @NotNull(message = "缺评分")
    @Min(value = 1, message = "最低 1 星")
    @Max(value = 5, message = "最高 5 星")
    private Integer rating;

    private String note;
}
