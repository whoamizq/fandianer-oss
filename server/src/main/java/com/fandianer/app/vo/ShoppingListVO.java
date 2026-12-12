package com.fandianer.app.vo;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 一周采购清单。按超市动线分组，顺序固定，不按拼音排。
 */
public record ShoppingListVO(
        LocalDate weekStart,
        int total,
        int checked,
        int haveAtHome,
        List<Group> groups) {

    public record Group(int category, String categoryName, List<Item> items) {
    }

    public record Item(
            Long id,
            Long ingredientId,
            String name,
            BigDecimal amount,
            String unit,
            String sourceDesc,
            Integer checkStatus,
            Long checkedBy,
            /** 勾选人昵称首字，协作体验全靠这行小字 */
            String checkedByInitial,
            LocalDateTime checkedTime,
            Integer version,
            /** 本餐视图返回整周采购量，整周视图中为 null */
            BigDecimal weekAmount) {
    }
}
