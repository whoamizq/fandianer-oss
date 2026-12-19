package com.fandianer.app.vo;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 补录候选：最近几天里还没记完成的那几顿。
 * <p>
 * 顿级计时之后「一单一条」，所以这里也按订单给候选，不再按菜拆开。
 * 判断放在服务端，前端只管展示——补录页不能靠前端翻 7 天订单再自己判断哪顿没记。
 */
public record CookCandidateVO(
        Long orderId,
        /** 「番茄炒蛋 等 3 道」 */
        String name,
        Integer dishCount,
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
