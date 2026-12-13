package com.fandianer.app.service;

import com.fandianer.app.dto.IngredientCreateDTO;
import com.fandianer.common.context.FamilyContext;
import com.fandianer.domain.entity.Ingredient;
import com.fandianer.domain.mapper.IngredientMapper;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class IngredientServiceTest {
    @Mock private IngredientMapper ingredients;
    @Mock private FamilyContext context;
    @InjectMocks private IngredientService service;

    @ParameterizedTest
    @CsvSource({"true,0", "false,7", ",0"})
    void createsIngredientInRequestedScope(Boolean share, long owner) {
        when(context.familyId()).thenReturn(7L);
        when(ingredients.insert(any(Ingredient.class))).thenAnswer(call -> {
            Ingredient row = call.getArgument(0);
            assertEquals(owner, row.getFamilyId());
            assertEquals(0, row.getAlwaysHave());
            assertTrue(row.visibleTo(7L));
            assertEquals(owner == 0, row.visibleTo(8L));
            row.setId(100L);
            return 1;
        });

        var result = service.create(new IngredientCreateDTO("  芦笋 ", null, null, share));

        assertTrue(result.created());
        assertEquals(100L, result.id());
        assertEquals("芦笋", result.name());
        assertEquals("克", result.unit());
        assertEquals(1, result.category());
    }

    @Test
    void reusesVisibleIngredientWithoutChangingUnitOrScope() {
        when(context.familyId()).thenReturn(7L);
        Ingredient existing = new Ingredient();
        existing.setId(14L);
        existing.setFamilyId(7L);
        existing.setName("鸡蛋");
        existing.setUnit("个");
        existing.setCategory(2);
        when(ingredients.selectOne(any())).thenReturn(existing);

        var result = service.create(new IngredientCreateDTO("鸡蛋", "克", 1, true));

        assertFalse(result.created());
        assertEquals(14L, result.id());
        assertEquals("个", result.unit());
        assertEquals(2, result.category());
        verify(ingredients, never()).insert(any(Ingredient.class));
        verify(ingredients, never()).updateById(any(Ingredient.class));
    }

    @Test
    void validatesTrimmedNamesAndColumnLimits() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            assertTrue(validator.validate(new IngredientCreateDTO("  鸡蛋  ", "个", 2, false)).isEmpty());
            assertFalse(validator.validate(new IngredientCreateDTO("  ", null, null, false)).isEmpty());
            assertFalse(validator.validate(new IngredientCreateDTO("菜".repeat(21), null, null, false)).isEmpty());
            assertFalse(validator.validate(new IngredientCreateDTO("鸡蛋", "个".repeat(11), 2, true)).isEmpty());
            assertFalse(validator.validate(new IngredientCreateDTO("鸡蛋", "个", 7, true)).isEmpty());
        }
    }
}
