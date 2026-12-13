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
@TableName("ingredient")
public class Ingredient implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 公用食材和本家庭创建的食材可用于菜谱及采购。 */
    public boolean visibleTo(Long currentFamilyId) {
        return familyId != null && (familyId == 0L || familyId.equals(currentFamilyId));
    }

    /** 所属家庭，0 表示系统模板 */
    private Long familyId;

    private String name;

    /** 克/毫升/个/把/勺/适量 */
    private String unit;

    /** 1蔬菜 2肉禽蛋 3水产 4豆制品 5调料 6干货米面 */
    private Integer category;

    /** 家里常备，默认不进采购清单 */
    private Integer alwaysHave;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private Integer delFlag;
}
