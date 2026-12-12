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
@TableName("family_member")
public class FamilyMember implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属家庭，未加入时为 null */
    private Long familyId;

    private String openid;

    private String nickname;

    private String avatarUrl;

    /** 1 点单人 2 做饭人 3 双角色 */
    private Integer role;

    /** 订阅消息开关 0 关 1 开 */
    private Integer notifyEnabled;

    /** 个人偏好口味：下饭/清淡/酸甜/香辣/汤水，逗号分隔 */
    private String tasteTags;

    /** 个人忌口食材 id，逗号分隔，与家庭忌口取并集 */
    private String avoidIngredients;

    /** 个人辣度上限，-1 表示继承家庭值，0 表示不辣 */
    private Integer spicyLimit;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private Integer delFlag;
}
