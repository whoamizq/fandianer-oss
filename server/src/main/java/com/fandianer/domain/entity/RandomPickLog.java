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
 * 随机点菜日志。既是最多换 5 次的计数依据，也是「被换掉」负反馈的唯一来源。
 */
@Data
@TableName("random_pick_log")
public class RandomPickLog implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long familyId;

    private Long memberId;

    private LocalDate pickDate;

    private Integer mealType;

    private Long dishId;

    /** 0 被换掉 1 采纳 */
    private Integer isAccepted;

    private Integer candidateCount;

    /** 前 5 名 dishId:权重，用于事后排查「怎么老抽它」 */
    private String topWeights;

    private Integer isOffline;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
