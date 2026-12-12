package com.fandianer.app.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 家庭与个人偏好的统一更新入口。
 * 每个字段都可以不传，不传就不改——别用「全量覆盖」，前端漏传一个字段就会把数据清空。
 */
@Data
public class FamilyUpdateDTO {

    /** 家庭名 */
    @Size(max = 20)
    private String name;

    /** 默认份数 */
    @Min(1)
    @Max(9)
    private Integer defaultServings;

    /** 家庭辣度上限 0-3 */
    @Min(0)
    @Max(3)
    private Integer spicyLimit;

    /** 家庭忌口食材 id，逗号分隔 */
    private String avoidIngredients;

    /** 预算档位 1低 2中 3高 */
    @Min(1)
    @Max(3)
    private Integer budgetLevel;

    /** 以下三项只改自己：昵称 / 偏好口味 / 个人辣度上限（-1 = 跟家里一样，0-3 = 自己的上限） */
    @Size(max = 20)
    private String nickname;

    private String tasteTags;

    @Min(-1)
    @Max(3)
    private Integer mySpicyLimit;

    private String myAvoidIngredients;
}
