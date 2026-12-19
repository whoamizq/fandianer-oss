package com.fandianer.app.controller;

import com.fandianer.app.dto.DishSaveDTO;
import com.fandianer.app.service.DishService;
import com.fandianer.app.vo.DishItemVO;
import com.fandianer.app.vo.DishVO;
import com.fandianer.app.vo.TemplateImportVO;
import com.fandianer.common.result.PageResult;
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
import java.util.Map;

@Tag(name = "小程序-菜谱")
@RestController
@RequestMapping("/api/app/dish")
@RequiredArgsConstructor
public class DishController {

    private final DishService dishService;

    @Operation(summary = "菜谱列表", description = "scope 取 1 查询家庭菜谱，取 2 查询公用模板，默认同时查询。默认排除归档，status=3 仅查询归档。")
    @GetMapping("/list")
    public Result<PageResult<DishItemVO>> list(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) Integer scope) {
        return Result.ok(dishService.list(pageNum, pageSize, keyword, status, scope));
    }

    @Operation(summary = "导入公用菜谱", description = "家庭已有未归档的同名菜谱时返回其 ID 和 created=false")
    @PostMapping("/import")
    public Result<TemplateImportVO> importDish(@RequestBody Map<String, Long> body) {
        return Result.ok(dishService.importTemplate(body.get("id")));
    }

    @Operation(summary = "不想看到某道公用菜（只影响自己家）")
    @PostMapping("/hide")
    public Result<Void> hide(@RequestBody Map<String, Long> body) {
        dishService.hideTemplate(body.get("id"));
        return Result.ok();
    }

    @Operation(summary = "把隐藏的公用菜全部恢复")
    @PostMapping("/show-all")
    public Result<Map<String, Integer>> showAll() {
        return Result.ok(Map.of("restored", dishService.showAllTemplates()));
    }

    @Operation(summary = "被隐藏的公用菜数量")
    @GetMapping("/hidden-count")
    public Result<Map<String, Integer>> hiddenCount() {
        return Result.ok(Map.of("count", dishService.hiddenCount()));
    }

    @Operation(summary = "菜谱详情")
    @GetMapping("/detail")
    public Result<DishVO> detail(@RequestParam Long id) {
        return Result.ok(dishService.detail(id));
    }

    @Operation(summary = "新增或编辑菜谱", description = "id 为空是新增；改系统模板会复制成本家庭自己的菜")
    @PostMapping("/save")
    public Result<Map<String, Long>> save(@RequestBody @Valid DishSaveDTO dto) {
        return Result.ok(Map.of("id", dishService.save(dto)));
    }

    @Operation(summary = "改推荐状态", description = "1正常 2暂停推荐 3归档")
    @PostMapping("/status")
    public Result<Void> status(@RequestBody Map<String, Long> body) {
        dishService.updateStatus(body.get("id"), body.get("status") == null ? null : body.get("status").intValue());
        return Result.ok();
    }

    @Operation(summary = "今日推荐", description = "规则版：带饭友好度加分，近期做过的重罚；exclude 传已经看过的 id，用来换一批")
    @GetMapping("/recommend")
    public Result<List<DishItemVO>> recommend(
            @RequestParam(defaultValue = "3") int limit,
            @RequestParam(required = false) Integer mealType,
            @RequestParam(required = false) String exclude) {
        return Result.ok(dishService.recommend(limit, mealType, exclude));
    }
}
