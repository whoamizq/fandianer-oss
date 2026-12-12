package com.fandianer.app.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fandianer.domain.entity.CookSession;
import com.fandianer.domain.entity.DailySummary;
import com.fandianer.domain.entity.Dish;
import com.fandianer.domain.mapper.CookSessionMapper;
import com.fandianer.domain.mapper.DailySummaryMapper;
import com.fandianer.domain.mapper.DishMapper;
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
 * 写入时机：一次做饭完成、手动补录之后，以及每天凌晨的定时任务兜底。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DailySummaryService {

    /** 油炸：cooking_method = 5 */
    private static final int METHOD_FRIED = 5;

    private final DailySummaryMapper summaryMapper;
    private final CookSessionMapper sessionMapper;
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
        int dishCount = sessions.size();

        Set<Long> dishIds = sessions.stream().map(CookSession::getDishId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Dish> dishMap = dishIds.isEmpty() ? Map.of()
                : dishMapper.selectByIds(dishIds).stream()
                .collect(Collectors.toMap(Dish::getId, d -> d, (a, b) -> a));

        int veggieSum = 0;
        int veggieN = 0;
        int fried = 0;
        for (CookSession s : sessions) {
            Dish d = dishMap.get(s.getDishId());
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

        int streak = dishCount == 0 ? 0 : calcStreak(familyId, date);

        if (existing == null) {
            DailySummary row = new DailySummary();
            row.setFamilyId(familyId);
            row.setStatDate(date);
            row.setTotalSeconds(totalSeconds);
            row.setDishCount(dishCount);
            row.setVeggieLevel(veggieLevel);
            row.setFriedCount(fried);
            row.setStreakDays(streak);
            summaryMapper.insert(row);
        } else {
            existing.setTotalSeconds(totalSeconds);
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
            if (s.getDishCount() == null || s.getDishCount() == 0) {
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
