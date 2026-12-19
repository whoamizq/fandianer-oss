package com.fandianer.app.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fandianer.app.dto.OrderCreateDTO;
import com.fandianer.app.dto.RateDTO;
import com.fandianer.app.dto.ReplaceDTO;
import com.fandianer.app.vo.OrderVO;
import com.fandianer.common.context.FamilyContext;
import com.fandianer.common.exception.BizException;
import com.fandianer.common.result.ResultCode;
import com.fandianer.domain.entity.CookSession;
import com.fandianer.domain.entity.Dish;
import com.fandianer.domain.entity.Family;
import com.fandianer.domain.entity.FamilyMember;
import com.fandianer.domain.entity.MealOrder;
import com.fandianer.domain.entity.MealOrderDish;
import com.fandianer.domain.mapper.CookSessionMapper;
import com.fandianer.domain.mapper.DishMapper;
import com.fandianer.domain.mapper.FamilyMapper;
import com.fandianer.domain.mapper.FamilyMemberMapper;
import com.fandianer.domain.mapper.MealOrderDishMapper;
import com.fandianer.domain.mapper.MealOrderMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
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
 * 点单。
 * <p>
 * 三条隐含规则，写在这里免得以后自己踩：
 * 1. 同家庭 + 同日期 + 同餐次只有一行（DB 唯一键顶着），所以撤销后重新点单要「复活」旧行，不能插入。
 * 2. 一餐最多 3 道菜，加菜和随机采纳共用同一条校验。
 * 3. 任何改变「这周吃什么」的写操作，最后都要重建本周采购清单。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    private static final int MAX_DISH_PER_MEAL = 3;

    /** 份数上限：一桌 20 人份，再多就不是家里做饭了 */
    private static final int MAX_SERVINGS = 20;

    /** 单餐花费上限，写错多打一个 0 时兜一下（比如 450 写成 4500） */
    private static final BigDecimal MAX_COST = new BigDecimal("5000");

    private final MealOrderMapper mealOrderMapper;
    private final MealOrderDishMapper mealOrderDishMapper;
    private final DishMapper dishMapper;
    private final CookSessionMapper cookSessionMapper;
    private final FamilyMemberMapper memberMapper;
    private final FamilyMapper familyMapper;
    private final ShoppingService shoppingService;
    private final FamilyContext familyContext;

    /* ------------------------------------------------------------ 查 */

    public List<OrderVO> listByDate(LocalDate date) {
        Long familyId = familyContext.familyId();
        LocalDate d = date == null ? LocalDate.now() : date;
        List<MealOrder> orders = mealOrderMapper.selectList(Wrappers.<MealOrder>lambdaQuery()
                .eq(MealOrder::getFamilyId, familyId)
                .eq(MealOrder::getOrderDate, d)
                .orderByAsc(MealOrder::getMealType));
        return toVOs(orders);
    }

    /** 已接单和制作中保留至下单后第 14 天，待接单和换菜仅回看一天。 */
    public List<OrderVO> pending() {
        Long familyId = familyContext.familyId();
        LocalDate today = LocalDate.now();
        List<MealOrder> orders = mealOrderMapper.selectList(Wrappers.<MealOrder>lambdaQuery()
                .eq(MealOrder::getFamilyId, familyId)
                .and(q -> q.in(MealOrder::getStatus, MealOrder.STATUS_ACCEPTED, MealOrder.STATUS_COOKING)
                        .ge(MealOrder::getOrderDate, today.minusDays(14))
                        .or(b -> b.in(MealOrder::getStatus, MealOrder.STATUS_PENDING, MealOrder.STATUS_PART_REPLACED)
                                .ge(MealOrder::getOrderDate, today.minusDays(1)))));
        orders.sort(Comparator
                // 正在做（2）最前，其次已接单（1）、换过菜（5）、待接单（0）
                .comparingInt((MealOrder o) -> switch (o.getStatus() == null ? -1 : o.getStatus()) {
                    case MealOrder.STATUS_COOKING -> 0;
                    case MealOrder.STATUS_ACCEPTED -> 1;
                    case MealOrder.STATUS_PART_REPLACED -> 2;
                    default -> 3;
                })
                .thenComparing(MealOrder::getOrderDate)
                .thenComparing(o -> o.getMealType() == null ? 0 : o.getMealType())
                .thenComparing(o -> o.getRound() == null ? 1 : o.getRound()));
        return toVOs(orders);
    }

    public OrderVO detail(Long orderId) {
        MealOrder order = require(orderId);
        return toVOs(List.of(order)).get(0);
    }

    /* ------------------------------------------------------------ 写 */

    @Transactional(rollbackFor = Exception.class)
    public Long create(OrderCreateDTO dto) {
        Long familyId = familyContext.familyId();
        Long me = familyContext.memberId();

        LocalDate date = dto.getOrderDate() == null ? LocalDate.now() : dto.getOrderDate();
        // 只能点今天到未来 3 天：往前补单没意义，往后太远清单会乱
        if (date.isBefore(LocalDate.now()) || date.isAfter(LocalDate.now().plusDays(3))) {
            throw new BizException(ResultCode.PARAM_ERROR, "只能点今天到 3 天内的单");
        }
        int mealType = dto.getMealType() == null ? inferMealType(LocalDateTime.now()) : dto.getMealType();
        // 未指定份数时使用家庭默认值
        int servings = resolveServings(dto.getServings(), familyId);

        List<Long> dishIds = normalizeDishIds(dto.getDishIds());
        validateDishes(dishIds, familyId);

        // 同一天同一餐可能已经吃过了（第二顿），按轮次从旧到新取
        List<MealOrder> sameMeal = mealOrderMapper.selectList(Wrappers.<MealOrder>lambdaQuery()
                .eq(MealOrder::getFamilyId, familyId)
                .eq(MealOrder::getOrderDate, date)
                .eq(MealOrder::getMealType, mealType)
                .orderByAsc(MealOrder::getRound));
        MealOrder order = sameMeal.isEmpty() ? null : sameMeal.get(sameMeal.size() - 1);

        if (order == null) {
            order = insertOrder(familyId, me, date, mealType, 1, servings, dto, dishIds);
        } else {
            if (order.getStatus() == MealOrder.STATUS_CANCELLED) {
                // 唯一键挡着不能插新行，复活旧的：清空明细重来
                mealOrderDishMapper.delete(Wrappers.<MealOrderDish>lambdaQuery()
                        .eq(MealOrderDish::getOrderId, order.getId()));
                order.setStatus(MealOrder.STATUS_PENDING);
                order.setOrderBy(me);
                order.setSource(dto.getSource() == null ? 1 : dto.getSource());
                order.setNote(dto.getNote());
                order.setDishCount(dishIds.size());
                order.setServings(servings);
                mealOrderMapper.updateById(order);
                insertDetails(order.getId(), dishIds, 0);
            } else if (order.getStatus() == MealOrder.STATUS_PENDING
                    || order.getStatus() == MealOrder.STATUS_PART_REPLACED) {
                // 还没接单，当加菜处理，超过 3 道直接拒绝
                List<MealOrderDish> current = activeDetails(order.getId());
                int exist = current.size();
                List<Long> toAdd = dishIds.stream()
                        .filter(id -> current.stream().noneMatch(d -> d.getDishId().equals(id)))
                        .toList();
                if (exist + toAdd.size() > MAX_DISH_PER_MEAL) {
                    throw new BizException(ResultCode.PARAM_ERROR,
                            "一餐最多 " + MAX_DISH_PER_MEAL + " 道菜，这餐已经有 " + exist + " 道了");
                }
                if (!toAdd.isEmpty()) {
                    insertDetails(order.getId(), toAdd, exist);
                }
                if (order.getNote() != null || dto.getNote() != null) {
                    order.setNote(dto.getNote() != null ? dto.getNote() : order.getNote());
                }
                order.setDishCount(exist + toAdd.size());
                order.setStatus(MealOrder.STATUS_PENDING);
                // 加菜时顺带改份数是允许的：聚会人数常变，不要逼用户撤了重开
                if (dto.getServings() != null) {
                    order.setServings(servings);
                }
                mealOrderMapper.updateById(order);
            } else if (order.getStatus() == MealOrder.STATUS_DONE) {
                // 吃完了还想再来一顿：不开新页面，直接排下一轮。
                // 老逻辑在这里报「已经接了」，等于晚饭想加个菜只能去改数据库。
                int nextRound = (order.getRound() == null ? 1 : order.getRound()) + 1;
                order = insertOrder(familyId, me, date, mealType, nextRound, servings, dto, dishIds);
            } else {
                throw new BizException(ResultCode.BIZ_ERROR, "这一餐已经接了，要换菜请用「换一道」");
            }
        }

        shoppingService.rebuildWeek(familyId, ShoppingService.weekStartOf(date));
        log.info("点单: orderId={}, date={}, meal={}, dishes={}", order.getId(), date, mealType, dishIds);
        return order.getId();
    }

    /** 给已有订单追加一道菜（随机点菜「就它了」、再加一道都走这里） */
    @Transactional(rollbackFor = Exception.class)
    public Long appendDish(Long orderId, Long dishId, int source) {
        MealOrder order = require(orderId);
        Long familyId = order.getFamilyId();
        validateDishes(List.of(dishId), familyId);

        List<MealOrderDish> current = activeDetails(orderId);
        if (current.stream().anyMatch(d -> d.getDishId().equals(dishId))) {
            throw new BizException(ResultCode.BIZ_ERROR, "这餐已经点了这道菜");
        }
        if (current.size() >= MAX_DISH_PER_MEAL) {
            throw new BizException(ResultCode.BIZ_ERROR, "一餐最多 " + MAX_DISH_PER_MEAL + " 道菜");
        }
        if (order.getStatus() == MealOrder.STATUS_CANCELLED || order.getStatus() == MealOrder.STATUS_DONE) {
            throw new BizException(ResultCode.BIZ_ERROR, "这一餐已经结束了");
        }

        MealOrderDish added = new MealOrderDish();
        added.setOrderId(orderId);
        added.setDishId(dishId);
        added.setSortNo(current.size() + 1);
        added.setIsReplaced(0);
        added.setRating(0);
        mealOrderDishMapper.insert(added);

        boolean alreadyCooking = order.getStatus() == MealOrder.STATUS_ACCEPTED
                || order.getStatus() == MealOrder.STATUS_COOKING;
        if (!alreadyCooking) {
            // 已经在做的时候加菜不用动状态：这顿的时间线已经在跑，新菜跟着一起炒
            order.setStatus(MealOrder.STATUS_PENDING);
            order.setSource(source);
        }
        order.setDishCount(current.size() + 1);
        mealOrderMapper.updateById(order);

        shoppingService.rebuildWeek(familyId, ShoppingService.weekStartOf(order.getOrderDate()));
        return orderId;
    }

    /** 接单：只改状态。计时从进厨房页点「开始做饭」那一刻才起，接单不开表 */
    @Transactional(rollbackFor = Exception.class)
    public void accept(Long orderId) {
        MealOrder order = require(orderId);
        if (order.getStatus() != MealOrder.STATUS_PENDING && order.getStatus() != MealOrder.STATUS_PART_REPLACED) {
            throw new BizException(ResultCode.BIZ_ERROR, "这一餐不需要再接单了");
        }

        List<MealOrderDish> details = activeDetails(orderId);
        if (details.isEmpty()) {
            throw new BizException(ResultCode.BIZ_ERROR, "这一餐没有菜");
        }

        // 换过菜退回的单可能留着上次的「待开始」空壳，接单时清掉，免得带着旧时间进门
        cookSessionMapper.delete(Wrappers.<CookSession>lambdaQuery()
                .eq(CookSession::getOrderId, orderId)
                .eq(CookSession::getStatus, CookSession.ST_WAITING));

        order.setStatus(MealOrder.STATUS_ACCEPTED);
        mealOrderMapper.updateById(order);
        log.info("接单: orderId={}, 菜数={}", orderId, details.size());
    }

    @Transactional(rollbackFor = Exception.class)
    public void cancel(Long orderId) {
        MealOrder order = require(orderId);
        if (order.getStatus() == MealOrder.STATUS_DONE || order.getStatus() == MealOrder.STATUS_CANCELLED) {
            throw new BizException(ResultCode.BIZ_ERROR, "这一餐已经结束了");
        }
        // 已经开火就不能撤了，不然耗时数据会对不上
        boolean started = cookSessionMapper.selectCount(Wrappers.<CookSession>lambdaQuery()
                .eq(CookSession::getOrderId, orderId)
                .gt(CookSession::getStatus, CookSession.ST_WAITING)) > 0;
        if (started) {
            throw new BizException(ResultCode.BIZ_ERROR, "已经开火了，撤销不了");
        }

        // 只删还没开始的会话，有开始过的一个都不许删
        cookSessionMapper.delete(Wrappers.<CookSession>lambdaQuery()
                .eq(CookSession::getOrderId, orderId)
                .eq(CookSession::getStatus, CookSession.ST_WAITING));

        order.setStatus(MealOrder.STATUS_CANCELLED);
        mealOrderMapper.updateById(order);

        shoppingService.rebuildWeek(order.getFamilyId(), ShoppingService.weekStartOf(order.getOrderDate()));
    }

    /** 换一道：原明细留痕，插一条新的，订单退回待接单状态 */
    @Transactional(rollbackFor = Exception.class)
    public void replace(ReplaceDTO dto) {
        MealOrderDish old = mealOrderDishMapper.selectById(dto.getOrderDishId());
        if (old == null) {
            throw new BizException(ResultCode.NOT_FOUND, "这道菜不在单里");
        }
        MealOrder order = require(old.getOrderId());
        validateDishes(List.of(dto.getNewDishId()), order.getFamilyId());

        if (activeDetails(order.getId()).stream().anyMatch(d -> d.getDishId().equals(dto.getNewDishId()))) {
            throw new BizException(ResultCode.BIZ_ERROR, "这餐已经有这道菜了");
        }

        CookSession session = cookSessionMapper.selectOne(Wrappers.<CookSession>lambdaQuery()
                .eq(CookSession::getOrderId, order.getId()).last("LIMIT 1"));
        if (session != null && session.getStatus() > CookSession.ST_WAITING) {
            throw new BizException(ResultCode.BIZ_ERROR, "这一顿已经开始做了，换不了");
        }

        old.setIsReplaced(1);
        mealOrderDishMapper.updateById(old);

        MealOrderDish fresh = new MealOrderDish();
        fresh.setOrderId(order.getId());
        fresh.setDishId(dto.getNewDishId());
        fresh.setSortNo(old.getSortNo());
        fresh.setIsReplaced(0);
        fresh.setRating(0);
        mealOrderDishMapper.insert(fresh);

        // 退回待接单：换菜这件事得让点单的人看到
        order.setStatus(MealOrder.STATUS_PENDING);
        order.setDishCount(activeDetails(order.getId()).size());
        mealOrderMapper.updateById(order);

        shoppingService.rebuildWeek(order.getFamilyId(), ShoppingService.weekStartOf(order.getOrderDate()));
    }

    public void rate(RateDTO dto) {
        MealOrderDish detail = mealOrderDishMapper.selectById(dto.getOrderDishId());
        if (detail == null) {
            throw new BizException(ResultCode.NOT_FOUND, "没有这道菜");
        }
        MealOrder order = require(detail.getOrderId());
        if (order.getStatus() != MealOrder.STATUS_DONE && order.getStatus() != MealOrder.STATUS_COOKING) {
            throw new BizException(ResultCode.BIZ_ERROR, "做完才能评分");
        }
        detail.setRating(dto.getRating());
        detail.setRatingNote(dto.getNote());
        mealOrderDishMapper.updateById(detail);
    }

    /* ------------------------------------------------------------ 内部 */

    /**
     * 改这一单的份数。聚会人数常变，买菜前改一下就行，不用撤单重开。
     * 已经做完或撤销的单不给改，不然历史采购量对不上。
     */
    @Transactional(rollbackFor = Exception.class)
    public void changeServings(Long orderId, Integer servings) {
        MealOrder order = require(orderId);
        if (order.getStatus() == MealOrder.STATUS_DONE || order.getStatus() == MealOrder.STATUS_CANCELLED) {
            throw new BizException(ResultCode.BIZ_ERROR, "这一餐已经结束了，份数改不了");
        }
        order.setServings(resolveServings(servings, order.getFamilyId()));
        mealOrderMapper.updateById(order);
        shoppingService.rebuildWeek(order.getFamilyId(), ShoppingService.weekStartOf(order.getOrderDate()));
        log.info("改份数: orderId={}, servings={}", orderId, order.getServings());
    }

    /** 传了就校验范围，没传回落到家庭默认份数 */
    private int resolveServings(Integer input, Long familyId) {
        if (input != null) {
            if (input < 1 || input > MAX_SERVINGS) {
                throw new BizException(ResultCode.PARAM_ERROR, "份数要在 1 到 " + MAX_SERVINGS + " 之间");
            }
            return input;
        }
        return familyDefaultServings(familyId);
    }

    /**
     * 记这一餐花了多少钱。打卡那一步顺手填，传 0 或空等于「没记」，不算错误。
     * 不做逐项记账：超市里输入十几项单价，最后一定没人用。
     */
    @Transactional(rollbackFor = Exception.class)
    public void setCost(Long orderId, BigDecimal amount) {
        MealOrder order = require(orderId);
        if (order.getStatus() == MealOrder.STATUS_CANCELLED) {
            throw new BizException(ResultCode.BIZ_ERROR, "这一餐已经撤了，记不了账");
        }
        BigDecimal cost = amount == null ? BigDecimal.ZERO : amount.setScale(2, RoundingMode.HALF_UP);
        if (cost.signum() < 0) {
            throw new BizException(ResultCode.PARAM_ERROR, "金额不能是负数");
        }
        if (cost.compareTo(MAX_COST) > 0) {
            throw new BizException(ResultCode.PARAM_ERROR, "一顿饭超过 " + MAX_COST + " 元，是不是多打了个 0？");
        }
        order.setCostAmount(cost);
        mealOrderMapper.updateById(order);
        log.info("记花费: orderId={}, cost={}", orderId, cost);
    }

    /** 家庭默认份数，缺省值为 2 */
    private int familyDefaultServings(Long familyId) {
        Family family = familyId == null ? null : familyMapper.selectById(familyId);
        return family == null || family.getDefaultServings() == null
                ? 2 : Math.max(1, family.getDefaultServings());
    }

    private MealOrder require(Long orderId) {
        MealOrder order = mealOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BizException(ResultCode.NOT_FOUND, "这一单不见了");
        }
        if (!familyContext.familyId().equals(order.getFamilyId())) {
            throw new BizException(ResultCode.FORBIDDEN, "这不是你家的单");
        }
        return order;
    }

    private List<MealOrderDish> activeDetails(Long orderId) {
        return mealOrderDishMapper.selectList(Wrappers.<MealOrderDish>lambdaQuery()
                .eq(MealOrderDish::getOrderId, orderId)
                .eq(MealOrderDish::getIsReplaced, 0)
                .orderByAsc(MealOrderDish::getSortNo));
    }

    private List<Long> normalizeDishIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            throw new BizException(ResultCode.PARAM_ERROR, "至少点一道菜");
        }
        List<Long> distinct = new ArrayList<>(new LinkedHashSet<>(ids.stream()
                .filter(Objects::nonNull).toList()));
        if (distinct.isEmpty()) {
            throw new BizException(ResultCode.PARAM_ERROR, "至少点一道菜");
        }
        if (distinct.size() > MAX_DISH_PER_MEAL) {
            throw new BizException(ResultCode.PARAM_ERROR, "一餐最多 " + MAX_DISH_PER_MEAL + " 道菜");
        }
        return distinct;
    }

    private void validateDishes(List<Long> dishIds, Long familyId) {
        List<Dish> dishes = dishMapper.selectByIds(dishIds);
        Map<Long, Dish> map = dishes.stream().collect(Collectors.toMap(Dish::getId, d -> d, (a, b) -> a));
        for (Long id : dishIds) {
            Dish d = map.get(id);
            if (d == null) {
                throw new BizException(ResultCode.NOT_FOUND, "菜谱里没有 id=" + id + " 这道菜");
            }
            boolean visible = FamilyContext.TEMPLATE_FAMILY_ID == d.getFamilyId().longValue()
                    || familyId.equals(d.getFamilyId());
            if (!visible) {
                throw new BizException(ResultCode.FORBIDDEN, "「" + d.getName() + "」不是你家菜谱里的");
            }
            if (d.getStatus() == null || d.getStatus() != 1) {
                throw new BizException(ResultCode.BIZ_ERROR, "「" + d.getName() + "」已暂停推荐或归档");
            }
        }
    }

    /** 新建一单。round=1 是第一次，2 是吃完又想再来一顿 */
    private MealOrder insertOrder(Long familyId, Long me, LocalDate date, int mealType, int round,
                                  int servings, OrderCreateDTO dto, List<Long> dishIds) {
        MealOrder order = new MealOrder();
        order.setFamilyId(familyId);
        order.setOrderDate(date);
        order.setMealType(mealType);
        order.setRound(round);
        order.setOrderBy(me);
        order.setSource(dto.getSource() == null ? 1 : dto.getSource());
        order.setNote(dto.getNote());
        order.setStatus(MealOrder.STATUS_PENDING);
        order.setDishCount(dishIds.size());
        order.setServings(servings);
        mealOrderMapper.insert(order);
        insertDetails(order.getId(), dishIds, 0);
        return order;
    }

    private void insertDetails(Long orderId, List<Long> dishIds, int startSort) {
        int sort = startSort;
        for (Long dishId : dishIds) {
            MealOrderDish d = new MealOrderDish();
            d.setOrderId(orderId);
            d.setDishId(dishId);
            d.setSortNo(++sort);
            d.setIsReplaced(0);
            d.setRating(0);
            mealOrderDishMapper.insert(d);
        }
    }

    private List<OrderVO> toVOs(List<MealOrder> orders) {
        if (orders.isEmpty()) {
            return List.of();
        }
        List<Long> orderIds = orders.stream().map(MealOrder::getId).toList();
        List<Map<String, Object>> rows = mealOrderDishMapper.selectDetailByOrderIds(orderIds);
        // 计时是顿级的，一单一条会话；这里先按订单取好，明细行上的 sessionId 只是展示用
        Map<Long, CookSession> sessionByOrder = cookSessionMapper.selectList(
                        Wrappers.<CookSession>lambdaQuery().in(CookSession::getOrderId, orderIds))
                .stream()
                .collect(Collectors.toMap(CookSession::getOrderId, s -> s, (a, b) -> a));

        Map<Long, List<OrderVO.Dish>> grouped = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            Long orderId = toLong(row.get("orderId"));
            grouped.computeIfAbsent(orderId, k -> new ArrayList<>()).add(new OrderVO.Dish(
                    toLong(row.get("orderDishId")),
                    toLong(row.get("dishId")),
                    toStr(row.get("dishName")),
                    toStr(row.get("coverUrl")),
                    toInt(row.get("lunchScore")),
                    toInt(row.get("spicyLevel")),
                    toInt(row.get("estimateMinutes")),
                    toInt(row.get("isReplaced")),
                    toInt(row.get("rating")),
                    toStr(row.get("ratingNote")),
                    toLong(row.get("sessionId")),
                    toInt(row.get("sessionStatus")),
                    toDateTime(row.get("doneTime"))
            ));
        }

        Set<Long> memberIds = orders.stream().map(MealOrder::getOrderBy)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, FamilyMember> members = memberIds.isEmpty() ? Map.of()
                : memberMapper.selectByIds(memberIds).stream()
                .collect(Collectors.toMap(FamilyMember::getId, m -> m, (a, b) -> a));

        // 老数据 servings 为空，读的时候兜底成家庭默认份数
        int familyServings = familyDefaultServings(orders.get(0).getFamilyId());

        return orders.stream().map(o -> {
            List<OrderVO.Dish> all = grouped.getOrDefault(o.getId(), List.of());
            List<OrderVO.Dish> active = all.stream()
                    .filter(d -> d.isReplaced() == null || d.isReplaced() == 0).toList();
            int estimate = active.stream().mapToInt(d -> d.estimateMinutes() == null ? 0 : d.estimateMinutes()).sum();
            CookSession sess = sessionByOrder.get(o.getId());
            int actual = sess == null || sess.getTotalSeconds() == null ? 0 : sess.getTotalSeconds();
            FamilyMember by = o.getOrderBy() == null ? null : members.get(o.getOrderBy());
            return new OrderVO(
                    o.getId(), o.getOrderDate(), o.getMealType(), mealTypeText(o.getMealType()),
                    o.getRound() == null ? 1 : o.getRound(),
                    o.getServings() == null || o.getServings() < 1 ? familyServings : o.getServings(),
                    o.getCostAmount() == null ? BigDecimal.ZERO : o.getCostAmount(),
                    o.getStatus(), statusText(o.getStatus()), o.getSource(), o.getNote(),
                    active.size(), o.getOrderBy(), by == null ? null : by.getNickname(),
                    estimate, actual, o.getCreateTime(), active);
        }).toList();
    }

    public static String mealTypeText(Integer mealType) {
        if (mealType == null) {
            return "";
        }
        return switch (mealType) {
            case 1 -> "午餐";
            case 2 -> "晚餐";
            case 3 -> "早餐";
            case 4 -> "夜宵";
            default -> "";
        };
    }

    public static String statusText(Integer status) {
        if (status == null) {
            return "";
        }
        return switch (status) {
            case MealOrder.STATUS_PENDING -> "待接单";
            case MealOrder.STATUS_ACCEPTED -> "已接单";
            case MealOrder.STATUS_COOKING -> "制作中";
            case MealOrder.STATUS_DONE -> "已完成";
            case MealOrder.STATUS_CANCELLED -> "已取消";
            case MealOrder.STATUS_PART_REPLACED -> "部分换菜";
            default -> "";
        };
    }

    /** 按服务器时间推断餐次。用户在界面上仍然可以手动改。 */
    public static int inferMealType(LocalDateTime now) {
        int hour = now.getHour();
        if (hour >= 5 && hour < 10) {
            return 3;
        }
        if (hour >= 10 && hour < 15) {
            return 1;
        }
        if (hour >= 15 && hour < 21) {
            return 2;
        }
        return 4;
    }

    private Long toLong(Object v) {
        return v instanceof Number n ? n.longValue() : null;
    }

    private Integer toInt(Object v) {
        return v instanceof Number n ? n.intValue() : null;
    }

    private String toStr(Object v) {
        return v == null ? null : String.valueOf(v);
    }

    /**
     * MySQL 的 datetime 经过 MyBatis 出来可能是 LocalDateTime，也可能被当成 Timestamp/String。
     * 统一转换为 LocalDateTime。
     */
    private LocalDateTime toDateTime(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof LocalDateTime t) {
            return t;
        }
        if (v instanceof java.sql.Timestamp ts) {
            return ts.toLocalDateTime();
        }
        String str = String.valueOf(v).trim();
        if (str.isEmpty()) {
            return null;
        }
        try {
            return LocalDateTime.parse(str.replace(' ', 'T'));
        } catch (RuntimeException e) {
            return null;
        }
    }
}
