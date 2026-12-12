package com.fandianer.app.controller;

import com.fandianer.app.dto.OrderCreateDTO;
import com.fandianer.app.dto.RateDTO;
import com.fandianer.app.dto.ReplaceDTO;
import com.fandianer.app.service.OrderService;
import com.fandianer.app.vo.OrderVO;
import com.fandianer.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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

@Tag(name = "小程序-点单")
@RestController
@RequestMapping("/api/app/order")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;

    @Operation(summary = "某天的点单", description = "不传 date 取今天")
    @GetMapping("/list")
    public Result<List<OrderVO>> list(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return Result.ok(orderService.listByDate(date));
    }

    @Operation(summary = "待做的单", description = "首页「今天」用，含昨天没做完的残单")
    @GetMapping("/pending")
    public Result<List<OrderVO>> pending() {
        return Result.ok(orderService.pending());
    }

    @Operation(summary = "订单详情")
    @GetMapping("/detail")
    public Result<OrderVO> detail(@RequestParam Long id) {
        return Result.ok(orderService.detail(id));
    }

    @Operation(summary = "提交点单", description = "同餐已存在则当加菜，一餐最多 3 道")
    @PostMapping("/create")
    public Result<Map<String, Long>> create(@RequestBody @Valid OrderCreateDTO dto) {
        return Result.ok(Map.of("id", orderService.create(dto)));
    }

    @Operation(summary = "接单", description = "同时给每道菜建一个待开始的计时会话")
    @PostMapping("/accept")
    public Result<Void> accept(@RequestBody Map<String, Long> body) {
        orderService.accept(body.get("id"));
        return Result.ok();
    }

    @Operation(summary = "加一道菜", description = "已接单或做饭中也能加，会自动补一个待开始的计时会话")
    @PostMapping("/add-dish")
    public Result<Void> addDish(@RequestBody Map<String, Long> body) {
        Long source = body.get("source");
        orderService.appendDish(body.get("orderId"), body.get("dishId"), source == null ? 1 : source.intValue());
        return Result.ok();
    }

    @Operation(summary = "撤销", description = "开火前可撤，撤销后本周清单自动重算")
    @PostMapping("/cancel")
    public Result<Void> cancel(@RequestBody Map<String, Long> body) {
        orderService.cancel(body.get("id"));
        return Result.ok();
    }

    @Operation(summary = "换一道")
    @PostMapping("/replace")
    public Result<Void> replace(@RequestBody @Valid ReplaceDTO dto) {
        orderService.replace(dto);
        return Result.ok();
    }

    @Operation(summary = "改这一单的份数", description = "聚会加人时用，只改这一单，不动家庭默认份数；会自动重算采购清单")
    @PostMapping("/servings")
    public Result<Void> servings(@RequestBody Map<String, Long> body) {
        Long servings = body.get("servings");
        orderService.changeServings(body.get("id"), servings == null ? null : servings.intValue());
        return Result.ok();
    }

    @Operation(summary = "记这一餐花了多少钱", description = "打卡时顺手填，传 0 等于没记；单位元")
    @PostMapping("/cost")
    public Result<Void> cost(@RequestBody Map<String, Object> body) {
        Long id = body.get("id") == null ? null : Long.valueOf(body.get("id").toString());
        java.math.BigDecimal amount = body.get("amount") == null || String.valueOf(body.get("amount")).isBlank()
                ? java.math.BigDecimal.ZERO : new java.math.BigDecimal(String.valueOf(body.get("amount")));
        orderService.setCost(id, amount);
        return Result.ok();
    }

    @Operation(summary = "给一道菜评分")
    @PostMapping("/rate")
    public Result<Void> rate(@RequestBody @Valid RateDTO dto) {
        orderService.rate(dto);
        return Result.ok();
    }
}
