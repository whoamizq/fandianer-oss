package com.fandianer.domain.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

@Data
@TableName("family")
public class Family implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String name;

    /** 6 位邀请码 */
    private String inviteCode;

    private LocalDateTime inviteExpireTime;

    /** 默认份数 */
    private Integer defaultServings;

    /** 辣度上限 0-3 */
    private Integer spicyLimit;

    /** 忌口食材 id，逗号分隔 */
    private String avoidIngredients;

    /** 1 低 2 中 3 高 */
    private Integer budgetLevel;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private Integer delFlag;
}
