package com.fandianer.app.vo;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 做饭会话（顿级）。
 * <p>
 * 一顿一条时间线：备菜是共享的，炒菜是连着炒的，按菜各算一遍会把一顿饭的时长放大成 N 倍。
 * 菜只作为清单挂在会话下面，勾一道记一个 done_time，不影响计时。
 * <p>
 * elapsedSeconds 由服务端算好返回，前端只负责每帧插值显示。
 * 这样即使手机时间被改过、或从后台回来，数字也不会飘。
 */
public record CookSessionVO(
        /** 会话 id；还没点「开始做饭」时是 null */
        Long id,
        Long orderId,
        LocalDate orderDate,
        Integer mealType,
        String mealTypeText,
        Integer round,
        /** 「番茄炒蛋 等 3 道」 */
        String title,
        /** 首道菜的封面，列表里当缩略图 */
        String coverUrl,
        Integer status,
        String statusText,
        LocalDateTime startTime,
        /** 整顿已进行秒数，已扣暂停 */
        Integer elapsedSeconds,
        Integer totalSeconds,
        Integer pauseSeconds,
        boolean paused,
        /** 这次暂停是不是「离开页面自动停的」。自动停的在重新进厨房页时可以直接续上 */
        boolean pausedAuto,
        Integer currentStageType,
        String currentStageText,
        /** 当前阶段已进行秒数 */
        Integer currentStageElapsed,
        /** 这一顿所有菜预估耗时之和，只用来给个心理预期 */
        Integer estimateMinutes,
        Integer isAbnormal,
        Integer isManual,
        List<Dish> dishes,
        List<Stage> stages) {

    /** 这一顿里的每道菜。done 只是进度标记，和计时无关。 */
    public record Dish(
            Long orderDishId,
            Long dishId,
            String name,
            String coverUrl,
            Integer estimateMinutes,
            boolean done,
            LocalDateTime doneTime) {
    }

    public record Stage(
            Integer type,
            String typeText,
            LocalDateTime startTime,
            LocalDateTime endTime,
            Integer durationSeconds) {
    }
}
