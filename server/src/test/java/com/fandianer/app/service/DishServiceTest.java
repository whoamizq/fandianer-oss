package com.fandianer.app.service;

import com.fandianer.app.dto.DishSaveDTO;
import com.fandianer.common.context.FamilyContext;
import com.fandianer.common.exception.BizException;
import com.fandianer.common.result.ResultCode;
import com.fandianer.domain.entity.Dish;
import com.fandianer.domain.entity.Family;
import com.fandianer.domain.entity.Ingredient;
import com.fandianer.domain.mapper.DishHiddenMapper;
import com.fandianer.domain.mapper.DishIngredientMapper;
import com.fandianer.domain.mapper.DishMapper;
import com.fandianer.domain.mapper.FamilyMapper;
import com.fandianer.domain.mapper.IngredientMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DishServiceTest {
    @Mock private DishMapper dishes;
    @Mock private FamilyMapper families;
    @Mock private DishIngredientMapper ingredients;
    @Mock private DishHiddenMapper hidden;
    @Mock private IngredientMapper ingredientMapper;
    @Mock private FamilyContext context;
    @Mock private FileAppService files;
    @InjectMocks private DishService service;

    @Test
    void importingTwiceReusesTheFamilyCopy() {
        readyFamily();
        when(dishes.selectById(1L)).thenReturn(dish(1L, 0L));
        when(dishes.selectOne(any())).thenReturn(null, dish(42L, 7L));
        assignId();

        var first = service.importTemplate(1L);
        var second = service.importTemplate(1L);

        assertTrue(first.created());
        assertFalse(second.created());
        assertEquals(42L, first.id());
        assertEquals(first.id(), second.id());
        verify(dishes).insert(any(Dish.class));
    }

    @Test
    void duplicateRequiresExplicitConfirmation() {
        readyFamily();
        var dto = new DishSaveDTO();
        dto.setName(" 番茄炒蛋 ");
        when(dishes.selectOne(any())).thenReturn(dish(42L, 7L));

        var error = assertThrows(BizException.class, () -> service.save(dto));
        assertEquals(ResultCode.DISH_NAME_DUPLICATE.getCode(), error.getCode());
        verify(dishes, never()).insert(any(Dish.class));

        assignId();
        dto.setAllowDuplicate(true);
        assertEquals(42L, service.save(dto));
    }

    @Test
    void zeroIdFromLegacyClientCreatesNewDish() {
        readyFamily();
        assignId();
        var dto = new DishSaveDTO();
        dto.setId(0L);
        dto.setName("番茄炒蛋");

        assertEquals(42L, service.save(dto));
        verify(dishes, never()).selectById(0L);
    }

    @Test
    void recommendationsDeduplicateBeforeLimitAndPreferFamilyOnTie() {
        when(context.familyId()).thenReturn(7L);
        when(families.selectById(7L)).thenReturn(new Family());
        var another = dish(2L, 0L);
        another.setName("青椒肉丝");
        when(dishes.selectList(any())).thenReturn(List.of(dish(1L, 0L), dish(42L, 7L), another));

        var result = service.recommend(2, null);

        assertEquals(2, result.size());
        assertEquals(42L, result.get(0).id());
        assertEquals("青椒肉丝", result.get(1).name());
    }

    @Test
    void excludeSkipsVisibleNamesAcrossScopesAndIgnoresInvalidIds() {
        when(context.familyId()).thenReturn(7L);
        when(families.selectById(7L)).thenReturn(new Family());
        var another = dish(2L, 0L);
        another.setName("青椒肉丝");
        when(dishes.selectList(any())).thenReturn(List.of(dish(1L, 0L), dish(42L, 7L), another));

        var result = service.recommend(3, null, " 42,invalid,,42");

        assertEquals(1, result.size());
        assertEquals(2L, result.get(0).id());
    }

    @Test
    void cannotArchivePublicTemplate() {
        when(context.familyId()).thenReturn(7L);
        when(dishes.selectById(1L)).thenReturn(dish(1L, 0L));

        var error = assertThrows(BizException.class, () -> service.updateStatus(1L, 3));

        assertEquals(ResultCode.FORBIDDEN.getCode(), error.getCode());
        verify(dishes, never()).updateById(any(Dish.class));
    }

    @Test
    void cannotAttachPrivateIngredientFromAnotherFamily() {
        readyFamily();
        assignId();
        Ingredient other = new Ingredient();
        other.setId(5L);
        other.setFamilyId(8L);
        when(ingredientMapper.selectByIds(any())).thenReturn(List.of(other));
        var item = new DishSaveDTO.Item();
        item.setIngredientId(5L);
        var dto = new DishSaveDTO();
        dto.setName("番茄炒蛋");
        dto.setIngredients(List.of(item));

        var error = assertThrows(BizException.class, () -> service.save(dto));

        assertEquals(ResultCode.NOT_FOUND.getCode(), error.getCode());
    }

    private void readyFamily() {
        when(context.familyId()).thenReturn(7L);
        when(families.selectOne(any())).thenReturn(new Family());
    }

    private void assignId() {
        when(dishes.insert(any(Dish.class))).thenAnswer(invocation -> {
            Dish copy = invocation.getArgument(0);
            assertEquals(7L, copy.getFamilyId());
            assertEquals("番茄炒蛋", copy.getName());
            copy.setId(42L);
            return 1;
        });
    }

    private static Dish dish(Long id, Long familyId) {
        var dish = new Dish();
        dish.setId(id);
        dish.setFamilyId(familyId);
        dish.setName("番茄炒蛋");
        return dish;
    }
}
