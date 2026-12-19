package com.fandianer.domain.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 按家庭和日期预聚合，减少统计请求的实时计算量。
 */
@Data
@TableName("daily_summary")
public class DailySummary implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long familyId;

    private LocalDate statDate;

    private Integer totalSeconds;

    private Integer dishCount;

    /** 当天做了几顿。计时是顿级的，平均一顿拿它当分母 */
    private Integer mealCount;

    /** 当日蔬菜等级均值 */
    private Integer veggieLevel;

    private Integer friedCount;

    /** 截至当日连续做饭天数 */
    private Integer streakDays;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
