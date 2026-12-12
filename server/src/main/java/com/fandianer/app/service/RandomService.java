package com.fandianer.app.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fandianer.app.dto.OrderCreateDTO;
import com.fandianer.app.dto.RandomPickDTO;
import com.fandianer.app.vo.RandomPickVO;
import com.fandianer.common.context.FamilyContext;
import com.fandianer.common.exception.BizException;
import com.fandianer.common.result.ResultCode;
import com.fandianer.domain.entity.Dish;
import com.fandianer.domain.entity.DishIngredient;
import com.fandianer.domain.entity.Family;
import com.fandianer.domain.entity.FamilyMember;
import com.fandianer.domain.entity.MealOrder;
import com.fandianer.domain.entity.MealOrderDish;
import com.fandianer.domain.entity.RandomPickLog;
import com.fandianer.domain.mapper.DishIngredientMapper;
import com.fandianer.domain.mapper.DishMapper;
import com.fandianer.domain.mapper.FamilyMapper;
import com.fandianer.domain.mapper.FamilyMemberMapper;
import com.fandianer.domain.mapper.MealOrderDishMapper;
import com.fandianer.domain.mapper.MealOrderMapper;
import com.fandianer.domain.mapper.RandomPickLogMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 随机点菜：把「不知道吃啥」变成一个三秒就能结束的动作。
 * <p>
 * 两层结构，顺序不能反：
 * 1. 硬过滤先砍（忌口、辣度、时段、同餐已点、工作日带饭差），砍完还不够就回落。
 * 2. 剩下的加权轮盘赌，权重全为正数，并且每道菜有 0.05 的保底。
 * <p>
 * **保底那一行不许删**：纯按历史偏好抽，两周后永远那五道菜在轮，
 * 用户会说「随机了个寂寞」。留 5% 给冷门菜，才有「咦好久没吃了」的惊喜。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RandomService {

    /** 一次随机最多出 6 张牌 = 初始 1 张 + 换 5 次 */
    private static final int MAX_PICK = 6;
    /** 前端展示用的「还能换几次」 */
    private static final int MAX_REJECT = MAX_PICK - 1;

    /** 时段亲和度的统计窗口 */
    private static final int AFFINITY_DAYS = 90;
    /** 冷启动阈值：这个时段点单不足 5 单就全给中性值 */
    private static final int AFFINITY_COLD_START = 5;

    private static final SecureRandom RANDOM = new SecureRandom();

    private static final List<String> TASTE_TAGS = List.of("下饭", "清淡", "酸甜", "香辣", "汤水");

    private final DishMapper dishMapper;
    private final DishIngredientMapper dishIngredientMapper;
    private final MealOrderMapper mealOrderMapper;
    private final MealOrderDishMapper mealOrderDishMapper;
    private final RandomPickLogMapper pickLogMapper;
    private final FamilyMapper familyMapper;
    private final FamilyMemberMapper memberMapper;
    private final FamilyContext familyContext;
    private final OrderService orderService;

    /* ------------------------------------------------------------ 抽 */

    @Transactional(rollbackFor = Exception.class)
    public RandomPickVO pick(RandomPickDTO dto) {
        Long familyId = familyContext.familyId();
        Long me = familyContext.memberId();
        FamilyMember member = familyContext.member();
        Family family = familyMapper.selectById(familyId);

        LocalDate today = LocalDate.now();
        int mealType = dto.getMealType() != null ? dto.getMealType()
                : OrderService.inferMealType(LocalDateTime.now());
        LocalDate orderDate = dto.getOrderDate() == null ? today : dto.getOrderDate();

        List<RandomPickVO.Habit> habits = habits(mealType);

        int rejectedToday = pickLogMapper.countRejectedToday(me, today, mealType);
        if (rejectedToday >= MAX_PICK) {
            // 换满了就别再给了，再给就是折磨人。直接给出口。
            return new RandomPickVO(null, null, null, null, null, null, null, null,
                    "这个点换了 " + MAX_REJECT + " 次了，要不今天随便做点？",
                    0, rejectedToday, MAX_REJECT, true, habits);
        }

        boolean lunchBox = dto.getForLunchBox() != null ? dto.getForLunchBox() : mealType == 1;
        int spicyLimit = resolveSpicyLimit(member, family);
        Set<Long> blocked = blockedDishIds(family, member);
        Set<Long> alreadyOrdered = dishIdsOrdered(orderDate, mealType, familyId);
        Set<Long> exclude = dto.getExcludeDishIds() == null ? Set.of()
                : new HashSet<>(dto.getExcludeDishIds());

        List<Dish> all = dishMapper.selectList(Wrappers.<Dish>lambdaQuery()
                .in(Dish::getFamilyId, FamilyContext.TEMPLATE_FAMILY_ID, familyId)
                .eq(Dish::getStatus, 1));

        List<Dish> pool = filter(all, blocked, spicyLimit, mealBitOf(mealType), alreadyOrdered, exclude, lunchBox);

        // 今天这顿已经换掉的菜不给了。菜少的时候（晚饭池子只有几道）不排掉，
        // 轮盘会一直把同一道推回来，人看到的就是「换了一批，还是它」。
        Set<Long> rejectedIds = new HashSet<>(pickLogMapper.listRejectedDishIdsToday(me, today, mealType));
        rejectedIds.removeAll(exclude);
        boolean wrappedAround = false;
        if (!rejectedIds.isEmpty()) {
            Set<Long> excludePlus = new HashSet<>(exclude);
            excludePlus.addAll(rejectedIds);
            List<Dish> narrowed = filter(all, blocked, spicyLimit, mealBitOf(mealType), alreadyOrdered, excludePlus, lunchBox);
            if (!narrowed.isEmpty()) {
                pool = narrowed;
            } else {
                // 全被换光了：宁可转一圈回到第一道，也不能给个空池子
                wrappedAround = true;
            }
        }

        // 夜宵池太窄：回落到午+晚的池子，文案上说「这个点还能做」
        int fallbackMealBit = 0;
        if (pool.isEmpty() && mealType == 4) {
            fallbackMealBit = 2 | 4;
            pool = filter(all, blocked, spicyLimit, fallbackMealBit, alreadyOrdered, exclude, false);
        }
        if (pool.isEmpty()) {
            return new RandomPickVO(null, null, null, null, null, null, null, null,
                    "菜谱库把你卡住了：可能忌口、辣度、时段三重过滤后没剩下什么",
                    0, rejectedToday, MAX_REJECT, false, habits);
        }

        Map<Long, Double> weights = computeWeights(pool, familyId, me, member, mealType);
        Dish picked = roulette(pool, weights);

        String topWeights = weights.entrySet().stream()
                .sorted(Map.Entry.<Long, Double>comparingByValue().reversed())
                .limit(5)
                .map(e -> e.getKey() + ":" + String.format("%.2f", e.getValue()))
                .collect(Collectors.joining(","));

        RandomPickLog log = new RandomPickLog();
        log.setFamilyId(familyId);
        log.setMemberId(me);
        log.setPickDate(today);
        log.setMealType(mealType);
        log.setDishId(picked.getId());
        log.setIsAccepted(0);
        log.setCandidateCount(pool.size());
        log.setTopWeights(topWeights);
        log.setIsOffline(0);
        pickLogMapper.insert(log);

        String reason = reasonOf(picked, weights.get(picked.getId()), mealType, fallbackMealBit != 0);
        if (wrappedAround) {
            reason = "这顿能换的菜都换过了，转一圈还是它";
        }

        return new RandomPickVO(
                log.getId(), picked.getId(), picked.getName(), picked.getCoverUrl(),
                picked.getLunchScore(), picked.getSpicyLevel(), picked.getEstimateMinutes(),
                picked.getTasteTags(), reason, pool.size(),
                rejectedToday, MAX_REJECT, false, habits);
    }

    /** 「换一个」：不动日志，只回还能换几次。日志里的 is_accepted 本来就是 0。 */
    public int reject(Long pickId) {
        RandomPickLog log = pickLogMapper.selectById(pickId);
        if (log == null || !familyContext.memberId().equals(log.getMemberId())) {
            throw new BizException(ResultCode.NOT_FOUND, "这次抽的卡找不到了");
        }
        // 换了 5 次还不行，把前面的记录都算成「都不合口味」的真实负反馈
        return Math.max(0, MAX_REJECT - pickLogMapper.countRejectedToday(
                log.getMemberId(), log.getPickDate(), log.getMealType()));
    }

    /** 「就它了」：日志转正，同时落进订单明细 */
    @Transactional(rollbackFor = Exception.class)
    public Long accept(Long pickId, LocalDate orderDate, Integer mealType, Integer servings) {
        Long familyId = familyContext.familyId();
        RandomPickLog log = pickLogMapper.selectById(pickId);
        if (log == null || !familyId.equals(log.getFamilyId())) {
            throw new BizException(ResultCode.NOT_FOUND, "这次抽的卡找不到了");
        }
        if (Objects.equals(log.getIsAccepted(), 1)) {
            throw new BizException(ResultCode.BIZ_ERROR, "这张牌已经采纳过了");
        }
        log.setIsAccepted(1);
        pickLogMapper.updateById(log);

        LocalDate date = orderDate == null ? log.getPickDate() : orderDate;
        int meal = mealType == null ? log.getMealType() : mealType;

        MealOrder existing = mealOrderMapper.selectOne(Wrappers.<MealOrder>lambdaQuery()
                .eq(MealOrder::getFamilyId, familyId)
                .eq(MealOrder::getOrderDate, date)
                .eq(MealOrder::getMealType, meal)
                .last("LIMIT 1"));

        if (existing == null) {
            OrderCreateDTO dto = new OrderCreateDTO();
            dto.setOrderDate(date);
            dto.setMealType(meal);
            dto.setDishIds(List.of(log.getDishId()));
            dto.setSource(2);
            dto.setServings(servings);
            return orderService.create(dto);
        }
        return orderService.appendDish(existing.getId(), log.getDishId(), 2);
    }

    /* ------------------------------------------------------------ 老规矩 */

    /** 该时段常吃 Top3。没有历史就退回「做过最多的三道」。 */
    public List<RandomPickVO.Habit> habits(Integer mealType) {
        Long familyId = familyContext.familyId();
        int meal = mealType == null ? OrderService.inferMealType(LocalDateTime.now()) : mealType;

        List<Map<String, Object>> rows = pickLogMapper.countOrderedByDish(familyId, meal,
                LocalDate.now().minusDays(AFFINITY_DAYS));

        List<RandomPickVO.Habit> result = new ArrayList<>();
        if (!rows.isEmpty()) {
            Set<Long> ids = rows.stream().map(r -> toLong(r.get("dishId")))
                    .filter(Objects::nonNull).collect(Collectors.toSet());
            Map<Long, String> names = dishMapper.selectByIds(ids).stream()
                    .collect(Collectors.toMap(Dish::getId, Dish::getName, (a, b) -> a));
            rows.stream()
                    .sorted((a, b) -> Integer.compare(toInt(b.get("cnt")), toInt(a.get("cnt"))))
                    .limit(3)
                    .forEach(r -> {
                        Long id = toLong(r.get("dishId"));
                        result.add(new RandomPickVO.Habit(id, names.getOrDefault(id, "这道菜"), toInt(r.get("cnt"))));
                    });
        }
        if (result.isEmpty()) {
            dishMapper.selectList(Wrappers.<Dish>lambdaQuery()
                            .in(Dish::getFamilyId, FamilyContext.TEMPLATE_FAMILY_ID, familyId)
                            .eq(Dish::getStatus, 1)
                            .orderByDesc(Dish::getCookCount)
                            .last("LIMIT 3"))
                    .forEach(d -> result.add(new RandomPickVO.Habit(d.getId(), d.getName(), 0)));
        }
        return result;
    }

    /* ------------------------------------------------------------ 权重 */

    private Map<Long, Double> computeWeights(List<Dish> pool, Long familyId, Long me,
                                             FamilyMember member, int mealType) {
        // timeAffinity
        Map<Long, Integer> orderCounts = new HashMap<>();
        List<Map<String, Object>> rows = pickLogMapper.countOrderedByDish(familyId, mealType,
                LocalDate.now().minusDays(AFFINITY_DAYS));
        int totalOrders = 0;
        for (Map<String, Object> r : rows) {
            Long dishId = toLong(r.get("dishId"));
            int cnt = toInt(r.get("cnt"));
            if (dishId != null) {
                orderCounts.put(dishId, cnt);
                totalOrders += cnt;
            }
        }
        int maxCount = orderCounts.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        boolean coldStart = totalOrders < AFFINITY_COLD_START;

        // recentPenalty：近 7 天真的做过几次
        Map<Long, Integer> recent7 = toCountMap(dishMapper.countRecentCooks(familyId,
                LocalDate.now().minusDays(7).atStartOfDay()));

        // rejectPenalty：近 14 天被换掉几次
        Map<Long, Integer> rejected = toCountMap(pickLogMapper.countRejectedByDish(familyId,
                LocalDate.now().minusDays(14)));

        // cravingFactor：历史评分均值
        Map<Long, Double> ratings = new HashMap<>();
        for (Map<String, Object> r : mealOrderDishMapper.selectAvgRatingByDish(familyId)) {
            Long dishId = toLong(r.get("dishId"));
            Object avg = r.get("avgRating");
            if (dishId != null && avg instanceof Number n) {
                ratings.put(dishId, n.doubleValue());
            }
        }

        Set<String> myTastes = parseTastes(member.getTasteTags());
        Map<Long, Double> weights = new HashMap<>(pool.size());
        for (Dish d : pool) {
            double timeAffinity;
            if (coldStart) {
                timeAffinity = 0.5;
            } else {
                int cnt = orderCounts.getOrDefault(d.getId(), 0);
                timeAffinity = maxCount == 0 ? 0.5 : (double) cnt / maxCount;
            }

            double tasteMatch = 0;
            if (!myTastes.isEmpty() && d.getTasteTags() != null) {
                Set<String> dishTags = parseTastes(d.getTasteTags());
                long hit = dishTags.stream().filter(myTastes::contains).count();
                tasteMatch = Math.min(1.0, hit / 3.0);
            }

            double recentPenalty = Math.min(1.0, recent7.getOrDefault(d.getId(), 0) / 3.0);
            double rejectPenalty = Math.min(1.0, rejected.getOrDefault(d.getId(), 0) / 3.0);

            double lunchFactor = switch (nzInt(d.getLunchScore(), 2)) {
                case 3 -> 1.0;
                case 1 -> 0.0;
                default -> 0.5;
            };
            double cravingFactor = ratings.getOrDefault(d.getId(), 0.0) / 5.0;

            double w = 1.0
                    + 0.8 * timeAffinity
                    + 0.5 * tasteMatch
                    - 0.4 * recentPenalty
                    - 0.6 * rejectPenalty
                    + 0.2 * lunchFactor
                    + 0.3 * cravingFactor;

            // 保底权重，不许删。删了就成了信息茧房。
            w = Math.max(w, 0.05);
            weights.put(d.getId(), w);
        }
        return weights;
    }

    private Dish roulette(List<Dish> pool, Map<Long, Double> weights) {
        double total = pool.stream().mapToDouble(d -> weights.getOrDefault(d.getId(), 0.05)).sum();
        double r = RANDOM.nextDouble() * total;
        for (Dish d : pool) {
            r -= weights.getOrDefault(d.getId(), 0.05);
            if (r <= 0) {
                return d;
            }
        }
        return pool.get(pool.size() - 1);
    }

    private String reasonOf(Dish d, Double weight, int mealType, boolean fallback) {
        if (fallback) {
            return "这个点菜太少，从午晚饭里挑的";
        }
        if (nzInt(d.getCookCount(), 0) == 0) {
            return "还没做过，试试新的";
        }
        if (nzInt(d.getLunchScore(), 2) == 3 && mealType == 1) {
            return "带饭不塌，中午热了也好吃";
        }
        if (weight != null && weight >= 1.6) {
            return "当前时段常点";
        }
        return "换个口味，别老那几道";
    }

    /* ------------------------------------------------------------ 过滤 */

    private List<Dish> filter(List<Dish> all, Set<Long> blocked, int spicyLimit, int mealBit,
                              Set<Long> alreadyOrdered, Set<Long> exclude, boolean lunchBox) {
        return all.stream()
                .filter(d -> !blocked.contains(d.getId()))
                .filter(d -> nzInt(d.getSpicyLevel(), 0) <= spicyLimit)
                .filter(d -> mealBit == 0 || (nzInt(d.getMealTimeMask(), 6) & mealBit) != 0)
                .filter(d -> !alreadyOrdered.contains(d.getId()))
                .filter(d -> !exclude.contains(d.getId()))
                .filter(d -> !lunchBox || nzInt(d.getLunchScore(), 2) != 1)
                .toList();
    }

    /** 家庭忌口 + 个人忌口的并集，命中即剔除 */
    private Set<Long> blockedDishIds(Family family, FamilyMember member) {
        Set<Long> ingredientIds = new LinkedHashSet<>();
        ingredientIds.addAll(parseIds(family == null ? null : family.getAvoidIngredients()));
        ingredientIds.addAll(parseIds(member == null ? null : member.getAvoidIngredients()));
        if (ingredientIds.isEmpty()) {
            return Set.of();
        }
        return dishIngredientMapper.selectList(Wrappers.<DishIngredient>lambdaQuery()
                        .in(DishIngredient::getIngredientId, ingredientIds))
                .stream().map(DishIngredient::getDishId).collect(Collectors.toSet());
    }

    /** 这一餐已经点过的菜，避免同餐重复 */
    private Set<Long> dishIdsOrdered(LocalDate date, int mealType, Long familyId) {
        List<MealOrder> orders = mealOrderMapper.selectList(Wrappers.<MealOrder>lambdaQuery()
                .eq(MealOrder::getFamilyId, familyId)
                .eq(MealOrder::getOrderDate, date)
                .eq(MealOrder::getMealType, mealType)
                .ne(MealOrder::getStatus, MealOrder.STATUS_CANCELLED));
        if (orders.isEmpty()) {
            return Set.of();
        }
        List<Long> orderIds = orders.stream().map(MealOrder::getId).toList();
        return mealOrderDishMapper.selectList(Wrappers.<MealOrderDish>lambdaQuery()
                        .in(MealOrderDish::getOrderId, orderIds)
                        .eq(MealOrderDish::getIsReplaced, 0))
                .stream().map(MealOrderDish::getDishId).collect(Collectors.toSet());
    }

    private int resolveSpicyLimit(FamilyMember member, Family family) {
        // -1 = 跟家里一样；0 是「不辣」，也要当真，不能当成没设
        if (member != null && member.getSpicyLimit() != null && member.getSpicyLimit() >= 0) {
            return member.getSpicyLimit();
        }
        return family == null || family.getSpicyLimit() == null ? 3 : family.getSpicyLimit();
    }

    private static int mealBitOf(int mealType) {
        return switch (mealType) {
            case 3 -> 1;
            case 1 -> 2;
            case 2 -> 4;
            case 4 -> 8;
            default -> 0;
        };
    }

    private Set<String> parseTastes(String raw) {
        if (raw == null || raw.isBlank()) {
            return Set.of();
        }
        return java.util.Arrays.stream(raw.split(","))
                .map(String::trim).filter(s -> !s.isEmpty())
                .filter(TASTE_TAGS::contains)
                .collect(Collectors.toSet());
    }

    private Set<Long> parseIds(String raw) {
        if (raw == null || raw.isBlank()) {
            return Set.of();
        }
        Set<Long> ids = new LinkedHashSet<>();
        for (String s : raw.split(",")) {
            try {
                if (!s.isBlank()) {
                    ids.add(Long.parseLong(s.trim()));
                }
            } catch (NumberFormatException ignored) {
                // 一行脏数据不该让整个随机不可用
            }
        }
        return ids;
    }

    private Map<Long, Integer> toCountMap(List<Map<String, Object>> rows) {
        Map<Long, Integer> map = new HashMap<>();
        for (Map<String, Object> r : rows) {
            Long dishId = toLong(r.get("dishId"));
            if (dishId != null) {
                map.put(dishId, toInt(r.get("cnt")));
            }
        }
        return map;
    }

    private Long toLong(Object v) {
        return v instanceof Number n ? n.longValue() : null;
    }

    private int toInt(Object v) {
        return v instanceof Number n ? n.intValue() : 0;
    }

    private static int nzInt(Integer v, int def) {
        return v == null ? def : v;
    }
}
