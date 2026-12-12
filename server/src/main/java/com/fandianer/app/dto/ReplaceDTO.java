package com.fandianer.app.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** 换一道：原明细保留痕迹，插一条新的 */
@Data
public class ReplaceDTO {

    @NotNull
    private Long orderDishId;

    @NotNull(message = "要换成哪道菜")
    private Long newDishId;
}
