package com.fandianer.app.controller;

import com.fandianer.app.dto.RandomPickDTO;
import com.fandianer.app.service.RandomService;
import com.fandianer.app.vo.RandomPickVO;
import com.fandianer.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Tag(name = "小程序-随机点菜")
@RestController
@RequestMapping("/api/app/random")
@RequiredArgsConstructor
public class RandomController {

    private final RandomService randomService;

    @Operation(summary = "随机一道", description = "换满 5 次后返回 exhausted=true，不再出牌")
    @PostMapping("/pick")
    public Result<RandomPickVO> pick(@RequestBody(required = false) RandomPickDTO dto) {
        return Result.ok(randomService.pick(dto == null ? new RandomPickDTO() : dto));
    }

    @Operation(summary = "换一个", description = "返回还能换几次")
    @PostMapping("/reject")
    public Result<Map<String, Integer>> reject(@RequestBody Map<String, Long> body) {
        return Result.ok(Map.of("remaining", randomService.reject(body.get("pickId"))));
    }

    @Operation(summary = "就它了", description = "生成或追加订单明细，返回订单 id")
    @PostMapping("/accept")
    public Result<Map<String, Long>> accept(@RequestBody Map<String, Object> body) {
        Long pickId = body.get("pickId") == null ? null : Long.valueOf(body.get("pickId").toString());
        LocalDate orderDate = body.get("orderDate") == null || String.valueOf(body.get("orderDate")).isBlank()
                ? null : LocalDate.parse(body.get("orderDate").toString());
        Integer mealType = body.get("mealType") == null ? null
                : Integer.valueOf(body.get("mealType").toString());
        Integer servings = body.get("servings") == null ? null
                : Integer.valueOf(body.get("servings").toString());
        return Result.ok(Map.of("orderId", randomService.accept(pickId, orderDate, mealType, servings)));
    }

    @Operation(summary = "老规矩", description = "该时段常吃 Top3")
    @GetMapping("/habits")
    public Result<List<RandomPickVO.Habit>> habits(@RequestParam(required = false) Integer mealType) {
        return Result.ok(randomService.habits(mealType));
    }
}
