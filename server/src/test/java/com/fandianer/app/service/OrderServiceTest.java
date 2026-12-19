package com.fandianer.app.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fandianer.common.context.FamilyContext;
import com.fandianer.domain.entity.MealOrder;
import com.fandianer.domain.mapper.CookSessionMapper;
import com.fandianer.domain.mapper.FamilyMapper;
import com.fandianer.domain.mapper.MealOrderDishMapper;
import com.fandianer.domain.mapper.MealOrderMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {
    @Mock private MealOrderMapper orders;
    @Mock private MealOrderDishMapper dishes;
    @Mock private CookSessionMapper sessions;
    @Mock private FamilyMapper families;
    @Mock private FamilyContext context;
    @InjectMocks private OrderService service;

    @Test
    void pendingScopesBothDateWindowsToFamilyAndPrioritizesCooking() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), "test"), MealOrder.class);
        when(context.familyId()).thenReturn(17L);
        LocalDate today = LocalDate.now();
        when(orders.selectList(any())).thenAnswer(call -> {
            LambdaQueryWrapper<MealOrder> query = call.getArgument(0);
            String sql = query.getSqlSegment().replace("`", "");
            assertTrue(sql.contains("family_id =") && sql.contains(" AND (status IN") && sql.contains(" OR "), sql);
            var params = query.getParamNameValuePairs().values();
            assertTrue(params.containsAll(List.of(17L, today.minusDays(14), today.minusDays(1))));
            var rows = new ArrayList<MealOrder>();
            for (int status : List.of(0, 1, 5, 2)) {
                var order = new MealOrder();
                order.setId(100L + status);
                order.setFamilyId(17L);
                order.setOrderDate(today);
                order.setStatus(status);
                rows.add(order);
            }
            return rows;
        });

        var result = service.pending();

        assertEquals(List.of(2, 1, 5, 0), result.stream().map(o -> o.status()).toList());
    }
}
