package com.fandianer.app.controller;

import com.fandianer.app.service.IngredientService;
import com.fandianer.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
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
}
