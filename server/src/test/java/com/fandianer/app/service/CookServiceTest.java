package com.fandianer.app.service;

import com.fandianer.common.context.FamilyContext;
import com.fandianer.common.exception.BizException;
import com.fandianer.domain.entity.CookSession;
import com.fandianer.domain.entity.MealOrder;
import com.fandianer.domain.entity.MealOrderDish;
import com.fandianer.domain.mapper.CookSessionMapper;
import com.fandianer.domain.mapper.CookStageMapper;
import com.fandianer.domain.mapper.DishMapper;
import com.fandianer.domain.mapper.MealOrderDishMapper;
import com.fandianer.domain.mapper.MealOrderMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CookServiceTest {
    @Mock private DishMapper recipes;
    @Mock private MealOrderMapper orders;
    @Mock private MealOrderDishMapper dishes;
    @Mock private CookSessionMapper sessions;
    @Mock private CookStageMapper stages;
    @Mock private FamilyContext context;
    @Mock private StringRedisTemplate redis;
    @InjectMocks private CookService service;

    private void order(int status) {
        var order = new MealOrder();
        order.setId(10L);
        order.setFamilyId(7L);
        order.setStatus(status);
        when(context.familyId()).thenReturn(7L);
        when(orders.selectById(10L)).thenReturn(order);
    }

    @Test
    void acceptedMealHasNoTimerUntilStarted() {
        order(MealOrder.STATUS_ACCEPTED);
        var first = new MealOrderDish();
        first.setOrderId(10L);
        first.setId(11L);
        first.setDishId(1L);
        var second = new MealOrderDish();
        second.setOrderId(10L);
        second.setId(12L);
        second.setDishId(2L);
        when(dishes.selectList(any())).thenReturn(List.of(first, second));

        var result = service.detailByOrder(10L);

        assertNull(result.id());
        assertEquals(CookSession.ST_WAITING, result.status());
        assertEquals(2, result.dishes().size());
        verifyNoInteractions(stages, redis);
    }

    @Test
    void repeatedStartKeepsExistingSession() {
        order(MealOrder.STATUS_COOKING);
        var session = new CookSession();
        session.setId(42L);
        session.setOrderId(10L);
        session.setStatus(CookSession.ST_COOK);
        when(sessions.selectOne(any())).thenReturn(session);
        when(sessions.selectList(any())).thenReturn(List.of(session));

        assertEquals(42L, service.start(10L).id());
        verify(sessions, never()).insert(any(CookSession.class));
        verify(sessions, never()).updateById(any(CookSession.class));
    }

    @Test
    void cannotCheckDishFromAnotherOrder() {
        order(MealOrder.STATUS_COOKING);
        var dish = new MealOrderDish();
        dish.setOrderId(11L);
        when(dishes.selectById(8L)).thenReturn(dish);

        assertThrows(BizException.class, () -> service.dishDone(10L, 8L, true));
        verify(dishes, never()).update(any(), any());
    }
}
