package com.fandianer.app.vo;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 周报。严格三句话 + 一周打卡点，不做数据看板。
 * <p>
 * 三句话是给前端直接念的，不要在客户端再拼字符串：
 * 「本周做了 5 顿饭，平均 42 分钟。」
 * 「蔬菜占比 高，油炸 1 次。」
 * 「最常做的是番茄炒蛋，你已经比第一次快了 8 分钟。」
 * <p>
 * 本周没开火时 sentences 只有一句，不要凑满三条。
 */
public record StatWeeklyVO(
        LocalDate weekStart,
        LocalDate weekEnd,
        /** 顿数：按订单算，一餐多菜只算一顿 */
        int cookCount,
        /** 菜品数：一道菜一次 */
        int dishCount,
        int totalMinutes,
        /** 平均每顿分钟数 */
        int avgMinutes,
        /** 本周记账总额（元），只为「记过账的那几顿」累加 */
        BigDecimal spendAmount,
        /** 有记账的顿数 */
        int costedMeals,
        /** 平均每顿花多少（元），没有记账时为 0 */
        BigDecimal avgCostPerMeal,
        int veggieLevel,
        String veggieText,
        int friedCount,
        /** 本周内最高的连贯天数 */
        int streakDays,
        TopDish topDish,
        /** 最常做那道菜比第一次快了多少分钟，负数表示更慢，null 表示数据不够 */
        Integer improveMinutes,
        List<String> sentences,
        List<Day> days) {

    public record TopDish(Long dishId, String name, int count) {
    }

    public record Day(LocalDate date, int dishCount, boolean cooked) {
    }
}
