package com.fandianer.app.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fandianer.app.dto.DishSaveDTO;
import com.fandianer.app.vo.DishItemVO;
import com.fandianer.app.vo.DishVO;
import com.fandianer.app.vo.TemplateImportVO;
import com.fandianer.common.context.FamilyContext;
import com.fandianer.common.exception.BizException;
import com.fandianer.common.result.PageResult;
import com.fandianer.common.result.ResultCode;
import com.fandianer.domain.entity.Dish;
import com.fandianer.domain.entity.DishHidden;
import com.fandianer.domain.entity.DishIngredient;
import com.fandianer.domain.entity.Family;
import com.fandianer.domain.entity.FamilyMember;
import com.fandianer.domain.entity.Ingredient;
import com.fandianer.domain.mapper.DishHiddenMapper;
import com.fandianer.domain.mapper.DishIngredientMapper;
import com.fandianer.domain.mapper.DishMapper;
import com.fandianer.domain.mapper.FamilyMapper;
import com.fandianer.domain.mapper.IngredientMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 菜谱库。
 * <p>
 * 家庭可见范围统一是「自己的 + 系统模板（family_id = 0）」，
 * 这样新家庭不用先做一次导入就能直接点单。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DishService {

    private final DishMapper dishMapper;
    private final DishIngredientMapper dishIngredientMapper;
    private final IngredientMapper ingredientMapper;
    private final FamilyMapper familyMapper;
    private final DishHiddenMapper dishHiddenMapper;
    private final FamilyContext familyContext;
    private final FileAppService fileAppService;

    /* ------------------------------------------------------------ 查 */

    /**
     * @param scope 1 = 只看我家的，2 = 只看公用推荐，空 = 两者都要（兼容老调用）
     */
    public PageResult<DishItemVO> list(int pageNum, int pageSize, String keyword, Integer status, Integer scope) {
        Long familyId = familyContext.familyId();
        boolean onlyMine = scope != null && scope == 1;
        boolean onlyTemplate = scope != null && scope == 2;
        Set<Long> hidden = hiddenDishIds(familyId);

        IPage<Dish> page = dishMapper.selectPage(new Page<>(pageNum, pageSize),
                Wrappers.<Dish>lambdaQuery()
                        .in(Dish::getFamilyId, FamilyContext.TEMPLATE_FAMILY_ID, familyId)
                        .eq(onlyMine, Dish::getFamilyId, familyId)
                        .eq(onlyTemplate, Dish::getFamilyId, FamilyContext.TEMPLATE_FAMILY_ID)
                        .notIn(!hidden.isEmpty(), Dish::getId, hidden)
                        // 默认排除归档菜谱，显式指定状态时按该状态查询。
                        .eq(status != null, Dish::getStatus, status)
                        .ne(status == null, Dish::getStatus, 3)
                        .like(StringUtils.hasText(keyword), Dish::getName, keyword)
                        .orderByDesc(Dish::getFamilyId)
                        .orderByAsc(Dish::getId));

        List<DishItemVO> items = page.getRecords().stream().map(this::toItem).toList();
        return new PageResult<>(page.getTotal(), items);
    }

    /** 这个家隐藏掉的公用菜 id */
    private Set<Long> hiddenDishIds(Long familyId) {
        return dishHiddenMapper.selectList(Wrappers.<DishHidden>lambdaQuery()
                        .eq(DishHidden::getFamilyId, familyId))
                .stream().map(DishHidden::getDishId).collect(Collectors.toSet());
    }

    public int hiddenCount() {
        return dishHiddenMapper.selectList(Wrappers.<DishHidden>lambdaQuery()
                .eq(DishHidden::getFamilyId, familyContext.familyId())).size();
    }

    /** 将模板复制到当前家庭，已有未归档同名菜谱时复用其 ID。 */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public TemplateImportVO importTemplate(Long id) {
        Long familyId = familyContext.familyId();
        lockFamily(familyId);
        Dish src = requireVisible(id, familyId);
        if (!isTemplate(src)) {
            throw new BizException(ResultCode.PARAM_ERROR, "这道菜本来就是你家自己的");
        }

        Dish same = sameNameDish(familyId, src.getName(), null);
        if (same != null) {
            log.info("模板菜重复复制被合并: src={}, existed={}, familyId={}", src.getId(), same.getId(), familyId);
            return new TemplateImportVO(same.getId(), same.getName(), false);
        }

        Dish copy = new Dish();
        copy.setFamilyId(familyId);
        copy.setName(src.getName());
        copy.setCoverUrl(src.getCoverUrl());
        copy.setLunchScore(src.getLunchScore());
        copy.setSpicyLevel(src.getSpicyLevel());
        copy.setMeatType(src.getMeatType());
        copy.setVeggieRatio(src.getVeggieRatio());
        copy.setCookingMethod(src.getCookingMethod());
        copy.setOilLevel(src.getOilLevel());
        copy.setTasteTags(src.getTasteTags());
        copy.setMealTimeMask(src.getMealTimeMask());
        copy.setEstimateMinutes(src.getEstimateMinutes());
        copy.setCanPrepAhead(src.getCanPrepAhead());
        copy.setStatus(1);
        copy.setCookCount(0);
        copy.setAvgPrepSeconds(0);
        copy.setAvgCookSeconds(0);
        dishMapper.insert(copy);

        List<DishIngredient> ings = dishIngredientMapper.selectList(
                Wrappers.<DishIngredient>lambdaQuery().eq(DishIngredient::getDishId, src.getId()));
        for (DishIngredient ing : ings) {
            DishIngredient row = new DishIngredient();
            row.setDishId(copy.getId());
            row.setIngredientId(ing.getIngredientId());
            row.setAmount(ing.getAmount());
            row.setUnit(ing.getUnit());
            row.setIsOptional(ing.getIsOptional());
            dishIngredientMapper.insert(row);
        }

        // 拿回家之后就别再藏着了
        dishHiddenMapper.delete(Wrappers.<DishHidden>lambdaQuery()
                .eq(DishHidden::getFamilyId, familyId)
                .eq(DishHidden::getDishId, src.getId()));

        log.info("模板菜复制: src={}, new={}, familyId={}", src.getId(), copy.getId(), familyId);
        return new TemplateImportVO(copy.getId(), copy.getName(), true);
    }

    /** 不想看到的公用菜，只对自己家生效 */
    public void hideTemplate(Long id) {
        Long familyId = familyContext.familyId();
        Dish dish = requireVisible(id, familyId);
        if (!isTemplate(dish)) {
            throw new BizException(ResultCode.PARAM_ERROR, "自己的菜用「归档」，不用隐藏");
        }
        dishHiddenMapper.insertIgnore(familyId, id);
    }

    /** 全部恢复，返回恢复了几道 */
    public int showAllTemplates() {
        Long familyId = familyContext.familyId();
        return dishHiddenMapper.delete(Wrappers.<DishHidden>lambdaQuery()
                .eq(DishHidden::getFamilyId, familyId));
    }

    public DishVO detail(Long id) {
        Long familyId = familyContext.familyId();
        Dish dish = requireVisible(id, familyId);

        List<DishIngredient> relations = dishIngredientMapper.selectList(
                Wrappers.<DishIngredient>lambdaQuery().eq(DishIngredient::getDishId, id));

        Map<Long, Ingredient> ingredientMap = loadIngredients(relations);

        List<DishVO.IngredientVO> items = relations.stream()
                .map(r -> {
                    Ingredient ing = ingredientMap.get(r.getIngredientId());
                    return new DishVO.IngredientVO(
                            r.getIngredientId(),
                            ing == null ? "未知食材" : ing.getName(),
                            r.getAmount(),
                            r.getUnit());
                })
                .toList();

        LocalDateTime lastCook = dishMapper.selectLastCookTime(familyId, id);

        return new DishVO(
                dish.getId(), dish.getName(),
                fileAppService.toAbsolute(dish.getCoverUrl()),
                dish.getLunchScore(), dish.getSpicyLevel(), dish.getMeatType(),
                dish.getVeggieRatio(), dish.getCookingMethod(), dish.getOilLevel(),
                dish.getTasteTags(), dish.getMealTimeMask(), dish.getEstimateMinutes(),
                dish.getAvgPrepSeconds(), dish.getAvgCookSeconds(), dish.getCookCount(),
                dish.getCanPrepAhead(), dish.getStatus(),
                isTemplate(dish),
                lastCook == null ? null : lastCook.toLocalDate().toString(),
                items);
    }

    public List<DishItemVO> recommend(int limit, Integer mealType) {
        return recommend(limit, mealType, null);
    }

    /**
     * 今日推荐。规则版，不上 AI。
     * 推荐评分：带饭友好度加分，近 3 天 / 7 天内做过的重罚。
     *
     * @param exclude 逗号分隔的已展示菜品 ID，同时排除可见范围内的同名菜品。
     */
    public List<DishItemVO> recommend(int limit, Integer mealType, String exclude) {
        Long familyId = familyContext.familyId();
        Family family = familyMapper.selectById(familyId);
        if (family == null) {
            throw new BizException(ResultCode.NOT_IN_FAMILY);
        }

        List<Dish> all = dishMapper.selectList(Wrappers.<Dish>lambdaQuery()
                .in(Dish::getFamilyId, FamilyContext.TEMPLATE_FAMILY_ID, familyId)
                .eq(Dish::getStatus, 1));

        Set<Long> excludeIds = parseIds(exclude);
        Set<String> excludeNames = all.stream()
                .filter(d -> excludeIds.contains(d.getId()))
                .map(this::nameKeyOf)
                .collect(Collectors.toSet());

        // 忌口是硬约束，命中直接剔除。家里和我自己的都算
        Set<Long> blocked = blockedDishIds(family, all);
        // 自己家隐藏掉的公用菜，推荐里也不推
        blocked.addAll(hiddenDishIds(familyId));
        Map<Long, Integer> recent7 = recentCookCount(familyId, 7);
        Map<Long, Integer> recent3 = recentCookCount(familyId, 3);

        int spicyLimit = spicyLimitOf(family);
        int mealBit = mealBitOf(mealType);

        List<Dish> candidates = all.stream()
                .filter(d -> !blocked.contains(d.getId()))
                .filter(d -> !excludeIds.contains(d.getId()))
                .filter(d -> !excludeNames.contains(nameKeyOf(d)))
                .filter(d -> d.getSpicyLevel() == null || d.getSpicyLevel() <= spicyLimit)
                .filter(d -> mealBit == 0 || ((d.getMealTimeMask() == null ? 6 : d.getMealTimeMask()) & mealBit) != 0)
                .toList();

        // 先按推荐分排序，同分时优先家庭菜谱。在截取结果前按名称去重。
        Map<String, Dish> byName = new LinkedHashMap<>();
        candidates.stream()
                .sorted((a, b) -> {
                    int byScore = Double.compare(score(b, recent7, recent3), score(a, recent7, recent3));
                    return byScore != 0 ? byScore : Boolean.compare(isTemplate(a), isTemplate(b));
                })
                .forEach(d -> byName.putIfAbsent(nameKeyOf(d), d));

        return byName.values().stream()
                .limit(Math.max(1, limit))
                .map(this::toItem)
                .toList();
    }

    /** 同名判断用的小写去空格键；没名字的用 id 兜底，免得都挤进同一个 key */
    private String nameKeyOf(Dish d) {
        String n = d.getName();
        return n == null || n.isBlank() ? "#" + d.getId() : n.trim().toLowerCase(java.util.Locale.ROOT);
    }

    /** "1,2,3" → {1,2,3}，脏值直接跳过，不让一个错参数整页报错 */
    private Set<Long> parseIds(String raw) {
        Set<Long> ids = new LinkedHashSet<>();
        if (raw == null || raw.isBlank()) {
            return ids;
        }
        for (String part : raw.split(",")) {
            String s = part.trim();
            if (s.isEmpty()) continue;
            try {
                ids.add(Long.parseLong(s));
            } catch (NumberFormatException ignored) {
                // 忽略脏值
            }
            // 防止有人拼上千个 id 把 SQL 参数撑爆
            if (ids.size() >= 200) break;
        }
        return ids;
    }

    private double score(Dish d, Map<Long, Integer> recent7, Map<Long, Integer> recent3) {
        int lunch = d.getLunchScore() == null ? 2 : d.getLunchScore();
        // 带饭友好度：优 +20 / 良 +5 / 差 -40
        double s = switch (lunch) {
            case 3 -> 20;
            case 1 -> -40;
            default -> 5;
        };
        s -= recent7.getOrDefault(d.getId(), 0) * 30;
        s -= recent3.getOrDefault(d.getId(), 0) * 60;
        // 没做过的菜给一点额外机会，避免永远是那几道
        if (d.getCookCount() == null || d.getCookCount() == 0) {
            s += 15;
        }
        return s;
    }

    /** 家庭忌口对应的菜品 id，一次查完 */
    private Set<Long> blockedDishIds(Family family, List<Dish> dishes) {
        Set<Long> result = new HashSet<>();
        if (dishes.isEmpty()) {
            return result;
        }
        Set<Long> avoidIngredientIds = new LinkedHashSet<>();
        // 家里的忌口 + 我自己单独加的，一起算
        appendIds(avoidIngredientIds, family == null ? null : family.getAvoidIngredients());
        FamilyMember me = memberQuietly();
        appendIds(avoidIngredientIds, me == null ? null : me.getAvoidIngredients());

        if (avoidIngredientIds.isEmpty()) {
            return result;
        }
        List<Long> dishIds = dishes.stream().map(Dish::getId).toList();
        dishIngredientMapper.selectList(Wrappers.<DishIngredient>lambdaQuery()
                        .in(DishIngredient::getDishId, dishIds)
                        .in(DishIngredient::getIngredientId, avoidIngredientIds))
                .forEach(r -> result.add(r.getDishId()));
        return result;
    }

    /** 个人辣度设过就按个人的（0 = 不辣，也是有效值），-1 或没设跟家里 */
    private int spicyLimitOf(Family family) {
        FamilyMember me = memberQuietly();
        if (me != null && me.getSpicyLimit() != null && me.getSpicyLimit() >= 0) {
            return me.getSpicyLimit();
        }
        return family == null || family.getSpicyLimit() == null ? 3 : family.getSpicyLimit();
    }

    /** 推荐可能被后台或未入家场景调用，拿不到成员不能直接炸 */
    private FamilyMember memberQuietly() {
        try {
            return familyContext.member();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static void appendIds(Set<Long> target, String csv) {
        if (!StringUtils.hasText(csv)) {
            return;
        }
        for (String s : csv.split(",")) {
            if (StringUtils.hasText(s)) {
                try {
                    target.add(Long.parseLong(s.trim()));
                } catch (NumberFormatException ignored) {
                    // 脏数据跳过，不让一行脏数据卡死整个推荐
                }
            }
        }
    }

    private Map<Long, Integer> recentCookCount(Long familyId, int days) {
        LocalDateTime since = LocalDate.now().minusDays(days).atStartOfDay();
        Map<Long, Integer> map = new HashMap<>();
        for (Map<String, Object> row : dishMapper.countRecentCooks(familyId, since)) {
            Object id = row.get("dishId") == null ? row.get("dish_id") : row.get("dishId");
            Object cnt = row.get("cnt") == null ? row.get("CNT") : row.get("cnt");
            if (id instanceof Number n && cnt instanceof Number c) {
                map.put(n.longValue(), c.intValue());
            }
        }
        return map;
    }

    private int mealBitOf(Integer mealType) {
        if (mealType == null) {
            return 0;
        }
        return switch (mealType) {
            case 3 -> 1;
            case 1 -> 2;
            case 2 -> 4;
            case 4 -> 8;
            default -> 0;
        };
    }

    /* ------------------------------------------------------------ 写 */

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public Long save(DishSaveDTO dto) {
        Long familyId = familyContext.familyId();
        lockFamily(familyId);

        Dish target;
        // 兼容旧客户端用 0 或负数表示新增。
        if (dto.getId() != null && dto.getId() > 0) {
            Dish existing = requireVisible(dto.getId(), familyId);
            if (isTemplate(existing)) {
                // 改系统模板 = 给这个家庭复制一份，绝不污染别人的默认菜谱
                target = new Dish();
                target.setFamilyId(familyId);
                target.setCookCount(0);
                target.setAvgPrepSeconds(0);
                target.setAvgCookSeconds(0);
            } else {
                if (!familyId.equals(existing.getFamilyId())) {
                    throw new BizException(ResultCode.FORBIDDEN, "这不是你家的菜");
                }
                target = existing;
            }
        } else {
            target = new Dish();
            target.setFamilyId(familyId);
            target.setCookCount(0);
            target.setAvgPrepSeconds(0);
            target.setAvgCookSeconds(0);
        }

        String name = dto.getName().trim();
        if (!name.equals(target.getName()) && !Boolean.TRUE.equals(dto.getAllowDuplicate())
                && sameNameDish(familyId, name, target.getId()) != null) {
            throw new BizException(ResultCode.DISH_NAME_DUPLICATE);
        }
        target.setName(name);
        target.setCoverUrl(fileAppService.toRelative(dto.getCoverUrl()));
        target.setLunchScore(dto.getLunchScore() == null ? 2 : dto.getLunchScore());
        target.setSpicyLevel(dto.getSpicyLevel() == null ? 0 : dto.getSpicyLevel());
        target.setMeatType(dto.getMeatType() == null ? 2 : dto.getMeatType());
        target.setVeggieRatio(dto.getVeggieRatio() == null ? 2 : dto.getVeggieRatio());
        target.setCookingMethod(dto.getCookingMethod() == null ? 3 : dto.getCookingMethod());
        target.setOilLevel(dto.getOilLevel() == null ? 2 : dto.getOilLevel());
        target.setTasteTags(dto.getTasteTags());
        target.setMealTimeMask(dto.getMealTimeMask() == null ? 6 : dto.getMealTimeMask());
        target.setEstimateMinutes(dto.getEstimateMinutes() == null ? 30 : dto.getEstimateMinutes());
        target.setCanPrepAhead(dto.getCanPrepAhead() == null ? 0 : dto.getCanPrepAhead());
        target.setStatus(1);

        if (target.getId() == null) {
            dishMapper.insert(target);
        } else {
            dishMapper.updateById(target);
        }

        replaceIngredients(familyId, target.getId(), dto.getIngredients());
        log.info("菜谱保存: dishId={}, familyId={}", target.getId(), familyId);
        return target.getId();
    }

    public void updateStatus(Long id, Integer status) {
        if (status == null || status < 1 || status > 3) {
            throw new BizException(ResultCode.PARAM_ERROR, "状态值不对");
        }
        Long familyId = familyContext.familyId();
        Dish dish = requireVisible(id, familyId);
        if (isTemplate(dish)) {
            throw new BizException(ResultCode.FORBIDDEN, "系统模板不能改，先编辑成自己的菜");
        }
        dish.setStatus(status);
        dishMapper.updateById(dish);
    }

    private boolean isTemplate(Dish dish) {
        return dish.getFamilyId() != null
                && FamilyContext.TEMPLATE_FAMILY_ID == dish.getFamilyId().longValue();
    }

    // 按家庭串行化导入和保存。READ_COMMITTED 确保等待锁后能读到前一个事务刚提交的菜谱。
    private void lockFamily(Long familyId) {
        Family family = familyMapper.selectOne(Wrappers.<Family>lambdaQuery()
                .eq(Family::getId, familyId).last("FOR UPDATE"));
        if (family == null) {
            throw new BizException(ResultCode.NOT_IN_FAMILY);
        }
    }

    /** 家庭内按名称查重。排除已归档菜谱和当前编辑的记录。 */
    private Dish sameNameDish(Long familyId, String name, Long excludeId) {
        if (!StringUtils.hasText(name)) {
            return null;
        }
        return dishMapper.selectOne(Wrappers.<Dish>lambdaQuery()
                .eq(Dish::getFamilyId, familyId)
                .eq(Dish::getName, name.trim())
                .ne(Dish::getStatus, 3)
                .ne(excludeId != null, Dish::getId, excludeId)
                .orderByAsc(Dish::getId)
                .last("LIMIT 1"));
    }

    private void replaceIngredients(Long familyId, Long dishId, List<DishSaveDTO.Item> items) {
        dishIngredientMapper.delete(Wrappers.<DishIngredient>lambdaQuery()
                .eq(DishIngredient::getDishId, dishId));
        if (items == null || items.isEmpty()) {
            return;
        }
        // 写入关联前统一校验食材归属，异常时回滚整次保存。
        Set<Long> ids = items.stream().map(DishSaveDTO.Item::getIngredientId)
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return;
        }
        Map<Long, Ingredient> found = loadIngredientsByIds(ids);
        if (found.size() != ids.size() || found.values().stream().anyMatch(i -> !i.visibleTo(familyId))) {
            throw new BizException(ResultCode.NOT_FOUND, "食材不存在或不可用");
        }
        List<DishIngredient> rows = new ArrayList<>();
        for (DishSaveDTO.Item item : items) {
            Ingredient ing = found.get(item.getIngredientId());
            if (ing == null) {
                continue;
            }
            DishIngredient row = new DishIngredient();
            row.setDishId(dishId);
            row.setIngredientId(ing.getId());
            row.setAmount(item.getAmount() == null ? java.math.BigDecimal.ZERO : item.getAmount());
            row.setUnit(StringUtils.hasText(item.getUnit()) ? item.getUnit() : ing.getUnit());
            row.setIsOptional(0);
            rows.add(row);
        }
        rows.forEach(dishIngredientMapper::insert);
    }

    /* ------------------------------------------------------------ 工具 */

    private Dish requireVisible(Long id, Long familyId) {
        Dish dish = dishMapper.selectById(id);
        if (dish == null) {
            throw new BizException(ResultCode.NOT_FOUND, "这道菜不见了");
        }
        boolean visible = isTemplate(dish) || familyId.equals(dish.getFamilyId());
        if (!visible) {
            throw new BizException(ResultCode.FORBIDDEN, "这不是你家的菜");
        }
        return dish;
    }

    private Map<Long, Ingredient> loadIngredients(List<DishIngredient> relations) {
        Set<Long> ids = relations.stream().map(DishIngredient::getIngredientId).collect(Collectors.toSet());
        return loadIngredientsByIds(ids);
    }

    private Map<Long, Ingredient> loadIngredientsByIds(Set<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return ingredientMapper.selectByIds(ids).stream()
                .collect(Collectors.toMap(Ingredient::getId, i -> i, (a, b) -> a));
    }

    private DishItemVO toItem(Dish d) {
        return new DishItemVO(d.getId(), d.getName(),
                fileAppService.toAbsolute(d.getCoverUrl()),
                d.getLunchScore(), d.getSpicyLevel(), d.getMeatType(),
                d.getEstimateMinutes(), d.getTasteTags(), d.getMealTimeMask(), d.getStatus(),
                isTemplate(d));
    }
}
