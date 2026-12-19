package com.fandianer.app.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 手动补录一顿饭（「我忘了点结束」）。
 * <p>
 * 顿级之后一次补的就是一整顿：只填总时长，阶段按 3 : 5 : 2 估，标记 is_manual，不进均值。
 */
@Data
public class CookManualDTO {

    @NotNull
    private Long orderId;

    @NotNull
    @Min(value = 60, message = "至少 1 分钟")
    private Integer totalSeconds;
}
