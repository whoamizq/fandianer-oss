package com.fandianer.domain.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 点单明细。评分挂在这里，不挂订单——一餐三道菜的好吃程度是不同的。
 */
@Data
@TableName("meal_order_dish")
public class MealOrderDish implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long orderId;

    private Long dishId;

    private Integer sortNo;

    /** 保留已替换的明细以便追溯原始点单记录 */
    private Integer isReplaced;

    /** 1-5 星，0 未评 */
    private Integer rating;

    private String ratingNote;

    /** 这道菜炒好的时刻。顿级计时之后只当进度标记，不参与计时 */
    private LocalDateTime doneTime;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
