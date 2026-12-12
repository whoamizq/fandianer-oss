package com.fandianer.app.dto;

import jakarta.validation.constraints.Min;
import lombok.Data;

import java.time.LocalDate;

/**
 * 随机点菜入参。
 */
@Data
public class RandomPickDTO {

    /** 1 午餐 2 晚餐 3 早餐 4 夜宵，空则按服务器时间推断 */
    private Integer mealType;

    /** 本次已抽到、不想再抽到的菜 */
    private java.util.List<Long> excludeDishIds;

    /** 这一餐要带饭（工作日中午默认 true），用于剔除「带饭差」的菜 */
    private Boolean forLunchBox;

    private LocalDate orderDate;
}
