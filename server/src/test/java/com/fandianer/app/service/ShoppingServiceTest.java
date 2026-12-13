package com.fandianer.app.service;

import com.fandianer.app.dto.ShoppingAddDTO;
import com.fandianer.app.dto.ShoppingCheckDTO;
import com.fandianer.common.context.FamilyContext;
import com.fandianer.common.exception.BizException;
import com.fandianer.common.result.ResultCode;
import com.fandianer.domain.entity.Ingredient;
import com.fandianer.domain.entity.ShoppingItem;
import com.fandianer.domain.mapper.IngredientMapper;
import com.fandianer.domain.mapper.ShoppingItemMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ShoppingServiceTest {

    @Mock
    private ShoppingItemMapper items;
    @Mock
    private IngredientMapper ingredients;
    @Mock
    private FamilyContext context;
    @InjectMocks
    private ShoppingService service;

    @Test
    void staleCheckReturnsLatestStateWithoutRetry() {
        when(context.familyId()).thenReturn(1L);
        when(context.memberId()).thenReturn(9L);
        when(items.selectById(42L)).thenReturn(item(1L, 3), item(1L, 4));
        when(items.checkWithVersion(eq(42L), eq(3), eq(ShoppingItem.CHECKED), eq(9L), any()))
                .thenReturn(0);

        var result = service.check(request());

        assertFalse(result.ok());
        assertEquals(4, result.item().version());
        assertEquals(ShoppingItem.UNCHECKED, result.item().checkStatus());
        verify(items, times(1)).checkWithVersion(anyLong(), anyInt(), anyInt(), anyLong(), any());
    }

    @Test
    void cannotCheckItemFromAnotherFamily() {
        when(context.familyId()).thenReturn(1L);
        when(items.selectById(42L)).thenReturn(item(2L, 3));

        var error = assertThrows(BizException.class, () -> service.check(request()));

        assertEquals(ResultCode.NOT_FOUND.getCode(), error.getCode());
        verify(items, never()).checkWithVersion(any(), any(), any(), any(), any());
    }

    @Test
    void cannotAddPrivateIngredientFromAnotherFamily() {
        when(context.familyId()).thenReturn(1L);
        Ingredient other = new Ingredient();
        other.setFamilyId(2L);
        when(ingredients.selectById(7L)).thenReturn(other);
        var dto = new ShoppingAddDTO();
        dto.setIngredientId(7L);

        var error = assertThrows(BizException.class, () -> service.addManual(dto));

        assertEquals(ResultCode.NOT_FOUND.getCode(), error.getCode());
        verifyNoInteractions(items);
    }

    private static ShoppingCheckDTO request() {
        var dto = new ShoppingCheckDTO();
        dto.setId(42L);
        dto.setVersion(3);
        dto.setCheckStatus(ShoppingItem.CHECKED);
        return dto;
    }

    private static ShoppingItem item(long familyId, int version) {
        var item = new ShoppingItem();
        item.setId(42L);
        item.setFamilyId(familyId);
        item.setIngredientId(7L);
        item.setCheckStatus(ShoppingItem.UNCHECKED);
        item.setVersion(version);
        return item;
    }
}
