package com.fandianer.app.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fandianer.app.dto.IngredientCreateDTO;
import com.fandianer.app.vo.IngredientCreateVO;
import com.fandianer.common.context.FamilyContext;
import com.fandianer.domain.entity.Ingredient;
import com.fandianer.domain.mapper.IngredientMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 食材库。可见范围同样是「自己的 + 系统模板」。
 */
@Service
@RequiredArgsConstructor
public class IngredientService {

    private final IngredientMapper ingredientMapper;
    private final FamilyContext familyContext;

    public List<IngredientVO> list(String keyword) {
        Long familyId = familyContext.familyId();
        List<Ingredient> rows = ingredientMapper.selectList(Wrappers.<Ingredient>lambdaQuery()
                .in(Ingredient::getFamilyId, FamilyContext.TEMPLATE_FAMILY_ID, familyId)
                .like(keyword != null && !keyword.isBlank(), Ingredient::getName, keyword)
                .orderByAsc(Ingredient::getCategory)
                .orderByAsc(Ingredient::getId));
        return rows.stream()
                .map(i -> new IngredientVO(i.getId(), i.getName(), i.getUnit(),
                        i.getCategory(), i.getAlwaysHave()))
                .toList();
    }

    public record IngredientVO(Long id, String name, String unit, Integer category, Integer alwaysHave) {
    }

    /** 在家庭可见范围内查重，已有记录保持原有单位和共享范围。 */
    @Transactional(rollbackFor = Exception.class)
    public IngredientCreateVO create(IngredientCreateDTO dto) {
        Long familyId = familyContext.familyId();
        Ingredient same = ingredientMapper.selectOne(Wrappers.<Ingredient>lambdaQuery()
                .in(Ingredient::getFamilyId, FamilyContext.TEMPLATE_FAMILY_ID, familyId)
                .eq(Ingredient::getName, dto.name())
                .orderByDesc(Ingredient::getFamilyId)
                .orderByAsc(Ingredient::getId)
                .last("LIMIT 1"));
        if (same != null) {
            return new IngredientCreateVO(same.getId(), same.getName(), same.getUnit(),
                    same.getCategory(), false);
        }

        boolean share = !Boolean.FALSE.equals(dto.share());
        Ingredient row = new Ingredient();
        row.setFamilyId(share ? FamilyContext.TEMPLATE_FAMILY_ID : familyId);
        row.setName(dto.name());
        row.setUnit(StringUtils.hasText(dto.unit()) ? dto.unit() : "克");
        row.setCategory(dto.category() == null ? 1 : dto.category());
        row.setAlwaysHave(0);
        ingredientMapper.insert(row);
        return new IngredientCreateVO(row.getId(), row.getName(), row.getUnit(), row.getCategory(), true);
    }
}
