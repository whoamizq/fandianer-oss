-- ============================================================
-- 饭点儿 初始化脚本 · 第三部分：文件存储
-- 前置：01_schema.sql
-- 说明：首期图片直接存 MySQL，后续可切对象存储，业务代码不用改。
-- ============================================================

USE `fandianer`;

-- ------------------------------------------------------------
-- 文件二进制（首期存储方案：DB）
-- 用 LONGBLOB 而不是 LONGTEXT 存 base64：省三分之一体积，也没有编解码损耗
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `file_blob` (
    `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `public_key`   VARCHAR(32)     NOT NULL COMMENT '对外暴露的随机 key，避免按 id 遍历',
    `family_id`    BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '所属家庭',
    `biz_type`     VARCHAR(20)     NOT NULL DEFAULT 'dish' COMMENT '业务类型 dish/avatar',
    `content_type` VARCHAR(50)     NOT NULL COMMENT 'image/jpeg 等',
    `ext`          VARCHAR(10)     NOT NULL COMMENT 'jpg/png/webp',
    `size`         INT             NOT NULL COMMENT '字节数',
    `sha256`       CHAR(64)        NOT NULL COMMENT '内容指纹，同家庭内去重',
    `data`         LONGBLOB        NOT NULL COMMENT '图片二进制',
    `create_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_public_key` (`public_key`),
    UNIQUE KEY `uk_family_sha` (`family_id`, `sha256`),
    KEY `idx_family_biz` (`family_id`, `biz_type`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='文件二进制存储';

-- 注意：MySQL 8 默认 max_allowed_packet 是 64MB，
-- 单张图限制在 5MB（见 application.yml 的 multipart 配置），不会撞到上限。
-- 若改大限制，记得同步调大 max_allowed_packet。
