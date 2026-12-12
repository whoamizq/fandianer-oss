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
 * 采购清单项。一周一张清单，按 食材 + 单位 唯一。
 * <p>
 * version 用于双人同时勾选的乐观锁：不走 MP 的 @Version 插件，
 * 而是在 SQL 里显式写 WHERE version = ?，影响行数为 0 就说明别人先动了。
 */
@Data
@TableName("shopping_item")
public class ShoppingItem implements Serializable {

    public static final int UNCHECKED = 0;
    public static final int CHECKED = 1;
    public static final int HAVE_AT_HOME = 2;

    /** 手动追加的条目，重算清单时不能删 */
    public static final String MANUAL_SOURCE = "手动添加";

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long familyId;

    /** 所属周的周一 */
    private LocalDate weekStart;

    private Long ingredientId;

    private BigDecimal needAmount;

    private String unit;

    /** 来源说明：菜名逗号拼接，或「手动添加」 */
    private String sourceDesc;

    private Integer checkStatus;

    private Long checkedBy;

    private LocalDateTime checkedTime;

    private Integer version;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private Integer delFlag;
}
