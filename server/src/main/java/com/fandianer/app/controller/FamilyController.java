package com.fandianer.app.controller;

import com.fandianer.app.dto.FamilyCreateDTO;
import com.fandianer.app.dto.FamilyJoinDTO;
import com.fandianer.app.dto.FamilyUpdateDTO;
import com.fandianer.app.service.FamilyService;
import com.fandianer.app.vo.FamilyVO;
import com.fandianer.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "小程序-家庭")
@RestController
@RequestMapping("/api/app/family")
@RequiredArgsConstructor
public class FamilyController {

    private final FamilyService familyService;

    @Operation(summary = "创建家庭", description = "返回 inviteCode，供其他成员加入家庭")
    @PostMapping("/create")
    public Result<FamilyVO> create(@RequestBody @Valid FamilyCreateDTO dto) {
        return Result.ok(familyService.create(dto.getName()));
    }

    @Operation(summary = "加入家庭", description = "6 位邀请码，7 天有效")
    @PostMapping("/join")
    public Result<FamilyVO> join(@RequestBody @Valid FamilyJoinDTO dto) {
        return Result.ok(familyService.join(dto.getInviteCode()));
    }

    @Operation(summary = "家庭信息", description = "含成员列表与邀请码状态")
    @GetMapping("/info")
    public Result<FamilyVO> info() {
        return Result.ok(familyService.info());
    }

    @Operation(summary = "改家庭/个人偏好", description = "只改传了值的字段")
    @PostMapping("/update")
    public Result<FamilyVO> update(@RequestBody FamilyUpdateDTO dto) {
        return Result.ok(familyService.update(dto));
    }

    @Operation(summary = "换邀请码", description = "旧码立即失效")
    @PostMapping("/invite")
    public Result<FamilyVO> refreshInvite() {
        return Result.ok(familyService.refreshInvite());
    }
}
