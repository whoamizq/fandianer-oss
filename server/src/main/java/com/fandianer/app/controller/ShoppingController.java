package com.fandianer.app.controller;

import com.fandianer.app.dto.ShoppingAddDTO;
import com.fandianer.app.dto.ShoppingCheckDTO;
import com.fandianer.app.service.ShoppingService;
import com.fandianer.app.vo.ShoppingCheckResultVO;
import com.fandianer.app.vo.ShoppingListVO;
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
import java.util.Map;

@Tag(name = "小程序-采购清单")
@RestController
@RequestMapping("/api/app/shopping")
@RequiredArgsConstructor
public class ShoppingController {

    private final ShoppingService shoppingService;

    @Operation(summary = "本周清单", description = "weekStart 传任意一天即可，后端会归到周一")
    @GetMapping("/list")
    public Result<ShoppingListVO> list(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate weekStart) {
        return Result.ok(shoppingService.list(weekStart));
    }

    @Operation(summary = "这一顿要买什么", description = "按订单算用量，勾选状态与本周清单同一条，谁勾都算数")
    @GetMapping("/meal")
    public Result<ShoppingListVO> meal(@RequestParam Long orderId) {
        return Result.ok(shoppingService.meal(orderId));
    }

    @Operation(summary = "勾选", description = "必须带 version；被别人先改了会返回 ok=false 和最新状态")
    @PostMapping("/check")
    public Result<ShoppingCheckResultVO> check(@RequestBody @Valid ShoppingCheckDTO dto) {
        return Result.ok(shoppingService.check(dto));
    }

    @Operation(summary = "手动加一条")
    @PostMapping("/add")
    public Result<Map<String, Long>> add(@RequestBody @Valid ShoppingAddDTO dto) {
        return Result.ok(Map.of("id", shoppingService.addManual(dto)));
    }

    @Operation(summary = "删除手动加的条目")
    @PostMapping("/remove")
    public Result<Void> remove(@RequestBody Map<String, Long> body) {
        shoppingService.removeManual(body.get("id"));
        return Result.ok();
    }

    @Operation(summary = "重算本周清单", description = "正常情况下不用调，数据对不上时的手动兜底")
    @PostMapping("/rebuild")
    public Result<Void> rebuild(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate weekStart) {
        shoppingService.rebuildCurrentWeek(weekStart);
        return Result.ok();
    }
}
