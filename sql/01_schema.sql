-- ============================================================
-- 饭点儿 初始化脚本 · 第一部分：账号与家庭
-- 执行顺序：01_schema.sql -> 02_schema_biz.sql
-- ============================================================

CREATE DATABASE IF NOT EXISTS `fandianer`
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_general_ci;

USE `fandianer`;

-- ------------------------------------------------------------
-- 家庭
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `family` (
    `id`                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    `name`                VARCHAR(50)     NOT NULL DEFAULT '我家' COMMENT '家庭名',
    `invite_code`         CHAR(6)                  DEFAULT NULL COMMENT '6位邀请码',
    `invite_expire_time`  DATETIME                 DEFAULT NULL COMMENT '邀请码过期时间',
    `default_servings`    TINYINT         NOT NULL DEFAULT 1 COMMENT '默认份数',
    `spicy_limit`         TINYINT         NOT NULL DEFAULT 3 COMMENT '辣度上限 0-3',
    `avoid_ingredients`   VARCHAR(255)             DEFAULT NULL COMMENT '忌口食材ID，逗号分隔',
    `budget_level`        TINYINT         NOT NULL DEFAULT 2 COMMENT '1低 2中 3高',
    `create_time`         DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`         DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    `del_flag`            TINYINT         NOT NULL DEFAULT 0 COMMENT '0正常 1删除',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_invite_code` (`invite_code`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='家庭';

-- ------------------------------------------------------------
-- 家庭成员
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `family_member` (
    `id`             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `family_id`      BIGINT UNSIGNED          DEFAULT NULL COMMENT '未加入家庭时为 NULL',
    `openid`         VARCHAR(64)     NOT NULL COMMENT '微信 openid',
    `nickname`       VARCHAR(50)              DEFAULT NULL,
    `avatar_url`     VARCHAR(255)             DEFAULT NULL,
    `role`              TINYINT         NOT NULL DEFAULT 3 COMMENT '1点单人 2做饭人 3双角色',
    `notify_enabled`    TINYINT         NOT NULL DEFAULT 1 COMMENT '订阅消息 0关 1开',
    `taste_tags`        VARCHAR(100)             DEFAULT NULL COMMENT '个人偏好口味：下饭/清淡/酸甜/香辣/汤水，逗号分隔',
    `avoid_ingredients` VARCHAR(255)             DEFAULT NULL COMMENT '个人忌口食材ID，逗号分隔，与家庭忌口取并集',
    `spicy_limit`       TINYINT         NOT NULL DEFAULT -1 COMMENT '个人辣度上限，-1表示跟家里一样，0-3为自己能吃到哪',
    `create_time`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    `del_flag`          TINYINT         NOT NULL DEFAULT 0,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_openid` (`openid`),
    KEY `idx_family` (`family_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='家庭成员';

-- 说明：本脚本只包含登录闭环所需的两张表。
-- 菜品、食材、点单、采购清单、做饭计时、日聚合等表见 02_schema_biz.sql。
