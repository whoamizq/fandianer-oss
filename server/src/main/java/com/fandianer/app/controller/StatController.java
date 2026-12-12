package com.fandianer.app.controller;

import com.fandianer.app.service.StatService;
import com.fandianer.app.vo.StatDailyVO;
import com.fandianer.app.vo.StatWeeklyVO;
import com.fandianer.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@Tag(name = "小程序-统计")
@RestController
@RequestMapping("/api/app/stat")
@RequiredArgsConstructor
public class StatController {

    private final StatService statService;

    @Operation(summary = "某天的记录", description = "不传 date 取今天；没做饭时 hasCook=false，不报错")
    @GetMapping("/daily")
    public Result<StatDailyVO> daily(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return Result.ok(statService.daily(date));
    }

    @Operation(summary = "周报", description = "weekStart 传任意一天即可，后端归到周一；含三句话和一周打卡点")
    @GetMapping("/weekly")
    public Result<StatWeeklyVO> weekly(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate weekStart) {
        return Result.ok(statService.weekly(weekStart));
    }
}
