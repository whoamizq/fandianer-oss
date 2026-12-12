package com.fandianer.domain.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 点单：一次 = 一餐（按家庭、日期、餐次、轮次唯一），菜品挂在 meal_order_dish。
 */
@Data
@TableName("meal_order")
public class MealOrder implements Serializable {

    public static final int STATUS_PENDING = 0;
    public static final int STATUS_ACCEPTED = 1;
    public static final int STATUS_COOKING = 2;
    public static final int STATUS_DONE = 3;
    public static final int STATUS_CANCELLED = 4;
    public static final int STATUS_PART_REPLACED = 5;

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long familyId;

    private LocalDate orderDate;

    /** 1 午餐 2 晚餐 3 早餐 4 夜宵 */
    private Integer mealType;

    /** 同一天同一餐的第几顿：1 是第一次，2 是第二顿（吃完想再加个菜） */
    private Integer round;

    /** 菜品数，冗余字段，改明细时同步 */
    private Integer dishCount;

    /**
     * 本单份数（1 份 = 1 人份）。采购量 = 菜谱用量 × 份数。
     * 本单份数不影响家庭默认设置。
     */
    private Integer servings;

    /** 这一餐花的钱（元）。打卡时顺手填，0 表示没记 */
    private BigDecimal costAmount;

    private Long orderBy;

    /** 1 手动选 2 随机 3 老规矩 */
    private Integer source;

    private String note;

    private Integer status;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private Integer delFlag;
}
