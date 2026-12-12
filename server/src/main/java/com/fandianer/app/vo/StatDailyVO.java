package com.fandianer.app.vo;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 日聚合。给「记录页 / 打卡日历」用。
 * <p>
 * 数字全部来自 daily_summary 与 cook_session，不在请求里实时 SUM 业务表；
 * 唯一例外是当天还没写聚合时，会先幂等补算一次。
 * <p>
 * 阶段耗时带 percent，前端画横向条形图不用自己算比例。
 */
public record StatDailyVO(
        LocalDate date,
        /** 当天有没有做过饭，前端据此决定显示空状态还是数据 */
        boolean hasCook,
        int totalSeconds,
        int totalMinutes,
        int dishCount,
        /** 每道菜平均秒数 */
        int avgSeconds,
        int veggieLevel,
        /** 低 / 中 / 高，无数据时「暂无」 */
        String veggieText,
        int friedCount,
        int streakDays,
        /** 当天记的花费合计（元），没记就是 0 */
        BigDecimal spendAmount,
        List<Session> sessions) {

    public record Session(
            Long sessionId,
            Long dishId,
            String dishName,
            String coverUrl,
            int totalSeconds,
            int totalMinutes,
            int pauseSeconds,
            /** 0 表示还没评分 */
            Integer rating,
            LocalDateTime endTime,
            /** 手动补录的会话，明细里要标一下 */
            boolean manual,
            List<Stage> stages) {
    }

    public record Stage(
            int type,
            String typeText,
            int seconds,
            /** 占整道菜耗时的百分比，四舍五入 */
            int percent) {
    }
}
