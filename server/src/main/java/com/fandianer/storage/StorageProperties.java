package com.fandianer.storage;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 存储相关配置。application.yml 里：
 * <pre>
 * app:
 *   storage:
 *     type: db          # db | oss（oss 待接入）
 *     public-base: http://127.0.0.1:8080   # 拼图片绝对地址用
 * </pre>
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.storage")
public class StorageProperties {

    /** 存储实现，db 或 oss */
    private String type = "db";

    /** 对外访问前缀，本地是 127.0.0.1:8080，上线换成 https 域名 */
    private String publicBase = "http://127.0.0.1:8080";

    /** 单文件上限（字节），默认 5MB，与 multipart 配置保持一致 */
    private long maxSize = 5L * 1024 * 1024;
}
