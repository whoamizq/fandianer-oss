package com.fandianer.app.vo;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 补录候选：最近几天的菜里，还没有「已完成」记录的那些。
 * <p>
 * 为什么要有这个接口：补录页不能靠前端翻 7 天的订单再自己判断哪道没记，
 * 那样一次要打七次接口、判断口径还散在页面里。判断放在服务端，前端只管展示。
 */
public record CookCandidateVO(
        Long orderId,
        Long orderDishId,
        Long dishId,
        String name,
        LocalDate orderDate,
        Integer mealType,
        String mealTypeText,
        Integer round,
        Integer servings,
        Integer orderStatus,
        String orderStatusText,
        /** 已经在计时的会话 id，没有就是 null */
        Long sessionId,
        /** 0 等着 1 备菜 2 烹饪 3 收尾 4 完成 5 中止；null 表示压根没点开始 */
        Integer sessionStatus,
        LocalDateTime startTime) {
}
