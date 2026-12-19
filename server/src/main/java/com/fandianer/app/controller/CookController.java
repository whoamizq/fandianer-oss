package com.fandianer.app.controller;

import com.fandianer.app.dto.CookManualDTO;
import com.fandianer.app.service.CookService;
import com.fandianer.app.vo.CookCandidateVO;
import com.fandianer.app.vo.CookSessionVO;
import com.fandianer.common.exception.BizException;
import com.fandianer.common.result.Result;
import com.fandianer.common.result.ResultCode;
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

@Tag(name = "小程序-做饭计时", description = "一顿一条时间线：备菜共享、炒菜连着炒，菜只做清单")
@RestController
@RequestMapping("/api/app/cook")
@RequiredArgsConstructor
public class CookController {

    private final CookService cookService;

    @Operation(summary = "待做的几顿", description = "今天和昨天接了单还没做完的，一单一条")
    @GetMapping("/todo")
    public Result<List<CookSessionVO>> todo() {
        return Result.ok(cookService.todo());
    }

    @Operation(summary = "补录候选", description = "最近几天还没记完成的顿，忘了点结束就在这里补一条")
    @GetMapping("/manual-candidates")
    public Result<List<CookCandidateVO>> manualCandidates(@RequestParam(required = false) Integer days) {
        return Result.ok(cookService.manualCandidates(days == null ? 7 : days));
    }

    @Operation(summary = "这一顿的计时详情",
            description = "传 orderId 或 sessionId 都行；elapsedSeconds 是服务端算的权威值，前端只做插值")
    @GetMapping("/detail")
    public Result<CookSessionVO> detail(@RequestParam(required = false) Long sessionId,
                                        @RequestParam(required = false) Long orderId) {
        if (sessionId != null) {
            return Result.ok(cookService.detail(sessionId));
        }
        if (orderId != null) {
            return Result.ok(cookService.detailByOrder(orderId));
        }
        throw new BizException(ResultCode.PARAM_ERROR, "传 orderId 或 sessionId");
    }

    @Operation(summary = "开始做饭", description = "按订单起表，接单本身不开表；幂等，重复调用不会重置计时")
    @PostMapping("/start")
    public Result<CookSessionVO> start(@RequestBody Map<String, Long> body) {
        return Result.ok(cookService.start(body.get("orderId")));
    }

    @Operation(summary = "勾一道菜好了", description = "纯进度标记：body { orderId, orderDishId, done=false 可撤销勾选 }")
    @PostMapping("/dish-done")
    public Result<CookSessionVO> dishDone(@RequestBody Map<String, Object> body) {
        Long orderId = asLong(body.get("orderId"));
        Long orderDishId = asLong(body.get("orderDishId"));
        Object done = body.get("done");
        boolean flag = done == null || !"false".equals(String.valueOf(done));
        return Result.ok(cookService.dishDone(orderId, orderDishId, flag));
    }

    @Operation(summary = "切阶段", description = "stageType: 1 备菜 2 烹饪 3 收尾 4 完成")
    @PostMapping("/stage")
    public Result<CookSessionVO> stage(@RequestBody Map<String, Long> body) {
        Long stageType = body.get("stageType");
        return Result.ok(cookService.stage(body.get("sessionId"),
                stageType == null ? 2 : stageType.intValue()));
    }

    @Operation(summary = "暂停", description = "body { sessionId, auto=true 表示离开页面自动停的 }")
    @PostMapping("/pause")
    public Result<CookSessionVO> pause(@RequestBody Map<String, Object> body) {
        Long sessionId = asLong(body.get("sessionId"));
        Object auto = body.get("auto");
        return Result.ok(cookService.pause(sessionId, auto != null && "true".equals(String.valueOf(auto))));
    }

    @Operation(summary = "继续")
    @PostMapping("/resume")
    public Result<CookSessionVO> resume(@RequestBody Map<String, Long> body) {
        return Result.ok(cookService.resume(body.get("sessionId")));
    }

    @Operation(summary = "完成", description = "算总时长、给这顿的菜记次数、刷日聚合、同步订单状态")
    @PostMapping("/finish")
    public Result<CookSessionVO> finish(@RequestBody Map<String, Long> body) {
        return Result.ok(cookService.finish(body.get("sessionId")));
    }

    @Operation(summary = "中止", description = "做糊了、不做了")
    @PostMapping("/abort")
    public Result<CookSessionVO> abort(@RequestBody Map<String, Long> body) {
        return Result.ok(cookService.abort(body.get("sessionId")));
    }

    @Operation(summary = "手动补录一顿", description = "忘了点结束的出口，只填总时长，不进均值")
    @PostMapping("/manual")
    public Result<CookSessionVO> manual(@RequestBody @Valid CookManualDTO dto) {
        return Result.ok(cookService.manual(dto));
    }

    private static Long asLong(Object v) {
        if (v instanceof Number n) {
            return n.longValue();
        }
        if (v instanceof String s && !s.isBlank()) {
            try {
                return Long.parseLong(s.trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }
}
