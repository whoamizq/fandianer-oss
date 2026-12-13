package com.fandianer.app.controller;

import com.fandianer.app.dto.IngredientCreateDTO;
import com.fandianer.app.service.IngredientService;
import com.fandianer.app.vo.IngredientCreateVO;
import com.fandianer.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "小程序-食材")
@RestController
@RequestMapping("/api/app/ingredient")
@RequiredArgsConstructor
public class IngredientController {

    private final IngredientService ingredientService;

    @Operation(summary = "食材列表")
    @GetMapping("/list")
    public Result<List<IngredientService.IngredientVO>> list(
            @RequestParam(required = false) String keyword) {
        return Result.ok(ingredientService.list(keyword));
    }

    @Operation(summary = "新增食材", description = "按名称复用已有食材，share=false 时新建食材仅当前家庭可见")
    @PostMapping("/create")
    public Result<IngredientCreateVO> create(@RequestBody @Valid IngredientCreateDTO dto) {
        return Result.ok(ingredientService.create(dto));
    }
}
