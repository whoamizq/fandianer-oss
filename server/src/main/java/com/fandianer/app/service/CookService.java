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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 做饭计时。
 * <p>
 * 只有一个原则：**时间以服务端为准，前端只做插值显示**。
 * 接口返回的 elapsedSeconds 是「到这一刻为止真的过了多久」，
 * 小程序本地只记「我拿到这个数的时间戳」，显示时再加差值。
 * 这样切后台、改手机时间、锁屏，都不会把耗时算错。
 * <p>
 * 暂停不落库成新字段，而是存在 Redis（cook:pause:{sessionId} = 暂停开始的毫秒数）。
 * 恢复或结算时把这段差值加进 pause_seconds。
 * 这样即使进程重启，只要 Redis 还在，暂停时长就不会丢。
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
     * 补录候选：最近 days 天里还没记完成的菜。
     * <p>
     * 三种人会出现：点了开始忘了点结束（会话还开着）、根本没点开始、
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
        List<MealOrderDish> dishes = orderDishMapper.selectList(Wrappers.<MealOrderDish>lambdaQuery()
                .in(MealOrderDish::getOrderId, orderIds)
                .eq(MealOrderDish::getIsReplaced, 0)
                .orderByAsc(MealOrderDish::getId));
        if (dishes.isEmpty()) {
            return List.of();
        }
        List<CookSession> sessions = sessionMapper.selectList(Wrappers.<CookSession>lambdaQuery()
                .in(CookSession::getOrderId, orderIds));
        Map<Long, CookSession> sessionByDish = sessions.stream()
                .collect(Collectors.toMap(CookSession::getOrderDishId, s -> s, (a, b) -> a));
        Map<Long, MealOrder> orderById = orders.stream()
                .collect(Collectors.toMap(MealOrder::getId, o -> o));
        Set<Long> dishIds = dishes.stream().map(MealOrderDish::getDishId).collect(Collectors.toSet());
        Map<Long, String> nameById = dishMapper.selectBatchIds(dishIds).stream()
                .collect(Collectors.toMap(Dish::getId, Dish::getName));

        List<CookCandidateVO> result = new ArrayList<>();
        for (MealOrderDish d : dishes) {
            CookSession s = sessionByDish.get(d.getId());
            if (s != null && (s.getStatus() == CookSession.ST_DONE || s.getStatus() == CookSession.ST_ABORTED)) {
                continue;
            }
            MealOrder o = orderById.get(d.getOrderId());
            if (o == null) {
                continue;
            }
            result.add(new CookCandidateVO(
                    o.getId(), d.getId(), d.getDishId(),
                    nameById.getOrDefault(d.getDishId(), "这道菜没了"),
                    o.getOrderDate(), o.getMealType(), mealText(o.getMealType()), o.getRound(),
                    o.getServings(), o.getStatus(), orderText(o.getStatus()),
                    s == null ? null : s.getId(),
                    s == null ? null : s.getStatus(),
                    s == null ? null : s.getStartTime()));
        }
        return result;
    }

    /**
     * 补录落在哪天：单子是今天的就按现在，往前翻的按那天的饭点。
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
            case MealOrder.STATUS_ACCEPTED -> "接了还没开火";
            case MealOrder.STATUS_COOKING -> "正在做";
            case MealOrder.STATUS_DONE -> "已完成";
            case MealOrder.STATUS_PART_REPLACED -> "换过菜";
            default -> "";
        };
    }

    /** 做饭页入口：今天和昨天接了的单，还没完成的会话 */
    public List<CookSessionVO> todo() {
        Long familyId = familyContext.familyId();
        List<MealOrder> orders = orderMapper.selectList(Wrappers.<MealOrder>lambdaQuery()
                .eq(MealOrder::getFamilyId, familyId)
                .in(MealOrder::getStatus, MealOrder.STATUS_ACCEPTED, MealOrder.STATUS_COOKING)
                .ge(MealOrder::getOrderDate, LocalDate.now().minusDays(1))
                .orderByAsc(MealOrder::getOrderDate));
        if (orders.isEmpty()) {
            return List.of();
        }
        List<Long> orderIds = orders.stream().map(MealOrder::getId).toList();
        List<CookSession> sessions = sessionMapper.selectList(Wrappers.<CookSession>lambdaQuery()
                .in(CookSession::getOrderId, orderIds)
                .in(CookSession::getStatus, CookSession.ST_WAITING, CookSession.ST_PREP,
                        CookSession.ST_COOK, CookSession.ST_FINISHING)
                .orderByDesc(CookSession::getStatus)
                .orderByAsc(CookSession::getId));
        return toVOs(sessions);
    }

    public CookSessionVO detail(Long sessionId) {
        CookSession s = require(sessionId);
        return toVO(s);
    }

    /* ------------------------------------------------------------ 状态流转 */

    /**
     * 开始备菜。幂等：重复点不会把计时清零。
     */
    @Transactional(rollbackFor = Exception.class)
    public CookSessionVO start(Long orderDishId) {
        MealOrderDish detail = orderDishMapper.selectById(orderDishId);
        if (detail == null) {
            throw new BizException(ResultCode.NOT_FOUND, "这道菜不在单里");
        }
        MealOrder order = requireOrder(detail.getOrderId());
        if (order.getStatus() == MealOrder.STATUS_PENDING) {
            throw new BizException(ResultCode.BIZ_ERROR, "还没接单");
        }

        CookSession s = sessionMapper.selectOne(Wrappers.<CookSession>lambdaQuery()
                .eq(CookSession::getOrderDishId, orderDishId).last("LIMIT 1"));
        if (s == null) {
            s = new CookSession();
            s.setFamilyId(order.getFamilyId());
            s.setOrderId(order.getId());
            s.setOrderDishId(orderDishId);
            s.setDishId(detail.getDishId());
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
            return toVO(s);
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
        log.info("开始备菜: sessionId={}, dishId={}", s.getId(), s.getDishId());
        return toVO(s);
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
            throw new BizException(ResultCode.BIZ_ERROR, "这一单已经结束了");
        }
        if (s.getStatus() == CookSession.ST_WAITING) {
            throw new BizException(ResultCode.BIZ_ERROR, "先点开始备菜");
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
        return toVO(s);
    }

    /** 暂停：只往 Redis 写一个时间点，不碰数据库 */
    public CookSessionVO pause(Long sessionId) {
        CookSession s = require(sessionId);
        if (s.getStatus() == CookSession.ST_WAITING || s.getStatus() == CookSession.ST_DONE
                || s.getStatus() == CookSession.ST_ABORTED) {
            throw new BizException(ResultCode.BIZ_ERROR, "现在没有在计时");
        }
        if (!isPaused(sessionId)) {
            redis.opsForValue().set(pauseKey(sessionId), String.valueOf(System.currentTimeMillis()), PAUSE_TTL);
        }
        return toVO(s);
    }

    public CookSessionVO resume(Long sessionId) {
        CookSession s = require(sessionId);
        settlePause(s);
        return toVO(s);
    }

    /**
     * 完成。这是唯一「落章」的地方：算总时长、更新菜品均值、刷日聚合、同步订单状态。
     */
    @Transactional(rollbackFor = Exception.class)
    public CookSessionVO finish(Long sessionId) {
        CookSession s = require(sessionId);
        if (s.getStatus() == CookSession.ST_DONE) {
            return toVO(s);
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

        applyDishStats(s);
        dailySummaryService.recalcDay(s.getFamilyId(), s.getStartTime().toLocalDate());
        syncOrderStatus(s.getOrderId());

        log.info("做完: sessionId={}, dishId={}, 总耗时={}s", s.getId(), s.getDishId(), total);
        return toVO(s);
    }

    /** 手动中止（做糊了、不做了） */
    @Transactional(rollbackFor = Exception.class)
    public CookSessionVO abort(Long sessionId) {
        CookSession s = require(sessionId);
        if (s.getStatus() == CookSession.ST_DONE || s.getStatus() == CookSession.ST_ABORTED) {
            return toVO(s);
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
        return toVO(s);
    }

    /**
     * 手动补录。「我忘了点结束」的唯一出口。
     * 只填总时长，阶段按 30% / 50% / 20% 估，标记 is_manual，不进菜品均值。
     */
    @Transactional(rollbackFor = Exception.class)
    public CookSessionVO manual(CookManualDTO dto) {
        MealOrderDish detail = orderDishMapper.selectById(dto.getOrderDishId());
        if (detail == null) {
            throw new BizException(ResultCode.NOT_FOUND, "这道菜不在单里");
        }
        MealOrder order = requireOrder(detail.getOrderId());

        CookSession s = sessionMapper.selectOne(Wrappers.<CookSession>lambdaQuery()
                .eq(CookSession::getOrderDishId, dto.getOrderDishId()).last("LIMIT 1"));
        if (s != null && (s.getStatus() == CookSession.ST_DONE || s.getStatus() == CookSession.ST_ABORTED)) {
            throw new BizException(ResultCode.BIZ_ERROR, "这一单已经有记录了");
        }
        if (s == null) {
            s = new CookSession();
            s.setFamilyId(order.getFamilyId());
            s.setOrderId(order.getId());
            s.setOrderDishId(detail.getId());
            s.setDishId(detail.getDishId());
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
        sessionMapper.insertOrUpdate(s);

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
        return toVO(s);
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
            log.warn("超时自动结束: sessionId={}, 开始于 {}", s.getId(), s.getStartTime());
        }
        return timedOut.size();
    }

    /* ------------------------------------------------------------ 内部 */

    private CookSession require(Long sessionId) {
        CookSession s = sessionMapper.selectById(sessionId);
        if (s == null) {
            throw new BizException(ResultCode.NOT_FOUND, "没有这次做饭记录");
        }
        if (!familyContext.familyId().equals(s.getFamilyId())) {
            throw new BizException(ResultCode.FORBIDDEN, "这不是你家的记录");
        }
        return s;
    }

    private MealOrder requireOrder(Long orderId) {
        MealOrder order = orderMapper.selectById(orderId);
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
        long startMillis;
        try {
            startMillis = Long.parseLong(raw);
        } catch (NumberFormatException e) {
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

    private String pauseKey(Long sessionId) {
        return PAUSE_KEY_PREFIX + sessionId;
    }

    /**
     * 更新菜品的实测均值。
     * <p>
     * 注意：系统模板（family_id = 0）是共享的，这里仍会写它的均值。
     * 只服务一个家庭时没影响，等真要支持多家庭，得改成「做模板菜时先复制一份到自己家」。
     * 这里留个记号，别到时候想不起来为什么。
     */
    private void applyDishStats(CookSession s) {
        if (nz(s.getIsManual()) == 1 || nz(s.getIsAbnormal()) == 1) {
            return;
        }
        Dish dish = dishMapper.selectById(s.getDishId());
        if (dish == null) {
            return;
        }
        List<CookStage> stages = stageMapper.selectBySession(s.getId());
        int prep = stageSeconds(stages, CookStage.TYPE_PREP);
        int cook = stageSeconds(stages, CookStage.TYPE_COOK);

        int n = nz(dish.getCookCount());
        dish.setAvgPrepSeconds(runningAvg(dish.getAvgPrepSeconds(), prep, n));
        dish.setAvgCookSeconds(runningAvg(dish.getAvgCookSeconds(), cook, n));
        dish.setCookCount(n + 1);
        dishMapper.updateById(dish);
    }

    private Integer runningAvg(Integer oldAvg, int sample, int count) {
        if (count <= 0 || oldAvg == null || oldAvg <= 0) {
            return sample;
        }
        return (int) Math.round((oldAvg * (double) count + sample) / (count + 1));
    }

    private int stageSeconds(List<CookStage> stages, int type) {
        return stages.stream()
                .filter(st -> st.getStageType() != null && st.getStageType() == type)
                .mapToInt(st -> nz(st.getDurationSeconds()))
                .sum();
    }

    /** 所有菜都收了尾，订单就置为完成 */
    private void syncOrderStatus(Long orderId) {
        if (orderId == null) {
            return;
        }
        List<CookSession> sessions = sessionMapper.selectList(Wrappers.<CookSession>lambdaQuery()
                .eq(CookSession::getOrderId, orderId));
        if (sessions.isEmpty()) {
            return;
        }
        MealOrder order = orderMapper.selectById(orderId);
        if (order == null) {
            return;
        }
        boolean allClosed = sessions.stream().allMatch(s ->
                s.getStatus() == CookSession.ST_DONE || s.getStatus() == CookSession.ST_ABORTED);
        boolean anyStarted = sessions.stream().anyMatch(s -> nz(s.getStatus()) > CookSession.ST_WAITING);

        int target;
        if (allClosed && nz(order.getStatus()) != MealOrder.STATUS_CANCELLED) {
            target = MealOrder.STATUS_DONE;
        } else if (anyStarted) {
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

    private List<CookSessionVO> toVOs(List<CookSession> sessions) {
        if (sessions.isEmpty()) {
            return List.of();
        }
        Set<Long> dishIds = sessions.stream().map(CookSession::getDishId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Dish> dishMap = dishIds.isEmpty() ? Map.of()
                : dishMapper.selectByIds(dishIds).stream()
                .collect(Collectors.toMap(Dish::getId, d -> d, (a, b) -> a));

        List<CookSessionVO> result = new ArrayList<>();
        for (CookSession s : sessions) {
            result.add(buildVO(s, dishMap.get(s.getDishId()), stageMapper.selectBySession(s.getId())));
        }
        return result;
    }

    private CookSessionVO toVO(CookSession s) {
        return buildVO(s, dishMapper.selectById(s.getDishId()), stageMapper.selectBySession(s.getId()));
    }

    private CookSessionVO buildVO(CookSession s, Dish dish, List<CookStage> stages) {
        boolean paused = isPaused(s.getId());
        int elapsed = elapsedOf(s, paused);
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

        return new CookSessionVO(
                s.getId(), s.getOrderId(), s.getOrderDishId(), s.getDishId(),
                dish == null ? "这道菜" : dish.getName(),
                dish == null ? null : dish.getCoverUrl(),
                s.getStatus(), sessionStatusText(s.getStatus()),
                s.getStartTime(), elapsed, s.getTotalSeconds(), s.getPauseSeconds(), paused,
                open == null ? null : open.getStageType(),
                open == null ? null : stageText(open.getStageType()),
                currentStageElapsed,
                dish == null ? null : dish.getEstimateMinutes(),
                s.getIsAbnormal(), s.getIsManual(),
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
            String raw = redis.opsForValue().get(pauseKey(s.getId()));
            if (raw != null) {
                try {
                    secs -= Math.max(0, (System.currentTimeMillis() - Long.parseLong(raw)) / 1000);
                } catch (NumberFormatException ignored) {
                    // 脏值忽略，宁可少扣也不要把耗时算成负数
                }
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
            String raw = redis.opsForValue().get(pauseKey(stage.getSessionId()));
            if (raw != null) {
                try {
                    secs -= Math.max(0, (System.currentTimeMillis() - Long.parseLong(raw)) / 1000);
                } catch (NumberFormatException ignored) {
                    // 同上
                }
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
