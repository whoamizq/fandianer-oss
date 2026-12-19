package com.fandianer.app.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fandianer.domain.entity.CookSession;
import com.fandianer.domain.entity.DailySummary;
import com.fandianer.domain.entity.Dish;
import com.fandianer.domain.entity.MealOrderDish;
import com.fandianer.domain.mapper.CookSessionMapper;
import com.fandianer.domain.mapper.DailySummaryMapper;
import com.fandianer.domain.mapper.DishMapper;
import com.fandianer.domain.mapper.MealOrderDishMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 日聚合。
 * <p>
 * 统计接口一律读 daily_summary，不在请求里实时 SUM。
 * 写入时机：一顿饭做完、手动补录之后，以及每天凌晨的定时任务兜底。
 * <p>
 * 顿级之后两个数不能再混：
 * <ul>
 *   <li>meal_count：几顿 = 几条会话，平均一顿的分母；</li>
 *   <li>dish_count：几道菜 = 这一天各顿里没被换掉的菜条数，只用来叙述。</li>
 * </ul>
 * 蔬菜占比、油炸次数按菜算，也从 meal_order_dish 取，不再依赖会话上的 dish_id。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DailySummaryService {

    /** 油炸：cooking_method = 5 */
    private static final int METHOD_FRIED = 5;

    private final DailySummaryMapper summaryMapper;
    private final CookSessionMapper sessionMapper;
    private final MealOrderDishMapper orderDishMapper;
    private final DishMapper dishMapper;

    /**
     * 重算某一天。幂等，随时可以调。
     */
    @Transactional(rollbackFor = Exception.class)
    public void recalcDay(Long familyId, LocalDate date) {
        List<CookSession> sessions = sessionMapper.selectDoneByDay(familyId,
                date.atStartOfDay(), date.plusDays(1).atStartOfDay());

        int totalSeconds = sessions.stream()
                .mapToInt(s -> s.getTotalSeconds() == null ? 0 : s.getTotalSeconds()).sum();
        int mealCount = sessions.size();

        List<Long> orderIds = sessions.stream().map(CookSession::getOrderId)
                .filter(Objects::nonNull).distinct().toList();
        List<MealOrderDish> dishes = orderIds.isEmpty() ? List.of()
                : orderDishMapper.selectList(Wrappers.<MealOrderDish>lambdaQuery()
                .in(MealOrderDish::getOrderId, orderIds)
                .eq(MealOrderDish::getIsReplaced, 0));
        int dishCount = dishes.size();

        Set<Long> dishIds = dishes.stream().map(MealOrderDish::getDishId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Dish> dishMap = dishIds.isEmpty() ? Map.of()
                : dishMapper.selectByIds(dishIds).stream()
                .collect(Collectors.toMap(Dish::getId, d -> d, (a, b) -> a));

        int veggieSum = 0;
        int veggieN = 0;
        int fried = 0;
        for (MealOrderDish od : dishes) {
            Dish d = dishMap.get(od.getDishId());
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
        }
        int veggieLevel = veggieN == 0 ? 0 : (int) Math.round((double) veggieSum / veggieN);

        DailySummary existing = summaryMapper.selectOne(Wrappers.<DailySummary>lambdaQuery()
                .eq(DailySummary::getFamilyId, familyId)
                .eq(DailySummary::getStatDate, date)
                .last("LIMIT 1"));

        int streak = mealCount == 0 ? 0 : calcStreak(familyId, date);

        if (existing == null) {
            DailySummary row = new DailySummary();
            row.setFamilyId(familyId);
            row.setStatDate(date);
            row.setTotalSeconds(totalSeconds);
            row.setMealCount(mealCount);
            row.setDishCount(dishCount);
            row.setVeggieLevel(veggieLevel);
            row.setFriedCount(fried);
            row.setStreakDays(streak);
            summaryMapper.insert(row);
        } else {
            existing.setTotalSeconds(totalSeconds);
            existing.setMealCount(mealCount);
            existing.setDishCount(dishCount);
            existing.setVeggieLevel(veggieLevel);
            existing.setFriedCount(fried);
            existing.setStreakDays(streak);
            summaryMapper.updateById(existing);
        }
    }

    /**
     * 连续天数：从昨天往前数，遇到空档就停。
     * 只往回看 60 天，足够长了，也不需要全表扫。
     */
    private int calcStreak(Long familyId, LocalDate date) {
        List<DailySummary> before = summaryMapper.selectBefore(familyId, date, 60);
        int streak = 1;
        LocalDate expect = date.minusDays(1);
        for (DailySummary s : before) {
            if (!expect.equals(s.getStatDate())) {
                break;
            }
            // 老行的 meal_count 是迁移回填的，dish_count 也可能为 0；两个都为 0 才算没做饭
            boolean cooked = (s.getMealCount() != null && s.getMealCount() > 0)
                    || (s.getDishCount() != null && s.getDishCount() > 0);
            if (!cooked) {
                break;
            }
            streak++;
            expect = expect.minusDays(1);
        }
        return streak;
    }

    public DailySummary get(Long familyId, LocalDate date) {
        return summaryMapper.selectOne(Wrappers.<DailySummary>lambdaQuery()
                .eq(DailySummary::getFamilyId, familyId)
                .eq(DailySummary::getStatDate, date)
                .last("LIMIT 1"));
    }
}
