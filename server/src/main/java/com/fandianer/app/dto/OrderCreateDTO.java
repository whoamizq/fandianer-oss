package com.fandianer.app.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;
import java.util.List;

/**
 * 点单入参。一次提交一餐，1-3 道菜。
 */
@Data
public class OrderCreateDTO {

    /** 空则默认今天 */
    private LocalDate orderDate;

    /** 1 午餐 2 晚餐 3 早餐 4 夜宵，空则按当前时段推断 */
    private Integer mealType;

    @Size(min = 1, max = 3, message = "一餐 1 到 3 道菜")
    private List<Long> dishIds;

    /** 1 手动选 2 随机 3 老规矩 */
    private Integer source;

    /** 本单份数，空则用家庭默认份数。聚会填 6 就买 6 人份的材料 */
    @Min(value = 1, message = "份数至少 1")
    @Max(value = 20, message = "份数最多 20")
    private Integer servings;

    @Size(max = 200, message = "留言最多 200 字")
    private String note;
}
