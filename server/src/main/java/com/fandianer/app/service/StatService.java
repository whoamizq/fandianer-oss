package com.fandianer.app.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fandianer.app.vo.StatDailyVO;
import com.fandianer.app.vo.StatWeeklyVO;
import com.fandianer.common.context.FamilyContext;
import com.fandianer.domain.entity.CookSession;
import com.fandianer.domain.entity.CookStage;
import com.fandianer.domain.entity.DailySummary;
import com.fandianer.domain.entity.Dish;
import com.fandianer.domain.entity.MealOrder;
import com.fandianer.domain.entity.MealOrderDish;
import com.fandianer.domain.mapper.CookSessionMapper;
import com.fandianer.domain.mapper.CookStageMapper;
import com.fandianer.domain.mapper.DailySummaryMapper;
import com.fandianer.domain.mapper.DishMapper;
import com.fandianer.domain.mapper.MealOrderDishMapper;
import com.fandianer.domain.mapper.MealOrderMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 统计：日聚合明细 + 周报三句话。
 * <p>
 * 口径约定（改之前先想清楚，这几个数会互相印证）：
 * <ul>
 *   <li>「顿」按订单算，一餐多菜只算一顿；「道」按会话算。</li>
 *   <li>只统计 status=4（完成）且 is_abnormal=0 的会话，中止和异常收尾都不算。</li>
 *   <li>手动补录的会话进当日明细和总数，但不进菜品均值、也不当周报「第一次」基准。</li>
 *   <li>总和优先读 daily_summary，缺了才现场补算，请求里不做大范围实时 SUM。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StatService {

    /** 油炸：cooking_method = 5 */
    private static final int METHOD_FRIED = 5;

    private final DailySummaryService dailySummaryService;
    private final DailySummaryMapper summaryMapper;
    private final CookSessionMapper sessionMapper;
    private final CookStageMapper stageMapper;
    private final MealOrderDishMapper orderDishMapper;
    private final MealOrderMapper orderMapper;
    private final DishMapper dishMapper;
    private final FamilyContext familyContext;

    /* ------------------------------------------------------------ 日 */

    public StatDailyVO daily(LocalDate date) {
        Long familyId = familyContext.familyId();
        LocalDate d = date == null ? LocalDate.now() : date;

        List<CookSession> sessions = sessionMapper.selectDoneByDay(familyId,
                d.atStartOfDay(), d.plusDays(1).atStartOfDay());

        DailySummary summary = findSummary(familyId, d);
        // 有会话却没有聚合行：历史数据或刚补录完，补算一次再读，避免前端看到一天有菜但数字是 0
        if (summary == null && !sessions.isEmpty()) {
            dailySummaryService.recalcDay(familyId, d);
            summary = findSummary(familyId, d);
        }

        Spend spend = spendOf(familyId, d, d);

        if (sessions.isEmpty()) {
            return new StatDailyVO(d, false, 0, 0, 0, 0, 0, veggieText(0), 0,
                    summary == null ? 0 : nz(summary.getStreakDays()), spend.amount(), List.of());
        }

        int totalSeconds = summary == null
                ? sessions.stream().mapToInt(s -> nz(s.getTotalSeconds())).sum()
                : nz(summary.getTotalSeconds());
        int dishCount = summary == null ? sessions.size() : nz(summary.getDishCount());

        List<StatDailyVO.Session> items = buildSessions(sessions);

        return new StatDailyVO(
                d, true,
                totalSeconds,
                toMinutes(totalSeconds),
                dishCount,
                dishCount == 0 ? 0 : totalSeconds / dishCount,
                summary == null ? 0 : nz(summary.getVeggieLevel()),
                veggieText(summary == null ? 0 : nz(summary.getVeggieLevel())),
                summary == null ? 0 : nz(summary.getFriedCount()),
                summary == null ? 1 : nz(summary.getStreakDays()),
                spend.amount(),
                items);
    }

    /** 明细：菜名、评分、三段耗时，全是一次批量查回来的 */
    private List<StatDailyVO.Session> buildSessions(List<CookSession> sessions) {
        Set<Long> dishIds = sessions.stream().map(CookSession::getDishId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Dish> dishMap = dishIds.isEmpty() ? Map.of()
                : dishMapper.selectByIds(dishIds).stream()
                .collect(Collectors.toMap(Dish::getId, x -> x, (a, b) -> a));

        List<Long> orderDishIds = sessions.stream().map(CookSession::getOrderDishId)
                .filter(Objects::nonNull).toList();
        Map<Long, Integer> ratingMap = orderDishIds.isEmpty() ? Map.of()
                : orderDishMapper.selectByIds(orderDishIds).stream()
                .filter(x -> x.getRating() != null)
                .collect(Collectors.toMap(MealOrderDish::getId, MealOrderDish::getRating, (a, b) -> a));

        List<Long> sessionIds = sessions.stream().map(CookSession::getId).toList();
        Map<Long, List<CookStage>> stageMap = sessionIds.isEmpty() ? Map.of()
                : stageMapper.selectBySessionIds(sessionIds).stream()
                .collect(Collectors.groupingBy(CookStage::getSessionId));

        List<StatDailyVO.Session> out = new ArrayList<>(sessions.size());
        for (CookSession s : sessions) {
            Dish dish = s.getDishId() == null ? null : dishMap.get(s.getDishId());
            int total = nz(s.getTotalSeconds());

            List<StatDailyVO.Stage> stages = stageMap
                    .getOrDefault(s.getId(), List.of()).stream()
                    .map(st -> new StatDailyVO.Stage(
                            nz(st.getStageType()),
                            stageText(st.getStageType()),
                            nz(st.getDurationSeconds()),
                            total <= 0 || st.getDurationSeconds() == null
                                    ? 0 : Math.round(st.getDurationSeconds() * 100f / total)))
                    .toList();

            out.add(new StatDailyVO.Session(
                    s.getId(),
                    s.getDishId(),
                    dish == null ? "未知菜品" : dish.getName(),
                    dish == null ? null : dish.getCoverUrl(),
                    total,
                    toMinutes(total),
                    nz(s.getPauseSeconds()),
                    s.getOrderDishId() == null ? null : ratingMap.get(s.getOrderDishId()),
                    s.getEndTime(),
                    s.getIsManual() != null && s.getIsManual() == 1,
                    stages));
        }
        out.sort(Comparator.comparing(StatDailyVO.Session::endTime,
                Comparator.nullsLast(Comparator.<java.time.LocalDateTime>naturalOrder())));
        return out;
    }

    /* ------------------------------------------------------------ 周 */

    public StatWeeklyVO weekly(LocalDate weekStart) {
        Long familyId = familyContext.familyId();
        LocalDate ws = weekStart == null
                ? ShoppingService.weekStartOf(LocalDate.now())
                : ShoppingService.weekStartOf(weekStart);
        LocalDate we = ws.plusDays(6);

        List<CookSession> sessions = sessionMapper.selectDoneInRange(familyId,
                ws.atStartOfDay(), we.plusDays(1).atStartOfDay());

        Spend spend = spendOf(familyId, ws, we);

        if (sessions.isEmpty()) {
            return new StatWeeklyVO(ws, we, 0, 0, 0, 0,
                    spend.amount(), spend.meals(), avgCost(spend),
                    0, veggieText(0), 0, 0,
                    null, null,
                    List.of("本周还没开火，去点一道菜吧。"),
                    buildDays(ws, sessions));
        }

        // 顿：一餐多菜只算一顿；orderId 缺失时退回按会话数算
        long orders = sessions.stream().map(CookSession::getOrderId)
                .filter(Objects::nonNull).distinct().count();
        int cookCount = orders == 0 ? sessions.size() : (int) orders;
        int dishCount = sessions.size();
        int totalSeconds = sessions.stream().mapToInt(s -> nz(s.getTotalSeconds())).sum();

        Set<Long> dishIds = sessions.stream().map(CookSession::getDishId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Dish> dishMap = dishIds.isEmpty() ? Map.of()
                : dishMapper.selectByIds(dishIds).stream()
                .collect(Collectors.toMap(Dish::getId, x -> x, (a, b) -> a));

        int veggieSum = 0;
        int veggieN = 0;
        int fried = 0;
        Map<Long, Integer> dishTimes = new LinkedHashMap<>();
        for (CookSession s : sessions) {
            Dish d = s.getDishId() == null ? null : dishMap.get(s.getDishId());
            if (d == null) {
                continue;
            }
            if (d.getVeggieRatio() != null) {
                veggieSum += d.getVeggieRatio();
                veggieN++;
            }
            if (d.getCookingMethod() != null && d.getCookingMethod() == METHOD_FRIED) {
                fried++;
            }
            dishTimes.merge(s.getDishId(), 1, Integer::sum);
        }
        int veggieLevel = veggieN == 0 ? 0 : (int) Math.round((double) veggieSum / veggieN);
        int avgMinutes = cookCount == 0 ? 0 : Math.round(totalSeconds / 60f / cookCount);

        StatWeeklyVO.TopDish top = dishTimes.entrySet().stream()
                .max(Comparator.comparingInt(Map.Entry<Long, Integer>::getValue))
                .map(e -> {
                    Dish d = dishMap.get(e.getKey());
                    return new StatWeeklyVO.TopDish(e.getKey(),
                            d == null ? "未知菜品" : d.getName(), e.getValue());
                })
                .orElse(null);

        Integer improve = top == null ? null : improveOf(familyId, top.dishId(), we);

        List<String> sentences = new ArrayList<>(3);
        sentences.add(String.format("本周做了 %d 顿饭，平均 %s。", cookCount, humanMinutes(avgSecondsOf(totalSeconds, cookCount))));
        sentences.add(String.format("蔬菜占比 %s，油炸 %d 次。", veggieText(veggieLevel), fried));
        if (top != null) {
            sentences.add(improve != null && improve > 0
                    ? String.format("最常做的是%s，你已经比第一次快了 %s。", top.name(), humanMinutes(improve * 60))
                    : String.format("最常做的是%s，本周做了 %d 次。", top.name(), top.count()));
        }

        return new StatWeeklyVO(ws, we, cookCount, dishCount, toMinutes(totalSeconds), avgMinutes,
                spend.amount(), spend.meals(), avgCost(spend),
                veggieLevel, veggieText(veggieLevel), fried, maxStreak(familyId, ws, we),
                top, improve, sentences, buildDays(ws, sessions));
    }

    /**
     * 第一次 vs 本周内最近一次的差距，单位分钟。
     * <p>
     * 「最近一次」限定在本周结束之前，不能用全库最后一次：翻看上周的周报时，
     * 如果这道菜本周还做过一次，拿那一次当基准会得到「上周就快了 15 分钟」这种穿越文案。
     * 只有一次记录时给 null，别硬编「快了 0 分钟」。
     */
    private Integer improveOf(Long familyId, Long dishId, LocalDate weekEnd) {
        CookSession first = sessionMapper.selectFirstDoneByDish(familyId, dishId);
        CookSession last = sessionMapper.selectLastDoneByDishBefore(familyId, dishId,
                weekEnd.plusDays(1).atStartOfDay());
        if (first == null || last == null || Objects.equals(first.getId(), last.getId())) {
            return null;
        }
        return Math.round((nz(first.getTotalSeconds()) - nz(last.getTotalSeconds())) / 60f);
    }

    private int maxStreak(Long familyId, LocalDate ws, LocalDate we) {
        List<DailySummary> rows = summaryMapper.selectList(Wrappers.<DailySummary>lambdaQuery()
                .eq(DailySummary::getFamilyId, familyId)
                .between(DailySummary::getStatDate, ws, we));
        return rows.stream().mapToInt(s -> nz(s.getStreakDays())).max().orElse(0);
    }

    /** 一周七个点，给打卡日历画圆点用；没数据的日子也要占位，否则前端要补位 */
    private List<StatWeeklyVO.Day> buildDays(LocalDate ws, List<CookSession> sessions) {
        Map<LocalDate, Integer> counted = sessions.stream()
                .filter(s -> s.getStartTime() != null)
                .collect(Collectors.groupingBy(s -> s.getStartTime().toLocalDate(),
                        Collectors.summingInt(x -> 1)));
        List<StatWeeklyVO.Day> days = new ArrayList<>(7);
        for (int i = 0; i < 7; i++) {
            LocalDate d = ws.plusDays(i);
            int c = counted.getOrDefault(d, 0);
            days.add(new StatWeeklyVO.Day(d, c, c > 0));
        }
        return days;
    }

    /* ------------------------------------------------------------ 记账 */

    /** 一段时间内记过的花费，撤销的单不算 */
    private Spend spendOf(Long familyId, LocalDate from, LocalDate to) {
        List<MealOrder> orders = orderMapper.selectList(Wrappers.<MealOrder>lambdaQuery()
                .eq(MealOrder::getFamilyId, familyId)
                .between(MealOrder::getOrderDate, from, to)
                .ne(MealOrder::getStatus, MealOrder.STATUS_CANCELLED));
        BigDecimal sum = BigDecimal.ZERO;
        int meals = 0;
        for (MealOrder o : orders) {
            BigDecimal c = o.getCostAmount();
            if (c != null && c.signum() > 0) {
                sum = sum.add(c);
                meals++;
            }
        }
        return new Spend(sum.setScale(2, RoundingMode.HALF_UP), meals);
    }

    /** 平均每顿：只除「记过账的顿数」，没记的不能拉低平均 */
    private static BigDecimal avgCost(Spend spend) {
        return spend.meals() == 0 ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                : spend.amount().divide(BigDecimal.valueOf(spend.meals()), 2, RoundingMode.HALF_UP);
    }

    private record Spend(BigDecimal amount, int meals) {
    }

    /* ------------------------------------------------------------ 工具 */

    private DailySummary findSummary(Long familyId, LocalDate date) {
        return summaryMapper.selectOne(Wrappers.<DailySummary>lambdaQuery()
                .eq(DailySummary::getFamilyId, familyId)
                .eq(DailySummary::getStatDate, date)
                .last("LIMIT 1"));
    }

    private static int nz(Integer v) {
        return v == null ? 0 : v;
    }

    private static int toMinutes(int seconds) {
        return seconds <= 0 ? 0 : Math.round(seconds / 60f);
    }

    private static int avgSecondsOf(int totalSeconds, int count) {
        return count <= 0 ? 0 : totalSeconds / count;
    }

    /**
     * 文案里的人话时长。第一次用的时候往往只有几十秒，
     * 直接写「平均 0 分钟」很难看，所以不足一分钟单独说。
     */
    private static String humanMinutes(int seconds) {
        if (seconds <= 0) {
            return "不到 1 分钟";
        }
        int minutes = Math.round(seconds / 60f);
        return minutes < 1 ? "不到 1 分钟" : minutes + " 分钟";
    }

    /** 1低 2中 3高，和 dish.veggie_ratio 的枚举一致 */
    private static String veggieText(int level) {
        return switch (level) {
            case 1 -> "低";
            case 2 -> "中";
            case 3 -> "高";
            default -> "暂无";
        };
    }

    private static String stageText(Integer type) {
        if (type == null) {
            return "未知阶段";
        }
        return switch (type) {
            case CookStage.TYPE_PREP -> "备菜";
            case CookStage.TYPE_COOK -> "烹饪";
            case CookStage.TYPE_FINISH -> "收尾";
            default -> "未知阶段";
        };
    }
}
