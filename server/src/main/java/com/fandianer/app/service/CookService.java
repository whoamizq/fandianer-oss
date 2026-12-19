package com.fandianer.app.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fandianer.app.dto.CookManualDTO;
import com.fandianer.app.vo.CookCandidateVO;
import com.fandianer.app.vo.CookSessionVO;
import com.fandianer.common.context.FamilyContext;
import com.fandianer.common.exception.BizException;
import com.fandianer.common.result.ResultCode;
import com.fandianer.domain.entity.CookSession;
import com.fandianer.domain.entity.CookStage;
import com.fandianer.domain.entity.Dish;
import com.fandianer.domain.entity.MealOrder;
import com.fandianer.domain.entity.MealOrderDish;
import com.fandianer.domain.mapper.CookSessionMapper;
import com.fandianer.domain.mapper.CookStageMapper;
import com.fandianer.domain.mapper.DishMapper;
import com.fandianer.domain.mapper.MealOrderDishMapper;
import com.fandianer.domain.mapper.MealOrderMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 每笔订单使用一条计时会话，菜品完成时间仅用于展示进度。
 * 服务端计算有效秒数，客户端在两次同步之间插值显示。
 * Redis 暂停标记区分自动和手动暂停，恢复或结束时结算暂停时长。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CookService {

    private static final String PAUSE_KEY_PREFIX = "cook:pause:";
    private static final Duration PAUSE_TTL = Duration.ofHours(12);

    /** 超过这个小时数还没结束，判定为忘记录 */
    public static final int TIMEOUT_HOURS = 3;

    private final CookSessionMapper sessionMapper;
    private final CookStageMapper stageMapper;
    private final MealOrderMapper orderMapper;
    private final MealOrderDishMapper orderDishMapper;
    private final DishMapper dishMapper;
    private final DailySummaryService dailySummaryService;
    private final StringRedisTemplate redis;
    private final FamilyContext familyContext;

    /* ------------------------------------------------------------ 查 */

    /**
     * 补录候选：最近 days 天里还没记完成的那几顿。
     * <p>
     * 三种情况会出现：点了开始忘了点结束（会话还开着）、根本没点开始、
     * 昨天做的今天才想起来。已完成 / 已中止的不再给，免得重复记一遍把均值搅乱。
     */
    public List<CookCandidateVO> manualCandidates(int days) {
        Long familyId = familyContext.familyId();
        int span = Math.min(Math.max(days, 1), 30);
        LocalDate from = LocalDate.now().minusDays(span - 1L);
        List<MealOrder> orders = orderMapper.selectList(Wrappers.<MealOrder>lambdaQuery()
                .eq(MealOrder::getFamilyId, familyId)
                .ge(MealOrder::getOrderDate, from)
                .ne(MealOrder::getStatus, MealOrder.STATUS_CANCELLED)
                .orderByDesc(MealOrder::getOrderDate)
                .orderByDesc(MealOrder::getId));
        if (orders.isEmpty()) {
            return List.of();
        }
        List<Long> orderIds = orders.stream().map(MealOrder::getId).toList();
        Map<Long, List<MealOrderDish>> dishesByOrder = activeDishesByOrder(orderIds);
        Map<Long, CookSession> sessionByOrder = sessionsByOrder(orderIds);
        Map<Long, Dish> dishMap = dishMapOf(dishesByOrder.values().stream()
                .flatMap(List::stream).toList());

        List<CookCandidateVO> result = new ArrayList<>();
        for (MealOrder o : orders) {
            CookSession s = sessionByOrder.get(o.getId());
            if (s != null && (s.getStatus() == CookSession.ST_DONE || s.getStatus() == CookSession.ST_ABORTED)) {
                continue;
            }
            List<MealOrderDish> dishes = dishesByOrder.getOrDefault(o.getId(), List.of());
            if (dishes.isEmpty()) {
                continue;
            }
            result.add(new CookCandidateVO(
                    o.getId(), titleOf(dishes, dishMap), dishes.size(),
                    o.getOrderDate(), o.getMealType(), mealText(o.getMealType()), o.getRound(),
                    o.getServings(), o.getStatus(), orderText(o.getStatus()),
                    s == null ? null : s.getId(),
                    s == null ? null : s.getStatus(),
                    s == null ? null : s.getStartTime()));
        }
        return result;
    }

    /**
     * 补录落在哪天：当天的单就按现在，往前翻的按那天的饭点。
     * 否则「补昨天的晚饭」会掉进今天的记录里，日历上今天就凭空多一次打卡。
     */
    private LocalDateTime anchorEnd(MealOrder order) {
        LocalDate orderDate = order.getOrderDate();
        if (orderDate == null || orderDate.equals(LocalDate.now())) {
            return LocalDateTime.now();
        }
        int hour = switch (order.getMealType() == null ? 2 : order.getMealType()) {
            case 3 -> 8;
            case 1 -> 12;
            case 4 -> 22;
            default -> 19;
        };
        return orderDate.atTime(hour, 30);
    }

    static String mealText(Integer mealType) {
        return switch (mealType == null ? 0 : mealType) {
            case 1 -> "午餐";
            case 2 -> "晚餐";
            case 3 -> "早餐";
            case 4 -> "夜宵";
            default -> "这一顿";
        };
    }

    static String orderText(Integer status) {
        return switch (status == null ? -1 : status) {
            case MealOrder.STATUS_PENDING -> "还没接单";
            case MealOrder.STATUS_ACCEPTED -> "接了还没开始";
            case MealOrder.STATUS_COOKING -> "正在做";
            case MealOrder.STATUS_DONE -> "已完成";
            case MealOrder.STATUS_PART_REPLACED -> "换过菜";
            default -> "";
        };
    }

    /** 做饭页入口：与首页已接单、制作中的日期范围保持一致 */
    public List<CookSessionVO> todo() {
        Long familyId = familyContext.familyId();
        List<MealOrder> orders = orderMapper.selectList(Wrappers.<MealOrder>lambdaQuery()
                .eq(MealOrder::getFamilyId, familyId)
                .in(MealOrder::getStatus, MealOrder.STATUS_ACCEPTED, MealOrder.STATUS_COOKING)
                .ge(MealOrder::getOrderDate, LocalDate.now().minusDays(14))
                .orderByAsc(MealOrder::getOrderDate)
                .orderByAsc(MealOrder::getMealType)
                .orderByAsc(MealOrder::getRound));
        return buildVOs(orders);
    }

    public CookSessionVO detail(Long sessionId) {
        CookSession s = require(sessionId);
        return buildVOs(List.of(requireOrder(s.getOrderId()))).get(0);
    }

    /** 厨房页按订单进：还没开始的话会话是 null，这里返回一个「待开始」的壳 */
    public CookSessionVO detailByOrder(Long orderId) {
        MealOrder order = requireOrder(orderId);
        List<CookSessionVO> list = buildVOs(List.of(order));
        if (list.isEmpty()) {
            throw new BizException(ResultCode.NOT_FOUND, "这一餐不见了");
        }
        return list.get(0);
    }

    /* ------------------------------------------------------------ 状态流转 */

    /**
     * 开始做饭。整个计时从这里起，接单本身不开表。
     * 幂等：重复点不会把计时清零。
     */
    @Transactional(rollbackFor = Exception.class)
    public CookSessionVO start(Long orderId) {
        if (orderId == null) {
            throw new BizException(ResultCode.PARAM_ERROR, "缺订单 id");
        }
        MealOrder order = requireOrder(orderId);
        if (order.getStatus() == MealOrder.STATUS_PENDING || order.getStatus() == MealOrder.STATUS_PART_REPLACED) {
            throw new BizException(ResultCode.BIZ_ERROR, "还没接单");
        }
        if (order.getStatus() == MealOrder.STATUS_CANCELLED) {
            throw new BizException(ResultCode.BIZ_ERROR, "这一餐已经撤了");
        }
        if (order.getStatus() == MealOrder.STATUS_DONE) {
            throw new BizException(ResultCode.BIZ_ERROR, "这一餐已经做完了");
        }

        CookSession s = findByOrder(orderId);
        if (s == null) {
            s = new CookSession();
            s.setFamilyId(order.getFamilyId());
            s.setOrderId(order.getId());
            s.setStatus(CookSession.ST_WAITING);
            s.setTotalSeconds(0);
            s.setPauseSeconds(0);
            s.setIsAbnormal(0);
            s.setIsManual(0);
            s.setCreateBy(familyContext.memberId());
            sessionMapper.insert(s);
        }
        if (s.getStatus() != CookSession.ST_WAITING) {
            // 已经开始了，直接返回当前状态，不重置 start_time
            return detailByOrder(orderId);
        }

        LocalDateTime now = LocalDateTime.now();
        s.setStartTime(now);
        s.setStatus(CookSession.ST_PREP);
        sessionMapper.updateById(s);
        openStage(s.getId(), CookStage.TYPE_PREP, now);

        if (order.getStatus() == MealOrder.STATUS_ACCEPTED) {
            order.setStatus(MealOrder.STATUS_COOKING);
            orderMapper.updateById(order);
        }
        log.info("开始做饭: orderId={}, sessionId={}", orderId, s.getId());
        return detailByOrder(orderId);
    }

    /**
     * 切阶段。只能往后：1 备菜 → 2 烹饪 → 3 收尾 → 4 完成。
     */
    @Transactional(rollbackFor = Exception.class)
    public CookSessionVO stage(Long sessionId, int stageType) {
        CookSession s = require(sessionId);
        if (stageType < CookStage.TYPE_PREP || stageType > CookSession.ST_DONE) {
            throw new BizException(ResultCode.PARAM_ERROR, "阶段值不对");
        }
        if (s.getStatus() == CookSession.ST_DONE || s.getStatus() == CookSession.ST_ABORTED) {
            throw new BizException(ResultCode.BIZ_ERROR, "这一顿已经结束了");
        }
        if (s.getStatus() == CookSession.ST_WAITING) {
            throw new BizException(ResultCode.BIZ_ERROR, "先点开始做饭");
        }
        if (stageType <= s.getStatus()) {
            throw new BizException(ResultCode.BIZ_ERROR, "只能往后切阶段");
        }
        if (stageType == CookSession.ST_DONE) {
            return finish(sessionId);
        }

        settlePause(s);
        closeOpenStage(s.getId());
        LocalDateTime now = LocalDateTime.now();
        s.setStatus(stageType);
        sessionMapper.updateById(s);
        openStage(s.getId(), stageType, now);
        return detailByOrder(s.getOrderId());
    }

    /** 暂停：只往 Redis 写一个时间点，不碰数据库 */
    public CookSessionVO pause(Long sessionId) {
        return pause(sessionId, false);
    }

    /**
     * @param auto true 表示离开厨房页时自动暂停，恢复时保留手动暂停状态。
     */
    public CookSessionVO pause(Long sessionId, boolean auto) {
        CookSession s = require(sessionId);
        if (s.getStatus() == CookSession.ST_WAITING || s.getStatus() == CookSession.ST_DONE
                || s.getStatus() == CookSession.ST_ABORTED) {
            throw new BizException(ResultCode.BIZ_ERROR, "现在没有在计时");
        }
        redis.opsForValue().setIfAbsent(pauseKey(sessionId),
                System.currentTimeMillis() + (auto ? "|auto" : "|manual"), PAUSE_TTL);
        return detailByOrder(s.getOrderId());
    }

    @Transactional(rollbackFor = Exception.class)
    public CookSessionVO resume(Long sessionId) {
        CookSession s = require(sessionId);
        settlePause(s);
        return detailByOrder(s.getOrderId());
    }

    /**
     * 完成。这是唯一「落章」的地方：算总时长、给这一顿的菜记次数、刷日聚合、同步订单状态。
     */
    @Transactional(rollbackFor = Exception.class)
    public CookSessionVO finish(Long sessionId) {
        CookSession s = require(sessionId);
        if (s.getStatus() == CookSession.ST_DONE || s.getStatus() == CookSession.ST_ABORTED) {
            return detailByOrder(s.getOrderId());
        }
        if (s.getStatus() == CookSession.ST_WAITING) {
            throw new BizException(ResultCode.BIZ_ERROR, "还没开始");
        }

        settlePause(s);
        closeOpenStage(s.getId());

        LocalDateTime end = LocalDateTime.now();
        int total = (int) Math.max(0,
                Duration.between(s.getStartTime(), end).getSeconds() - nz(s.getPauseSeconds()));

        s.setEndTime(end);
        s.setStatus(CookSession.ST_DONE);
        s.setTotalSeconds(total);
        sessionMapper.updateById(s);
        redis.delete(pauseKey(sessionId));

        bumpDishCookCount(s);
        dailySummaryService.recalcDay(s.getFamilyId(), s.getStartTime().toLocalDate());
        syncOrderStatus(s.getOrderId());

        log.info("做完: orderId={}, sessionId={}, 总耗时={}s", s.getOrderId(), s.getId(), total);
        return detailByOrder(s.getOrderId());
    }

    /** 手动中止（做糊了、不做了） */
    @Transactional(rollbackFor = Exception.class)
    public CookSessionVO abort(Long sessionId) {
        CookSession s = require(sessionId);
        if (s.getStatus() == CookSession.ST_DONE || s.getStatus() == CookSession.ST_ABORTED) {
            return detailByOrder(s.getOrderId());
        }
        settlePause(s);
        closeOpenStage(s.getId());

        LocalDateTime end = LocalDateTime.now();
        int total = s.getStartTime() == null ? 0 : (int) Math.max(0,
                Duration.between(s.getStartTime(), end).getSeconds() - nz(s.getPauseSeconds()));
        s.setEndTime(end);
        s.setStatus(CookSession.ST_ABORTED);
        s.setIsAbnormal(1);
        s.setTotalSeconds(total);
        sessionMapper.updateById(s);
        redis.delete(pauseKey(sessionId));

        syncOrderStatus(s.getOrderId());
        return detailByOrder(s.getOrderId());
    }

    /**
     * 勾一道菜「好了」。纯进度标记，谁先炒出来点谁，不影响计时也不影响完成判定。
     */
    @Transactional(rollbackFor = Exception.class)
    public CookSessionVO dishDone(Long orderId, Long orderDishId, boolean done) {
        MealOrder order = requireOrder(orderId);
        MealOrderDish detail = orderDishId == null ? null : orderDishMapper.selectById(orderDishId);
        if (detail == null || !Objects.equals(detail.getOrderId(), orderId)) {
            throw new BizException(ResultCode.NOT_FOUND, "这道菜不在这一顿里");
        }
        if (order.getStatus() != MealOrder.STATUS_COOKING || nz(detail.getIsReplaced()) != 0) {
            throw new BizException(ResultCode.BIZ_ERROR, "仅可标记制作中的有效菜品");
        }
        // 显式 SET，撤销勾选时也需要将 NULL 写入数据库。
        orderDishMapper.update(null, Wrappers.<MealOrderDish>lambdaUpdate()
                .eq(MealOrderDish::getId, orderDishId)
                .eq(MealOrderDish::getOrderId, orderId)
                .eq(MealOrderDish::getIsReplaced, 0)
                .set(MealOrderDish::getDoneTime, done ? LocalDateTime.now() : null));
        return detailByOrder(order.getId());
    }

    /**
     * 手动补录一整顿。「我忘了点结束」的唯一出口。
     * 只填总时长，阶段按 30% / 50% / 20% 估，标记 is_manual，不进菜品次数。
     */
    @Transactional(rollbackFor = Exception.class)
    public CookSessionVO manual(CookManualDTO dto) {
        MealOrder order = requireOrder(dto.getOrderId());

        CookSession s = findByOrder(order.getId());
        if (s != null && (s.getStatus() == CookSession.ST_DONE || s.getStatus() == CookSession.ST_ABORTED)) {
            throw new BizException(ResultCode.BIZ_ERROR, "这一顿已经有记录了");
        }
        if (s == null) {
            s = new CookSession();
            s.setFamilyId(order.getFamilyId());
            s.setOrderId(order.getId());
            s.setPauseSeconds(0);
            s.setIsAbnormal(0);
            s.setCreateBy(familyContext.memberId());
        }

        LocalDateTime end = anchorEnd(order);
        LocalDateTime start = end.minusSeconds(dto.getTotalSeconds());
        s.setStartTime(start);
        s.setEndTime(end);
        s.setTotalSeconds(dto.getTotalSeconds());
        s.setStatus(CookSession.ST_DONE);
        s.setIsManual(1);
        s.setPauseSeconds(0);
        sessionMapper.insertOrUpdate(s);
        redis.delete(pauseKey(s.getId()));

        // 清掉可能残留的开放阶段，按比例重写三条
        stageMapper.delete(Wrappers.<CookStage>lambdaQuery().eq(CookStage::getSessionId, s.getId()));
        int prep = (int) Math.round(dto.getTotalSeconds() * 0.3);
        int cook = (int) Math.round(dto.getTotalSeconds() * 0.5);
        int rest = dto.getTotalSeconds() - prep - cook;
        insertClosedStage(s.getId(), CookStage.TYPE_PREP, start, prep);
        insertClosedStage(s.getId(), CookStage.TYPE_COOK, start.plusSeconds(prep), cook);
        insertClosedStage(s.getId(), CookStage.TYPE_FINISH, start.plusSeconds(prep + cook), rest);

        dailySummaryService.recalcDay(s.getFamilyId(), start.toLocalDate());
        syncOrderStatus(s.getOrderId());
        return detailByOrder(order.getId());
    }

    /**
     * 定时任务兜底：超过 3 小时没结束的，自动按异常结束。
     * 不结掉的话，记录里会躺一个 3000 分钟的会话，所有均值全毁。
     */
    @Transactional(rollbackFor = Exception.class)
    public int sweepTimeout() {
        LocalDateTime deadline = LocalDateTime.now().minusHours(TIMEOUT_HOURS);
        List<CookSession> timedOut = sessionMapper.selectTimedOut(deadline);
        for (CookSession s : timedOut) {
            settlePause(s);
            closeOpenStage(s.getId());
            LocalDateTime end = LocalDateTime.now();
            s.setEndTime(end);
            s.setStatus(CookSession.ST_ABORTED);
            s.setIsAbnormal(1);
            s.setTotalSeconds((int) Math.max(0,
                    Duration.between(s.getStartTime(), end).getSeconds() - nz(s.getPauseSeconds())));
            sessionMapper.updateById(s);
            redis.delete(pauseKey(s.getId()));
            syncOrderStatus(s.getOrderId());
            log.warn("超时自动结束: sessionId={}, orderId={}, 开始于 {}",
                    s.getId(), s.getOrderId(), s.getStartTime());
        }
        return timedOut.size();
    }

    /* ------------------------------------------------------------ 内部 */

    private CookSession findByOrder(Long orderId) {
        if (orderId == null) {
            return null;
        }
        return sessionMapper.selectOne(Wrappers.<CookSession>lambdaQuery()
                .eq(CookSession::getOrderId, orderId).last("LIMIT 1"));
    }

    private Map<Long, CookSession> sessionsByOrder(List<Long> orderIds) {
        if (orderIds.isEmpty()) {
            return Map.of();
        }
        return sessionMapper.selectList(Wrappers.<CookSession>lambdaQuery()
                        .in(CookSession::getOrderId, orderIds))
                .stream()
                .collect(Collectors.toMap(CookSession::getOrderId, s -> s, (a, b) -> a));
    }

    private Map<Long, List<MealOrderDish>> activeDishesByOrder(List<Long> orderIds) {
        if (orderIds.isEmpty()) {
            return Map.of();
        }
        return orderDishMapper.selectList(Wrappers.<MealOrderDish>lambdaQuery()
                        .in(MealOrderDish::getOrderId, orderIds)
                        .eq(MealOrderDish::getIsReplaced, 0)
                        .orderByAsc(MealOrderDish::getSortNo)
                        .orderByAsc(MealOrderDish::getId))
                .stream()
                .collect(Collectors.groupingBy(MealOrderDish::getOrderId,
                        LinkedHashMap::new, Collectors.toList()));
    }

    private Map<Long, Dish> dishMapOf(List<MealOrderDish> dishes) {
        Set<Long> ids = dishes.stream().map(MealOrderDish::getDishId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return dishMapper.selectByIds(ids).stream()
                .collect(Collectors.toMap(Dish::getId, d -> d, (a, b) -> a));
    }

    /** 「番茄炒蛋」/「番茄炒蛋 等 3 道」 */
    static String titleOf(List<MealOrderDish> dishes, Map<Long, Dish> dishMap) {
        if (dishes.isEmpty()) {
            return "这一顿";
        }
        Dish first = dishMap.get(dishes.get(0).getDishId());
        String name = first == null ? "这道菜" : first.getName();
        return dishes.size() > 1 ? name + " 等 " + dishes.size() + " 道" : name;
    }

    private CookSession require(Long sessionId) {
        CookSession s = sessionId == null ? null : sessionMapper.selectById(sessionId);
        if (s == null) {
            throw new BizException(ResultCode.NOT_FOUND, "没有这次做饭记录");
        }
        if (!familyContext.familyId().equals(s.getFamilyId())) {
            throw new BizException(ResultCode.FORBIDDEN, "这不是你家的记录");
        }
        return s;
    }

    private MealOrder requireOrder(Long orderId) {
        MealOrder order = orderId == null ? null : orderMapper.selectById(orderId);
        if (order == null) {
            throw new BizException(ResultCode.NOT_FOUND, "这一单不见了");
        }
        if (!familyContext.familyId().equals(order.getFamilyId())) {
            throw new BizException(ResultCode.FORBIDDEN, "这不是你家的单");
        }
        return order;
    }

    private void openStage(Long sessionId, int type, LocalDateTime start) {
        CookStage stage = new CookStage();
        stage.setSessionId(sessionId);
        stage.setStageType(type);
        stage.setStartTime(start);
        stage.setDurationSeconds(0);
        stage.setPauseSeconds(0);
        stageMapper.insert(stage);
    }

    private void insertClosedStage(Long sessionId, int type, LocalDateTime start, int seconds) {
        CookStage stage = new CookStage();
        stage.setSessionId(sessionId);
        stage.setStageType(type);
        stage.setStartTime(start);
        stage.setEndTime(start.plusSeconds(Math.max(0, seconds)));
        stage.setDurationSeconds(Math.max(0, seconds));
        stage.setPauseSeconds(0);
        stageMapper.insert(stage);
    }

    private void closeOpenStage(Long sessionId) {
        CookStage open = stageMapper.selectOpenStage(sessionId);
        if (open == null) {
            return;
        }
        LocalDateTime end = LocalDateTime.now();
        int duration = (int) Math.max(0,
                Duration.between(open.getStartTime(), end).getSeconds() - nz(open.getPauseSeconds()));
        open.setEndTime(end);
        open.setDurationSeconds(duration);
        stageMapper.updateById(open);
    }

    /**
     * 把「正在暂停」的那一段折进 pause_seconds，然后清掉标记。
     * 切阶段、完成、中止、超时四处都要先调它，否则暂停时长会漏。
     */
    private void settlePause(CookSession s) {
        String key = pauseKey(s.getId());
        String raw = redis.opsForValue().get(key);
        if (raw == null) {
            return;
        }
        long startMillis = pauseStartOf(raw);
        if (startMillis <= 0) {
            redis.delete(key);
            return;
        }
        int delta = (int) Math.max(0, (System.currentTimeMillis() - startMillis) / 1000);

        s.setPauseSeconds(nz(s.getPauseSeconds()) + delta);
        sessionMapper.updateById(s);

        CookStage open = stageMapper.selectOpenStage(s.getId());
        if (open != null) {
            open.setPauseSeconds(nz(open.getPauseSeconds()) + delta);
            stageMapper.updateById(open);
        }
        redis.delete(key);
    }

    private boolean isPaused(Long sessionId) {
        return Boolean.TRUE.equals(redis.hasKey(pauseKey(sessionId)));
    }

    /** 这次暂停是不是自动停的；没在暂停就是 false */
    private boolean isPausedAuto(Long sessionId) {
        String raw = redis.opsForValue().get(pauseKey(sessionId));
        return raw != null && raw.endsWith("|auto");
    }

    /** 值格式是「毫秒数|auto」或「毫秒数|manual」，脏值返回 0，调用方按没暂停处理 */
    private static long pauseStartOf(String raw) {
        if (raw == null) {
            return 0;
        }
        int bar = raw.indexOf('|');
        String num = bar < 0 ? raw : raw.substring(0, bar);
        try {
            return Long.parseLong(num.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private String pauseKey(Long sessionId) {
        return PAUSE_KEY_PREFIX + sessionId;
    }

    /**
     * 这一顿的每道菜各记一次「做过」。
     * <p>
     * 只累加 cook_count；avg_prep_seconds / avg_cook_seconds 不再更新——
     * 顿级之后分不出「这道菜备了多久」，留着两个测不出来的数字只会误导。
     * 系统模板（family_id = 0）是共享的，这里仍会写它的次数，单家庭使用没问题。
     */
    private void bumpDishCookCount(CookSession s) {
        if (nz(s.getIsManual()) == 1 || nz(s.getIsAbnormal()) == 1) {
            return;
        }
        List<MealOrderDish> dishes = activeDishesByOrder(List.of(s.getOrderId()))
                .getOrDefault(s.getOrderId(), List.of());
        if (dishes.isEmpty()) {
            return;
        }
        Map<Long, Dish> dishMap = dishMapOf(dishes);
        for (MealOrderDish d : dishes) {
            Dish dish = dishMap.get(d.getDishId());
            if (dish == null) {
                continue;
            }
            dish.setCookCount(nz(dish.getCookCount()) + 1);
            dishMapper.updateById(dish);
        }
    }

    /** 这一顿收了尾，订单就置为完成；已经在计时就置为制作中 */
    private void syncOrderStatus(Long orderId) {
        CookSession s = findByOrder(orderId);
        if (s == null) {
            return;
        }
        MealOrder order = orderMapper.selectById(orderId);
        if (order == null || nz(order.getStatus()) == MealOrder.STATUS_CANCELLED) {
            return;
        }
        int target;
        if (s.getStatus() == CookSession.ST_DONE || s.getStatus() == CookSession.ST_ABORTED) {
            target = MealOrder.STATUS_DONE;
        } else if (nz(s.getStatus()) > CookSession.ST_WAITING) {
            target = MealOrder.STATUS_COOKING;
        } else {
            return;
        }
        if (nz(order.getStatus()) != target) {
            order.setStatus(target);
            orderMapper.updateById(order);
        }
    }

    /* ------------------------------------------------------------ VO */

    private List<CookSessionVO> buildVOs(List<MealOrder> orders) {
        if (orders.isEmpty()) {
            return List.of();
        }
        List<Long> orderIds = orders.stream().map(MealOrder::getId).toList();
        Map<Long, CookSession> sessionByOrder = sessionsByOrder(orderIds);
        Map<Long, List<MealOrderDish>> dishesByOrder = activeDishesByOrder(orderIds);
        List<MealOrderDish> allDishes = dishesByOrder.values().stream()
                .flatMap(List::stream).toList();
        Map<Long, Dish> dishMap = dishMapOf(allDishes);

        List<CookSessionVO> result = new ArrayList<>(orders.size());
        for (MealOrder o : orders) {
            List<MealOrderDish> dishes = dishesByOrder.getOrDefault(o.getId(), List.of());
            CookSession s = sessionByOrder.get(o.getId());
            List<CookStage> stages = s == null ? List.of() : stageMapper.selectBySession(s.getId());
            result.add(buildVO(o, s, dishes, dishMap, stages));
        }
        return result;
    }

    private CookSessionVO buildVO(MealOrder order, CookSession s, List<MealOrderDish> dishes,
                                  Map<Long, Dish> dishMap, List<CookStage> stages) {
        boolean paused = s != null && isPaused(s.getId());
        int elapsed = s == null ? 0 : elapsedOf(s, paused);
        CookStage open = stages.stream().filter(st -> st.getEndTime() == null).findFirst().orElse(null);
        Integer currentStageElapsed = open == null ? null : openStageElapsed(open, paused);

        List<CookSessionVO.Stage> stageVOs = stages.stream()
                .map(st -> new CookSessionVO.Stage(
                        st.getStageType(), stageText(st.getStageType()),
                        st.getStartTime(), st.getEndTime(),
                        st.getEndTime() == null
                                ? openStageElapsed(st, paused)
                                : st.getDurationSeconds()))
                .toList();

        List<CookSessionVO.Dish> dishVOs = dishes.stream().map(d -> {
            Dish dish = dishMap.get(d.getDishId());
            return new CookSessionVO.Dish(
                    d.getId(), d.getDishId(),
                    dish == null ? "这道菜" : dish.getName(),
                    dish == null ? null : dish.getCoverUrl(),
                    dish == null ? null : dish.getEstimateMinutes(),
                    d.getDoneTime() != null, d.getDoneTime());
        }).toList();

        Dish first = dishes.isEmpty() ? null : dishMap.get(dishes.get(0).getDishId());
        int estimate = dishVOs.stream()
                .mapToInt(d -> d.estimateMinutes() == null ? 0 : d.estimateMinutes()).sum();
        int status = s == null ? CookSession.ST_WAITING : nz(s.getStatus());

        return new CookSessionVO(
                s == null ? null : s.getId(),
                order.getId(), order.getOrderDate(), order.getMealType(),
                mealText(order.getMealType()), order.getRound(),
                titleOf(dishes, dishMap),
                first == null ? null : first.getCoverUrl(),
                status, s == null ? "待开始" : sessionStatusText(s.getStatus()),
                s == null ? null : s.getStartTime(),
                elapsed,
                s == null ? 0 : nz(s.getTotalSeconds()),
                s == null ? 0 : nz(s.getPauseSeconds()),
                paused,
                paused && isPausedAuto(s.getId()),
                open == null ? null : open.getStageType(),
                open == null ? null : stageText(open.getStageType()),
                currentStageElapsed,
                estimate,
                s == null ? 0 : nz(s.getIsAbnormal()),
                s == null ? 0 : nz(s.getIsManual()),
                dishVOs,
                stageVOs);
    }

    private int elapsedOf(CookSession s, boolean paused) {
        if (s.getStatus() == CookSession.ST_DONE || s.getStatus() == CookSession.ST_ABORTED) {
            return nz(s.getTotalSeconds());
        }
        if (s.getStartTime() == null) {
            return 0;
        }
        long secs = Duration.between(s.getStartTime(), LocalDateTime.now()).getSeconds() - nz(s.getPauseSeconds());
        if (paused) {
            long start = pauseStartOf(redis.opsForValue().get(pauseKey(s.getId())));
            if (start > 0) {
                secs -= Math.max(0, (System.currentTimeMillis() - start) / 1000);
            }
        }
        return (int) Math.max(0, secs);
    }

    private Integer openStageElapsed(CookStage stage, boolean paused) {
        if (stage.getStartTime() == null) {
            return 0;
        }
        long secs = Duration.between(stage.getStartTime(), LocalDateTime.now()).getSeconds()
                - nz(stage.getPauseSeconds());
        if (paused) {
            long start = pauseStartOf(redis.opsForValue().get(pauseKey(stage.getSessionId())));
            if (start > 0) {
                secs -= Math.max(0, (System.currentTimeMillis() - start) / 1000);
            }
        }
        return (int) Math.max(0, secs);
    }

    private static String stageText(Integer type) {
        if (type == null) {
            return "";
        }
        return switch (type) {
            case CookStage.TYPE_PREP -> "备菜";
            case CookStage.TYPE_COOK -> "烹饪";
            case CookStage.TYPE_FINISH -> "收尾";
            default -> "";
        };
    }

    private static String sessionStatusText(Integer status) {
        if (status == null) {
            return "";
        }
        return switch (status) {
            case CookSession.ST_WAITING -> "待开始";
            case CookSession.ST_PREP -> "备菜中";
            case CookSession.ST_COOK -> "烹饪中";
            case CookSession.ST_FINISHING -> "收尾中";
            case CookSession.ST_DONE -> "已完成";
            case CookSession.ST_ABORTED -> "异常结束";
            default -> "";
        };
    }

    private static int nz(Integer v) {
        return v == null ? 0 : v;
    }
}
