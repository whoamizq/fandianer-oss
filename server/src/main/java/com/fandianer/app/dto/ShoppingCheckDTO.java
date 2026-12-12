package com.fandianer.app.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** 采购项勾选 */
@Data
public class ShoppingCheckDTO {

    @NotNull
    private Long id;

    /** 0 未买 1 已买 2 家里已有 */
    @NotNull
    @Min(0)
    @Max(2)
    private Integer checkStatus;

    /** 前端上次拿到的版本号，必传，否则没法判断别人是不是先动了 */
    @NotNull(message = "缺 version，无法判断冲突")
    private Integer version;
}
