package com.fandianer.app.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fandianer.common.context.FamilyContext;
import com.fandianer.domain.entity.Ingredient;
import com.fandianer.domain.mapper.IngredientMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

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
}
