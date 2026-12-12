package com.fandianer.app.controller;

import com.fandianer.app.service.FileAppService;
import com.fandianer.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@Tag(name = "小程序-文件")
@RestController
@RequestMapping("/api/app/file")
@RequiredArgsConstructor
public class FileController {

    private final FileAppService fileAppService;

    @Operation(summary = "上传图片", description = "返回 key 与 url，url 存进菜品封面即可")
    @PostMapping("/upload")
    public Result<FileAppService.FileVO> upload(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "bizType", required = false) String bizType) {
        return Result.ok(fileAppService.upload(file, bizType));
    }
}
