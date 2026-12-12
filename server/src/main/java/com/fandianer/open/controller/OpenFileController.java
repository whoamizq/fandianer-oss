package com.fandianer.open.controller;

import com.fandianer.storage.FileStorage;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

/**
 * 公开读文件。
 * <p>
 * 为什么不放 /api/app 下：小程序 &lt;image src&gt; 发不出 Sa-Token 请求头，
 * 放进需要登录的命名空间里图片会一律 403。
 * 保护手段是随机 key（22 位 base62），不是登录态。
 */
@Tag(name = "公开-文件")
@RestController
@RequestMapping("/api/open/file")
@RequiredArgsConstructor
public class OpenFileController {

    private final FileStorage fileStorage;

    @Operation(summary = "读取图片")
    @GetMapping("/{key}")
    public ResponseEntity<byte[]> get(@PathVariable String key) {
        FileStorage.Meta meta = fileStorage.meta(key);
        byte[] data = fileStorage.load(key);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(meta.contentType()))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic())
                .body(data);
    }
}
