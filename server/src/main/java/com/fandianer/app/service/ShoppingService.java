package com.fandianer.app.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fandianer.app.dto.ShoppingAddDTO;
import com.fandianer.app.dto.ShoppingCheckDTO;
import com.fandianer.app.vo.ShoppingCheckResultVO;
import com.fandianer.app.vo.ShoppingListVO;
import com.fandianer.common.context.FamilyContext;
import com.fandianer.common.exception.BizException;
import com.fandianer.common.result.ResultCode;
import com.fandianer.domain.entity.Dish;
import com.fandianer.domain.entity.DishIngredient;
import com.fandianer.domain.entity.Family;
import com.fandianer.domain.entity.FamilyMember;
import com.fandianer.domain.entity.Ingredient;
import com.fandianer.domain.entity.MealOrder;
import com.fandianer.domain.entity.MealOrderDish;
import com.fandianer.domain.entity.ShoppingItem;
import com.fandianer.domain.mapper.DishIngredientMapper;
import com.fandianer.domain.mapper.DishMapper;
import com.fandianer.domain.mapper.FamilyMapper;
import com.fandianer.domain.mapper.FamilyMemberMapper;
import com.fandianer.domain.mapper.IngredientMapper;
import com.fandianer.domain.mapper.MealOrderDishMapper;
import com.fandianer.domain.mapper.MealOrderMapper;
import com.fandianer.domain.mapper.ShoppingItemMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 采购清单。
 * <p>
 * 订单变更后按周重算采购需求，避免加菜、替换与撤销产生累计误差。
 * 重算时保留已有勾选状态、操作成员和手动添加的条目。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ShoppingService {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    /** 固定顺序，贴合超市动线，不按拼音排 */
    private static final Map<Integer, String> CATEGORY_NAMES = Map.of(
            1, "蔬菜",
            2, "肉禽蛋",
            3, "水产",
            4, "豆制品",
            5, "调料",
            6, "干货米面");

    private final ShoppingItemMapper shoppingItemMapper;
    private final MealOrderMapper mealOrderMapper;
    private final MealOrderDishMapper mealOrderDishMapper;
    private final DishIngredientMapper dishIngredientMapper;
    private final DishMapper dishMapper;
    private final IngredientMapper ingredientMapper;
    private final FamilyMemberMapper memberMapper;
    private final FamilyMapper familyMapper;
    private final FamilyContext familyContext;

    /* ------------------------------------------------------------ 查 */

    public ShoppingListVO list(LocalDate weekStart) {
        Long familyId = familyContext.familyId();
        LocalDate ws = weekStart == null ? weekStartOf(LocalDate.now()) : weekStartOf(weekStart);

        List<ShoppingItem> rows = shoppingItemMapper.selectList(Wrappers.<ShoppingItem>lambdaQuery()
                .eq(ShoppingItem::getFamilyId, familyId)
                .eq(ShoppingItem::getWeekStart, ws));

        Map<Long, Ingredient> ingredientMap = loadIngredients(rows);
        Map<Long, FamilyMember> memberMap = loadMembers(rows);

        List<ShoppingListVO.Item> items = rows.stream()
                .map(i -> toItem(i,
                        ingredientMap.get(i.getIngredientId()),
                        // 没人勾选时 checkedBy 为空，Map.of() 不接受 null key，必须先判空
                        i.getCheckedBy() == null ? null : memberMap.get(i.getCheckedBy())))
                .toList();

        int checked = (int) items.stream()
                .filter(i -> i.checkStatus() != null && i.checkStatus() == ShoppingItem.CHECKED).count();
        int haveAtHome = (int) items.stream()
                .filter(i -> i.checkStatus() != null && i.checkStatus() == ShoppingItem.HAVE_AT_HOME).count();

        Map<Integer, List<ShoppingListVO.Item>> byCategory = new LinkedHashMap<>();
        for (ShoppingListVO.Item item : items) {
            Ingredient ing = ingredientMap.get(item.ingredientId());
            int category = ing == null || ing.getCategory() == null ? 9 : ing.getCategory();
            byCategory.computeIfAbsent(category, k -> new ArrayList<>()).add(item);
        }

        List<ShoppingListVO.Group> groups = byCategory.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(e -> new ShoppingListVO.Group(e.getKey(),
                        CATEGORY_NAMES.getOrDefault(e.getKey(), "其他"), e.getValue()))
                .toList();

        return new ShoppingListVO(ws, items.size(), checked, haveAtHome, groups);
    }

    /* ------------------------------------------------------------ 勾选 */

    public ShoppingCheckResultVO check(ShoppingCheckDTO dto) {
        Long familyId = familyContext.familyId();
        ShoppingItem item = shoppingItemMapper.selectById(dto.getId());
        if (item == null || !familyId.equals(item.getFamilyId())) {
            throw new BizException(ResultCode.NOT_FOUND, "这条清单不见了");
        }

        int rows = shoppingItemMapper.checkWithVersion(item.getId(), dto.getVersion(),
                dto.getCheckStatus(), familyContext.memberId(), LocalDateTime.now());
        ShoppingItem latest = shoppingItemMapper.selectById(item.getId());
        ShoppingListVO.Item vo = toItem(latest,
                ingredientMapper.selectById(latest.getIngredientId()),
                latest.getCheckedBy() == null ? null : memberMapper.selectById(latest.getCheckedBy()));

        if (rows == 0) {
            // 别人先动了：把最新状态返回，前端刷新那一行就行，不弹窗打断
            String who = latest.getCheckedBy() == null ? "对方" : nicknameOf(latest.getCheckedBy());
            String when = latest.getCheckedTime() == null ? "" : "（" + latest.getCheckedTime().format(TIME_FMT) + "）";
            return new ShoppingCheckResultVO(false, "已被 " + who + " 改过" + when, vo);
        }
        return new ShoppingCheckResultVO(true, "ok", vo);
    }

    /* ------------------------------------------------------------ 手动追加 / 删除 */

    public Long addManual(ShoppingAddDTO dto) {
        Long familyId = familyContext.familyId();
        LocalDate ws = dto.getWeekStart() == null ? weekStartOf(LocalDate.now()) : weekStartOf(dto.getWeekStart());

        Ingredient ingredient = ingredientMapper.selectById(dto.getIngredientId());
        if (ingredient == null || !ingredient.visibleTo(familyId)) {
            throw new BizException(ResultCode.NOT_FOUND, "没有这个食材");
        }

        // 同周同食材同单位已存在就加量，不新增一行，避免清单里两条「番茄」
        ShoppingItem existing = shoppingItemMapper.selectOne(Wrappers.<ShoppingItem>lambdaQuery()
                .eq(ShoppingItem::getFamilyId, familyId)
                .eq(ShoppingItem::getWeekStart, ws)
                .eq(ShoppingItem::getIngredientId, dto.getIngredientId())
                .eq(ShoppingItem::getUnit, dto.getUnit())
                .last("LIMIT 1"));
        if (existing != null) {
            existing.setNeedAmount(existing.getNeedAmount().add(dto.getAmount()));
            shoppingItemMapper.updateById(existing);
            return existing.getId();
        }

        ShoppingItem item = new ShoppingItem();
        item.setFamilyId(familyId);
        item.setWeekStart(ws);
        item.setIngredientId(dto.getIngredientId());
        item.setNeedAmount(dto.getAmount());
        item.setUnit(dto.getUnit());
        item.setSourceDesc(ShoppingItem.MANUAL_SOURCE);
        item.setCheckStatus(ShoppingItem.UNCHECKED);
        item.setVersion(0);
        shoppingItemMapper.insert(item);
        return item.getId();
    }

    /**
     * 只能删手动加的条目。自动算出来的想跳过，用「家里已有」——
     * 否则下次重算它又回来，用户会觉得「怎么删不掉」。
     */
    public void removeManual(Long id) {
        Long familyId = familyContext.familyId();
        ShoppingItem item = shoppingItemMapper.selectById(id);
        if (item == null || !familyId.equals(item.getFamilyId())) {
            throw new BizException(ResultCode.NOT_FOUND, "这条清单不见了");
        }
        if (!ShoppingItem.MANUAL_SOURCE.equals(item.getSourceDesc())) {
            throw new BizException(ResultCode.PARAM_ERROR, "这道食材是点单带出来的，用「家里已有」跳过它");
        }
        shoppingItemMapper.deleteById(id);
    }

    /* ------------------------------------------------------------ 重算 */

    /** 给接口用的版本：自己取当前家庭 */
    public void rebuildCurrentWeek(LocalDate weekStart) {
        rebuildWeek(familyContext.familyId(), weekStart == null ? LocalDate.now() : weekStart);
    }

    /**
     * 按本周订单重算清单。所有会改变「这周吃什么」的操作最后都调它。
     */
    @Transactional(rollbackFor = Exception.class)
    public void rebuildWeek(Long familyId, LocalDate weekStart) {
        LocalDate ws = weekStartOf(weekStart);
        LocalDate we = ws.plusDays(6);

        Family family = familyMapper.selectById(familyId);
        // 菜谱用量按 1 人份标注。份数优先取这一单自己的（聚会 6 份），没设才用家庭默认
        int familyServings = family == null || family.getDefaultServings() == null
                ? 1 : Math.max(1, family.getDefaultServings());

        List<MealOrder> orders = mealOrderMapper.selectList(Wrappers.<MealOrder>lambdaQuery()
                .eq(MealOrder::getFamilyId, familyId)
                .between(MealOrder::getOrderDate, ws, we)
                .ne(MealOrder::getStatus, MealOrder.STATUS_CANCELLED));

        Aggregation aggregation = aggregate(orders, familyServings);
        Map<String, Agg> aggMap = aggregation.map();
        Map<Long, String> dishNames = aggregation.dishNames();

        // 家里常备的（盐、生抽、油……）默认不进清单，不然每周都在买盐
        Set<Long> aggIngredientIds = aggMap.values().stream().map(a -> a.ingredientId)
                .collect(Collectors.toSet());
        Map<Long, Ingredient> aggIngredients = aggIngredientIds.isEmpty() ? Map.of()
                : ingredientMapper.selectByIds(aggIngredientIds).stream()
                .collect(Collectors.toMap(Ingredient::getId, i -> i, (a, b) -> a));
        aggMap.entrySet().removeIf(e -> {
            Ingredient ing = aggIngredients.get(e.getValue().ingredientId);
            return ing != null && ing.getAlwaysHave() != null && ing.getAlwaysHave() == 1;
        });

        List<ShoppingItem> existing = shoppingItemMapper.selectList(Wrappers.<ShoppingItem>lambdaQuery()
                .eq(ShoppingItem::getFamilyId, familyId)
                .eq(ShoppingItem::getWeekStart, ws));
        Map<String, ShoppingItem> existMap = existing.stream()
                .collect(Collectors.toMap(i -> i.getIngredientId() + "|" + i.getUnit(), i -> i, (a, b) -> a));

        Set<String> keep = new LinkedHashSet<>();
        for (Map.Entry<String, Agg> e : aggMap.entrySet()) {
            String key = e.getKey();
            Agg agg = e.getValue();
            keep.add(key);

            String sourceDesc = agg.dishIds.stream()
                    .map(id -> dishNames.getOrDefault(id, ""))
                    .filter(s -> !s.isEmpty())
                    .distinct().limit(3).collect(Collectors.joining("、"));
            if (sourceDesc.isEmpty()) {
                sourceDesc = "点单";
            }

            ShoppingItem item = existMap.get(key);
            if (item == null) {
                item = new ShoppingItem();
                item.setFamilyId(familyId);
                item.setWeekStart(ws);
                item.setIngredientId(agg.ingredientId);
                item.setUnit(agg.unit);
                item.setNeedAmount(agg.amount);
                item.setSourceDesc(sourceDesc);
                item.setCheckStatus(ShoppingItem.UNCHECKED);
                item.setVersion(0);
                shoppingItemMapper.insert(item);
            } else {
                // 数量可能变了，但勾选状态和勾选人一定要保住
                item.setNeedAmount(agg.amount);
                item.setSourceDesc(sourceDesc);
                shoppingItemMapper.updateById(item);
            }
        }

        // 订单撤销后不再需要的自动项：没勾过的删掉；已经买了的留着，标一句来源已取消
        for (ShoppingItem item : existing) {
            String key = item.getIngredientId() + "|" + item.getUnit();
            if (keep.contains(key) || ShoppingItem.MANUAL_SOURCE.equals(item.getSourceDesc())) {
                continue;
            }
            boolean touched = item.getCheckStatus() != null
                    && (item.getCheckStatus() == ShoppingItem.CHECKED
                    || item.getCheckStatus() == ShoppingItem.HAVE_AT_HOME);
            if (!touched) {
                shoppingItemMapper.deleteById(item.getId());
            } else if (item.getSourceDesc() == null || !item.getSourceDesc().contains("来源已取消")) {
                item.setSourceDesc((item.getSourceDesc() == null ? "点单" : item.getSourceDesc()) + " · 来源已取消");
                shoppingItemMapper.updateById(item);
            }
        }

        log.info("采购清单重算: familyId={}, week={}, 条目={}", familyId, ws, keep.size());
    }

    /* ------------------------------------------------------------ 这一顿 */

    /**
     * 这一顿要买什么。
     * <p>
     * 清单仍然是「一周一张」（同周同食材只留一行，谁勾都算数），
     * 这里把这一单的用量单独算出来、挂到那一行上：勾选状态天然共享，
     * 这一顿勾掉的，整周视图里也是勾掉的——因为本来就是同一行。
     */
    @Transactional(rollbackFor = Exception.class)
    public ShoppingListVO meal(Long orderId) {
        Long familyId = familyContext.familyId();
        MealOrder order = orderId == null ? null : mealOrderMapper.selectById(orderId);
        if (order == null || !familyId.equals(order.getFamilyId())) {
            throw new BizException(ResultCode.NOT_FOUND, "这一单不见了");
        }
        if (order.getStatus() != null && order.getStatus() == MealOrder.STATUS_CANCELLED) {
            throw new BizException(ResultCode.BIZ_ERROR, "这一餐已经撤了，没什么要买的");
        }

        Family family = familyMapper.selectById(familyId);
        int familyServings = family == null || family.getDefaultServings() == null
                ? 1 : Math.max(1, family.getDefaultServings());

        // 平时不重算（GET 不该写库），只有这一顿的食材还没进清单时才补算一次：
        // 否则前端拿到的 id 是空的，勾选没地方落
        Aggregation aggregation = aggregate(List.of(order), familyServings);
        Map<String, Agg> aggMap = aggregation.map();
        // 家里常备的（盐、生抽、油）照样不列，也要先剔掉再判断「清单里有没有」，
        // 否则它们永远不在清单里，就会每次打开都触发一次重算
        Set<Long> aggIngredientIds = aggMap.values().stream().map(a -> a.ingredientId)
                .collect(Collectors.toSet());
        Map<Long, Ingredient> aggIngredients = aggIngredientIds.isEmpty() ? Map.of()
                : ingredientMapper.selectByIds(aggIngredientIds).stream()
                .collect(Collectors.toMap(Ingredient::getId, i -> i, (a, b) -> a));
        aggMap.entrySet().removeIf(e -> {
            Ingredient ing = aggIngredients.get(e.getValue().ingredientId);
            return ing != null && ing.getAlwaysHave() != null && ing.getAlwaysHave() == 1;
        });

        LocalDate ws = weekStartOf(order.getOrderDate());

        List<ShoppingItem> weekRows = weekRowsOf(familyId, ws);
        Set<String> weekKeys = weekRows.stream()
                .map(i -> i.getIngredientId() + "|" + i.getUnit()).collect(Collectors.toSet());
        if (aggMap.keySet().stream().anyMatch(k -> !weekKeys.contains(k))) {
            rebuildWeek(familyId, order.getOrderDate());
            weekRows = weekRowsOf(familyId, ws);
        }
        Map<String, ShoppingItem> weekMap = toKeyMap(weekRows);
        Map<Long, Ingredient> ingredientMap = loadIngredients(weekRows);
        Map<Long, FamilyMember> memberMap = loadMembers(weekRows);

        List<ShoppingListVO.Item> items = new ArrayList<>();
        for (Map.Entry<String, Agg> e : aggMap.entrySet()) {
            Agg agg = e.getValue();
            Ingredient ing = ingredientMap.get(agg.ingredientId);
            // 家里常备的（盐、生抽、油）和整周视图一样不列，不然「这一顿」里全是调料
            if (ing != null && ing.getAlwaysHave() != null && ing.getAlwaysHave() == 1) {
                continue;
            }
            ShoppingItem row = weekMap.get(e.getKey());
            if (row == null) {
                log.warn("这一顿的食材没在周清单里: orderId={}, key={}", orderId, e.getKey());
                continue;
            }
            FamilyMember checker = row.getCheckedBy() == null ? null : memberMap.get(row.getCheckedBy());
            items.add(new ShoppingListVO.Item(
                    row.getId(), agg.ingredientId,
                    ing == null ? "未知食材" : ing.getName(),
                    agg.amount, agg.unit, sourceDescOf(agg, aggregation.dishNames()),
                    row.getCheckStatus(), row.getCheckedBy(),
                    checker == null ? null : initialOf(checker.getNickname()),
                    row.getCheckedTime(), row.getVersion(),
                    // 同时展示本餐用量与整周采购量
                    row.getNeedAmount()));
        }

        int checked = (int) items.stream()
                .filter(i -> i.checkStatus() != null && i.checkStatus() == ShoppingItem.CHECKED).count();
        int haveAtHome = (int) items.stream()
                .filter(i -> i.checkStatus() != null && i.checkStatus() == ShoppingItem.HAVE_AT_HOME).count();

        Map<Integer, List<ShoppingListVO.Item>> byCategory = new LinkedHashMap<>();
        for (ShoppingListVO.Item item : items) {
            Ingredient ing = ingredientMap.get(item.ingredientId());
            int category = ing == null || ing.getCategory() == null ? 9 : ing.getCategory();
            byCategory.computeIfAbsent(category, k -> new ArrayList<>()).add(item);
        }
        List<ShoppingListVO.Group> groups = byCategory.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(e -> new ShoppingListVO.Group(e.getKey(),
                        CATEGORY_NAMES.getOrDefault(e.getKey(), "其他"), e.getValue()))
                .toList();

        return new ShoppingListVO(ws, items.size(), checked, haveAtHome, groups);
    }

    /* ------------------------------------------------------------ 工具 */

    /**
     * 一组订单 → 食材聚合（食材|单位 → 用量 + 来源菜）。
     * 一周清单和「这一顿」共用这一份算法，免得两处算出来的数对不上。
     */
    private Aggregation aggregate(List<MealOrder> orders, int familyServings) {
        Map<String, Agg> aggMap = new LinkedHashMap<>();
        if (!orders.isEmpty()) {
            List<Long> orderIds = orders.stream().map(MealOrder::getId).toList();
            List<MealOrderDish> details = mealOrderDishMapper.selectList(Wrappers.<MealOrderDish>lambdaQuery()
                    .in(MealOrderDish::getOrderId, orderIds)
                    .eq(MealOrderDish::getIsReplaced, 0));
            Set<Long> dishIds = details.stream().map(MealOrderDish::getDishId).collect(Collectors.toSet());

            if (!dishIds.isEmpty()) {
                List<DishIngredient> relations = dishIngredientMapper.selectList(Wrappers.<DishIngredient>lambdaQuery()
                        .in(DishIngredient::getDishId, dishIds)
                        .eq(DishIngredient::getIsOptional, 0));
                Map<Long, List<DishIngredient>> relationByDish = relations.stream()
                        .collect(Collectors.groupingBy(DishIngredient::getDishId));
                Map<Long, Integer> servingsByOrder = orders.stream().collect(Collectors.toMap(
                        MealOrder::getId,
                        o -> o.getServings() == null || o.getServings() < 1 ? familyServings : o.getServings(),
                        (a, b) -> a));

                // 按单算：同一道菜在两单里份数不同，不能共用一个乘数
                for (MealOrderDish d : details) {
                    int servings = servingsByOrder.getOrDefault(d.getOrderId(), familyServings);
                    for (DishIngredient r : relationByDish.getOrDefault(d.getDishId(), List.of())) {
                        String key = r.getIngredientId() + "|" + r.getUnit();
                        BigDecimal amount = r.getAmount() == null ? BigDecimal.ZERO
                                : r.getAmount().multiply(BigDecimal.valueOf(servings));
                        aggMap.computeIfAbsent(key, k -> new Agg(r.getIngredientId(), r.getUnit()))
                                .add(amount, r.getDishId());
                    }
                }
            }
        }

        // 菜名只在拼「来源菜品」时用一次，别在循环里查
        Set<Long> allDishIds = aggMap.values().stream()
                .flatMap(a -> a.dishIds.stream()).collect(Collectors.toSet());
        Map<Long, String> dishNames = allDishIds.isEmpty() ? Map.of()
                : dishMapper.selectByIds(allDishIds).stream()
                .collect(Collectors.toMap(Dish::getId, Dish::getName, (a, b) -> a));
        return new Aggregation(aggMap, dishNames);
    }

    private record Aggregation(Map<String, Agg> map, Map<Long, String> dishNames) {
    }

    /** 来源菜品那行小字，最多三个菜名 */
    private String sourceDescOf(Agg agg, Map<Long, String> dishNames) {
        String s = agg.dishIds.stream()
                .map(id -> dishNames.getOrDefault(id, ""))
                .filter(n -> !n.isEmpty())
                .distinct().limit(3).collect(Collectors.joining("、"));
        return s.isEmpty() ? "点单" : s;
    }

    public static LocalDate weekStartOf(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private List<ShoppingItem> weekRowsOf(Long familyId, LocalDate ws) {
        return shoppingItemMapper.selectList(Wrappers.<ShoppingItem>lambdaQuery()
                .eq(ShoppingItem::getFamilyId, familyId)
                .eq(ShoppingItem::getWeekStart, ws));
    }

    private Map<String, ShoppingItem> toKeyMap(List<ShoppingItem> rows) {
        return rows.stream()
                .collect(Collectors.toMap(i -> i.getIngredientId() + "|" + i.getUnit(), i -> i, (a, b) -> a));
    }

    private Map<Long, Ingredient> loadIngredients(List<ShoppingItem> items) {
        Set<Long> ids = items.stream().map(ShoppingItem::getIngredientId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return ingredientMapper.selectByIds(ids).stream()
                .collect(Collectors.toMap(Ingredient::getId, i -> i, (a, b) -> a));
    }

    private Map<Long, FamilyMember> loadMembers(List<ShoppingItem> items) {
        Set<Long> ids = items.stream().map(ShoppingItem::getCheckedBy)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return memberMapper.selectByIds(ids).stream()
                .collect(Collectors.toMap(FamilyMember::getId, m -> m, (a, b) -> a));
    }

    private ShoppingListVO.Item toItem(ShoppingItem i, Ingredient ing, FamilyMember checker) {
        return new ShoppingListVO.Item(
                i.getId(), i.getIngredientId(),
                ing == null ? "未知食材" : ing.getName(),
                i.getNeedAmount(), i.getUnit(), i.getSourceDesc(),
                i.getCheckStatus(), i.getCheckedBy(),
                checker == null ? null : initialOf(checker.getNickname()),
                i.getCheckedTime(), i.getVersion(), null);
    }

    private String nicknameOf(Long memberId) {
        FamilyMember m = memberMapper.selectById(memberId);
        return m == null || m.getNickname() == null ? "对方" : m.getNickname();
    }

    private String initialOf(String nickname) {
        if (nickname == null || nickname.isBlank()) {
            return "成";
        }
        return nickname.substring(0, 1);
    }

    /** 聚合容器：同一 食材 + 单位 累加用量，并记下来源菜品 */
    private static class Agg {
        private final Long ingredientId;
        private final String unit;
        private BigDecimal amount = BigDecimal.ZERO;
        private final Set<Long> dishIds = new LinkedHashSet<>();

        Agg(Long ingredientId, String unit) {
            this.ingredientId = ingredientId;
            this.unit = unit;
        }

        void add(BigDecimal a, Long dishId) {
            amount = amount.add(a);
            dishIds.add(dishId);
        }
    }
}
