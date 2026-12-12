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
import java.time.LocalDateTime;

@Data
@TableName("dish")
public class Dish implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属家庭，0 表示系统模板 */
    private Long familyId;

    private String name;

    /** 相对路径，形如 /api/app/file/xxx */
    private String coverUrl;

    /** 带饭友好度 1差 2良 3优 */
    private Integer lunchScore;

    private Integer spicyLevel;

    /** 1纯素 2半荤 3纯荤 */
    private Integer meatType;

    private Integer veggieRatio;

    /** 1蒸 2煮 3炒 4煎 5炸 6烤 7凉拌 8炖 9焖 10烧 11卤 */
    private Integer cookingMethod;

    private Integer oilLevel;

    /** 口味标签，逗号分隔 */
    private String tasteTags;

    /** 适用时段位标记 1早 2午 4晚 8夜 */
    private Integer mealTimeMask;

    private Integer estimateMinutes;

    private Integer avgPrepSeconds;

    private Integer avgCookSeconds;

    private Integer cookCount;

    private Integer canPrepAhead;

    /** 1正常 2暂停推荐 3归档 */
    private Integer status;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private Integer delFlag;
}
