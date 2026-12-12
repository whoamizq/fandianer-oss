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
 * 家庭对「公用推荐菜」的隐藏标记。
 * <p>
 * 公用模板（family_id = 0）是所有家庭共享的，不能改也不能删；
 * 但某一家不想在列表里看到某道菜，得有个只影响自己家的地方记着 —— 就是这张表。
 * 隐藏不是删除：菜谱数据还在，想恢复随时全部恢复。
 */
@Data
@TableName("dish_hidden")
public class DishHidden implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long familyId;

    private Long dishId;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
