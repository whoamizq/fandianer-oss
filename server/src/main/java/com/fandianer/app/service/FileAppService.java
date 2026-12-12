package com.fandianer.app.service;

import com.fandianer.common.context.FamilyContext;
import com.fandianer.common.exception.BizException;
import com.fandianer.common.result.ResultCode;
import com.fandianer.storage.FileStorage;
import com.fandianer.storage.StorageProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;

/**
 * 图片上传。存储位置由 FileStorage 决定（当前是 MySQL），这里只关心校验与 URL 拼装。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileAppService {

    /** 白名单，别让用户传个 svg 进来当图片用 */
    private static final Map<String, String> EXT_TO_TYPE = Map.of(
            "jpg", "image/jpeg",
            "jpeg", "image/jpeg",
            "png", "image/png",
            "webp", "image/webp"
    );

    private final FileStorage fileStorage;
    private final StorageProperties storageProperties;
    private final FamilyContext familyContext;

    public FileVO upload(MultipartFile file, String bizType) {
        if (file == null || file.isEmpty()) {
            throw new BizException(ResultCode.PARAM_ERROR, "没收到文件");
        }
        if (file.getSize() > storageProperties.getMaxSize()) {
            throw new BizException(ResultCode.PARAM_ERROR, "图片太大了，5MB 以内");
        }

        String ext = resolveExt(file.getOriginalFilename());
        String contentType = EXT_TO_TYPE.get(ext);
        if (contentType == null) {
            throw new BizException(ResultCode.PARAM_ERROR, "只支持 jpg / png / webp");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new BizException(ResultCode.SYSTEM_ERROR, "文件读不出来");
        }

        String sha256 = sha256(bytes);
        String type = StringUtils.hasText(bizType) ? bizType : "dish";

        FileStorage.StoredFile stored = fileStorage.store(
                bytes, contentType, ext, sha256, familyContext.familyId(), type);

        log.info("图片已存: key={}, size={}B, storage={}", stored.key(), stored.size(), fileStorage.type());
        return new FileVO(stored.key(), buildUrl(stored.key()), stored.size());
    }

    /** 存进 dish.cover_url 的相对路径，切存储方案时不变 */
    public String buildUrl(String key) {
        // 放在 /api/open 下：小程序 <image> 发不出自定义请求头，
        // 这个前缀不经过 Sa-Token 拦截器，靠不可猜测的随机 key 保护
        return "/api/open/file/" + key;
    }

    /** 把相对路径补成绝对地址给前端 <image> 用 */
    public String toAbsolute(String url) {
        if (!StringUtils.hasText(url)) {
            return null;
        }
        if (url.startsWith("http://") || url.startsWith("https://")) {
            return url;
        }
        return storageProperties.getPublicBase() + url;
    }

    /** 存库前反过来，把可能的绝对地址压回相对路径 */
    public String toRelative(String url) {
        if (!StringUtils.hasText(url)) {
            return null;
        }
        String base = storageProperties.getPublicBase();
        return url.startsWith(base) ? url.substring(base.length()) : url;
    }

    private String resolveExt(String filename) {
        if (!StringUtils.hasText(filename)) {
            throw new BizException(ResultCode.PARAM_ERROR, "文件名是空的");
        }
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            throw new BizException(ResultCode.PARAM_ERROR, "认不出图片格式");
        }
        return filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private String sha256(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new BizException(ResultCode.SYSTEM_ERROR, "算不出文件指纹");
        }
    }

    public record FileVO(String key, String url, int size) {
    }
}
