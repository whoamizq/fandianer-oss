package com.fandianer.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/** 手动往清单里加一条（临时想买的东西） */
@Data
public class ShoppingAddDTO {

    /** 空则加到本周 */
    private LocalDate weekStart;

    @NotNull
    private Long ingredientId;

    @NotNull
    private BigDecimal amount;

    @NotBlank
    private String unit;
}
