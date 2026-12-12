package com.fandianer.app.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 手动补录一次做饭（「我忘了点结束」）。
 * 只填总时长，阶段拆分按比例估，标记 is_manual = 1，不进均值。
 */
@Data
public class CookManualDTO {

    @NotNull
    private Long orderDishId;

    @NotNull
    @Min(value = 60, message = "至少 1 分钟")
    private Integer totalSeconds;
}
