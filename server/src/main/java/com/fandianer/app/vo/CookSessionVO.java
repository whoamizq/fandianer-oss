package com.fandianer.app.vo;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 做饭会话。
 * <p>
 * elapsedSeconds 由服务端算好返回，前端只负责每帧插值显示。
 * 这样即使手机时间被改过、或从后台回来，数字也不会飘。
 */
public record CookSessionVO(
        Long id,
        Long orderId,
        Long orderDishId,
        Long dishId,
        String dishName,
        String coverUrl,
        Integer status,
        String statusText,
        LocalDateTime startTime,
        /** 已进行秒数，已扣暂停 */
        Integer elapsedSeconds,
        Integer totalSeconds,
        Integer pauseSeconds,
        boolean paused,
        Integer currentStageType,
        String currentStageText,
        /** 当前阶段已进行秒数 */
        Integer currentStageElapsed,
        Integer estimateMinutes,
        Integer isAbnormal,
        Integer isManual,
        List<Stage> stages) {

    public record Stage(
            Integer type,
            String typeText,
            LocalDateTime startTime,
            LocalDateTime endTime,
            Integer durationSeconds) {
    }
}
