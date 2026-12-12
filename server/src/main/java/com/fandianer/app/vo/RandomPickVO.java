package com.fandianer.app.vo;

import java.util.List;

/**
 * 随机点菜结果。
 * <p>
 * exhausted = true 表示这顿已经换了 5 次，后端不再出牌，直接给出口。
 * 此时 dishId 为 null，前端应展示「随便做 / 自己挑」两个按钮。
 */
public record RandomPickVO(
        Long pickId,
        Long dishId,
        String name,
        String coverUrl,
        Integer lunchScore,
        Integer spicyLevel,
        Integer estimateMinutes,
        String tasteTags,
        /** 一句话说明为什么抽到它 */
        String reason,
        Integer candidateCount,
        Integer rejectedCount,
        Integer maxReject,
        boolean exhausted,
        /** 该时段常吃 Top3，对应「老规矩」 */
        List<Habit> habits) {

    public record Habit(Long dishId, String name, Integer count) {
    }
}
