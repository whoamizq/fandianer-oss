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
 * 做饭会话。一道菜一个会话（order_dish_id 唯一）。
 */
@Data
@TableName("cook_session")
public class CookSession implements Serializable {

    public static final int ST_WAITING = 0;
    public static final int ST_PREP = 1;
    public static final int ST_COOK = 2;
    public static final int ST_FINISHING = 3;
    public static final int ST_DONE = 4;
    public static final int ST_ABORTED = 5;

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long familyId;

    private Long orderId;

    private Long orderDishId;

    private Long dishId;

    private Integer status;

    private LocalDateTime startTime;

    private LocalDateTime endTime;

    /** 总耗时，已扣掉暂停 */
    private Integer totalSeconds;

    private Integer pauseSeconds;

    private Integer isAbnormal;

    /** 手动补录，不计入均值 */
    private Integer isManual;

    private Long createBy;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
