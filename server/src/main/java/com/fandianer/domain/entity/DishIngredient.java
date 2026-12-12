package com.fandianer.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;

@Data
@TableName("dish_ingredient")
public class DishIngredient implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long dishId;

    private Long ingredientId;

    /** 用量，按 1 人份标注 */
    private BigDecimal amount;

    /** 冗余单位，便于合并判断 */
    private String unit;

    private Integer isOptional;
}
