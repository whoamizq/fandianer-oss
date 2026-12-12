-- ============================================================
-- 饭点儿 初始化脚本 · 第二部分：业务表 + 冷启动模板数据
-- 前置：01_schema.sql
-- 说明：family_id = 0 的记录是「系统模板」，不归属任何家庭。
--       模板默认可见，成员可按需复制到家庭菜谱。
-- ============================================================

USE `fandianer`;

SET NAMES utf8mb4;

-- ------------------------------------------------------------
-- 菜品
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `dish` (
    `id`                 BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `family_id`          BIGINT UNSIGNED NOT NULL COMMENT '所属家庭，0 表示系统模板',
    `name`               VARCHAR(50)     NOT NULL,
    `cover_url`          VARCHAR(255)             DEFAULT NULL,
    `lunch_score`        TINYINT         NOT NULL DEFAULT 2 COMMENT '带饭友好度 1差 2良 3优',
    `spicy_level`        TINYINT         NOT NULL DEFAULT 0 COMMENT '辣度 0-3',
    `meat_type`          TINYINT         NOT NULL DEFAULT 2 COMMENT '1纯素 2半荤 3纯荤',
    `veggie_ratio`       TINYINT         NOT NULL DEFAULT 2 COMMENT '蔬菜占比 1低 2中 3高',
    `cooking_method`     TINYINT         NOT NULL DEFAULT 3 COMMENT '1蒸 2煮 3炒 4煎 5炸 6烤 7凉拌 8炖 9焖 10烧 11卤',
    `oil_level`          TINYINT         NOT NULL DEFAULT 2 COMMENT '油量 1少 2中 3多',
    `taste_tags`         VARCHAR(100)             DEFAULT NULL COMMENT '口味标签：下饭/清淡/酸甜/香辣/汤水，逗号分隔',
    `meal_time_mask`     TINYINT         NOT NULL DEFAULT 6 COMMENT '适用时段位标记：1早 2午 4晚 8夜，默认6午+晚',
    `estimate_minutes`   INT             NOT NULL DEFAULT 30 COMMENT '预估耗时（分钟）',
    `avg_prep_seconds`   INT             NOT NULL DEFAULT 0 COMMENT '实测备菜均耗时',
    `avg_cook_seconds`   INT             NOT NULL DEFAULT 0 COMMENT '实测烹饪均耗时',
    `cook_count`         INT             NOT NULL DEFAULT 0 COMMENT '累计做过次数',
    `can_prep_ahead`     TINYINT         NOT NULL DEFAULT 0 COMMENT '可提前一晚做',
    `status`             TINYINT         NOT NULL DEFAULT 1 COMMENT '1正常 2暂停推荐 3归档',
    `create_time`        DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`        DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    `del_flag`           TINYINT         NOT NULL DEFAULT 0,
    PRIMARY KEY (`id`),
    KEY `idx_family_status` (`family_id`, `status`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='菜品';

-- ------------------------------------------------------------
-- 食材
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `ingredient` (
    `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `family_id`    BIGINT UNSIGNED NOT NULL COMMENT '所属家庭，0 表示系统模板',
    `name`         VARCHAR(50)     NOT NULL,
    `unit`         VARCHAR(10)     NOT NULL DEFAULT '克' COMMENT '克/毫升/个/把/勺/适量',
    `category`     TINYINT         NOT NULL DEFAULT 1 COMMENT '1蔬菜 2肉禽蛋 3水产 4豆制品 5调料 6干货米面',
    `always_have`  TINYINT         NOT NULL DEFAULT 0 COMMENT '家里常备，默认不进采购清单',
    `create_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `del_flag`     TINYINT         NOT NULL DEFAULT 0,
    PRIMARY KEY (`id`),
    KEY `idx_family` (`family_id`),
    KEY `idx_family_name` (`family_id`, `name`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='食材';

-- ------------------------------------------------------------
-- 菜品食材
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `dish_ingredient` (
    `id`            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `dish_id`       BIGINT UNSIGNED NOT NULL,
    `ingredient_id` BIGINT UNSIGNED NOT NULL,
    `amount`        DECIMAL(8, 2)   NOT NULL DEFAULT 0 COMMENT '用量，按1人份标注',
    `unit`          VARCHAR(10)     NOT NULL DEFAULT '克' COMMENT '冗余，便于合并判断',
    `is_optional`   TINYINT         NOT NULL DEFAULT 0 COMMENT '是否可选，可选的不计入清单',
    PRIMARY KEY (`id`),
    KEY `idx_dish` (`dish_id`),
    KEY `idx_ingredient` (`ingredient_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='菜品食材';

-- ------------------------------------------------------------
-- 点单（一次点单 = 一餐，可含多道菜）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `meal_order` (
    `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `family_id`    BIGINT UNSIGNED NOT NULL,
    `order_date`   DATE            NOT NULL COMMENT '用餐日期',
    `meal_type`    TINYINT         NOT NULL DEFAULT 1 COMMENT '1午餐 2晚餐 3早餐 4夜宵',
    `round`        TINYINT         NOT NULL DEFAULT 1 COMMENT '同一天同一餐的第几顿，1 是第一次',
    `dish_count`   TINYINT         NOT NULL DEFAULT 1 COMMENT '菜品数 1-3，冗余',
    `servings`     TINYINT         NOT NULL DEFAULT 2 COMMENT '本单份数（1 份 = 1 人份），采购量 = 用量 × 份数',
    `cost_amount`  DECIMAL(10, 2)  NOT NULL DEFAULT 0.00 COMMENT '这一餐花的钱（元），打卡时填，0 表示没记',
    `order_by`     BIGINT UNSIGNED NOT NULL COMMENT '点单人 member_id',
    `source`       TINYINT         NOT NULL DEFAULT 1 COMMENT '1手动选 2随机 3老规矩',
    `note`         VARCHAR(200)             DEFAULT NULL COMMENT '留言',
    `status`       TINYINT         NOT NULL DEFAULT 0 COMMENT '0待接单 1已接单 2制作中 3已完成 4已取消 5部分换菜',
    `create_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    `del_flag`     TINYINT         NOT NULL DEFAULT 0,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_family_date_meal_round` (`family_id`, `order_date`, `meal_type`, `round`),
    KEY `idx_family_date` (`family_id`, `order_date`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='点单';

-- ------------------------------------------------------------
-- 点单明细
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `meal_order_dish` (
    `id`               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `order_id`         BIGINT UNSIGNED NOT NULL,
    `dish_id`          BIGINT UNSIGNED NOT NULL,
    `sort_no`          TINYINT         NOT NULL DEFAULT 1 COMMENT '展示顺序',
    `is_replaced`      TINYINT         NOT NULL DEFAULT 0 COMMENT '被换掉的菜保留痕迹，不物理删',
    `rating`           TINYINT         NOT NULL DEFAULT 0 COMMENT '1-5星，0未评',
    `rating_note`      VARCHAR(100)             DEFAULT NULL,
    `create_time`      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_order` (`order_id`),
    KEY `idx_dish` (`dish_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='点单明细';

-- ------------------------------------------------------------
-- 采购清单项
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `shopping_item` (
    `id`            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `family_id`     BIGINT UNSIGNED NOT NULL,
    `week_start`    DATE            NOT NULL COMMENT '所属周（周一）',
    `ingredient_id` BIGINT UNSIGNED NOT NULL,
    `need_amount`   DECIMAL(8, 2)   NOT NULL DEFAULT 0 COMMENT '同单位合并后总量',
    `unit`          VARCHAR(10)     NOT NULL DEFAULT '克',
    `source_desc`   VARCHAR(200)             DEFAULT NULL COMMENT '来源菜品说明',
    `check_status`  TINYINT         NOT NULL DEFAULT 0 COMMENT '0未买 1已买 2家里已有',
    `checked_by`    BIGINT UNSIGNED          DEFAULT NULL,
    `checked_time`  DATETIME                 DEFAULT NULL,
    `version`       INT             NOT NULL DEFAULT 0 COMMENT '乐观锁，前端提交时带上',
    `create_time`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    `del_flag`      TINYINT         NOT NULL DEFAULT 0,
    PRIMARY KEY (`id`),
    KEY `idx_family_week` (`family_id`, `week_start`),
    KEY `idx_family_week_ing` (`family_id`, `week_start`, `ingredient_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='采购清单项';

-- ------------------------------------------------------------
-- 做饭会话（一道菜一个会话）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `cook_session` (
    `id`              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `family_id`       BIGINT UNSIGNED NOT NULL,
    `order_id`        BIGINT UNSIGNED NOT NULL COMMENT '冗余，便于按订单查',
    `order_dish_id`   BIGINT UNSIGNED NOT NULL COMMENT '一餐多菜时，每道菜各一个会话',
    `dish_id`         BIGINT UNSIGNED NOT NULL,
    `status`          TINYINT         NOT NULL DEFAULT 0 COMMENT '0待开始 1备菜 2烹饪 3收尾 4完成 5异常结束',
    `start_time`      DATETIME                 DEFAULT NULL,
    `end_time`        DATETIME                 DEFAULT NULL,
    `total_seconds`   INT             NOT NULL DEFAULT 0 COMMENT '总耗时，扣暂停',
    `pause_seconds`   INT             NOT NULL DEFAULT 0 COMMENT '累计暂停',
    `is_abnormal`     TINYINT         NOT NULL DEFAULT 0,
    `is_manual`       TINYINT         NOT NULL DEFAULT 0 COMMENT '手动补录，不计入均值',
    `create_by`       BIGINT UNSIGNED          DEFAULT NULL,
    `create_time`     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_order_dish` (`order_dish_id`),
    KEY `idx_family_time` (`family_id`, `start_time`),
    KEY `idx_order` (`order_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='做饭会话';

-- ------------------------------------------------------------
-- 阶段明细
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `cook_stage` (
    `id`               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `session_id`       BIGINT UNSIGNED NOT NULL,
    `stage_type`       TINYINT         NOT NULL COMMENT '1备菜 2烹饪 3收尾',
    `start_time`       DATETIME                 DEFAULT NULL,
    `end_time`         DATETIME                 DEFAULT NULL,
    `duration_seconds` INT             NOT NULL DEFAULT 0 COMMENT '扣除暂停',
    `pause_seconds`    INT             NOT NULL DEFAULT 0,
    PRIMARY KEY (`id`),
    KEY `idx_session` (`session_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='做饭阶段明细';

-- ------------------------------------------------------------
-- 日聚合（定时任务写入，不实时 SUM）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `daily_summary` (
    `id`            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `family_id`     BIGINT UNSIGNED NOT NULL,
    `stat_date`     DATE            NOT NULL,
    `total_seconds` INT             NOT NULL DEFAULT 0,
    `dish_count`    INT             NOT NULL DEFAULT 0,
    `veggie_level`  TINYINT         NOT NULL DEFAULT 0 COMMENT '当日蔬菜等级均值',
    `fried_count`   INT             NOT NULL DEFAULT 0,
    `streak_days`   INT             NOT NULL DEFAULT 0 COMMENT '截至当日连续天数',
    `create_time`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_family_date` (`family_id`, `stat_date`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='日聚合';

-- ------------------------------------------------------------
-- 随机点菜日志（负反馈来源，也是 v2 口味洞察的训练数据）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `random_pick_log` (
    `id`              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `family_id`       BIGINT UNSIGNED NOT NULL,
    `member_id`       BIGINT UNSIGNED NOT NULL COMMENT '抽的人',
    `pick_date`       DATE            NOT NULL,
    `meal_type`       TINYINT         NOT NULL,
    `dish_id`         BIGINT UNSIGNED NOT NULL,
    `is_accepted`     TINYINT         NOT NULL DEFAULT 0 COMMENT '0被换掉 1采纳',
    `candidate_count` INT             NOT NULL DEFAULT 0 COMMENT '候选池大小',
    `top_weights`     VARCHAR(300)             DEFAULT NULL COMMENT '前5名 dishId:权重 快照',
    `is_offline`      TINYINT         NOT NULL DEFAULT 0 COMMENT '离线本地抽取',
    `create_time`     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_family_member_date` (`family_id`, `member_id`, `pick_date`),
    KEY `idx_dish_date` (`dish_id`, `pick_date`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='随机点菜日志';

-- ------------------------------------------------------------
-- AI 结果缓存
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `ai_insight` (
    `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `family_id`    BIGINT UNSIGNED NOT NULL,
    `insight_type` TINYINT         NOT NULL COMMENT '1周报 2口味洞察 3推荐理由',
    `period_key`   VARCHAR(20)     NOT NULL COMMENT '如 2026-W49',
    `content`      TEXT,
    `create_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_family_type_period` (`family_id`, `insight_type`, `period_key`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='AI 结果缓存';


-- ============================================================
-- 冷启动模板数据（family_id = 0）
-- 单位统一按「1 人份」标注，实际用量按 default_servings 换算
-- ============================================================

-- ------------------------------------------------------------
-- 模板食材
-- ------------------------------------------------------------
INSERT INTO `ingredient` (`id`, `family_id`, `name`, `unit`, `category`, `always_have`) VALUES
(1,  0, '番茄',     '克',   1, 0),
(2,  0, '土豆',     '个',   1, 0),
(3,  0, '青椒',     '个',   1, 0),
(4,  0, '西兰花',   '克',   1, 0),
(5,  0, '四季豆',   '克',   1, 0),
(6,  0, '包菜',     '个',   1, 0),
(7,  0, '蒜苔',     '克',   1, 0),
(8,  0, '冬瓜',     '克',   1, 0),
(9,  0, '茄子',     '个',   1, 0),
(10, 0, '大蒜',     '克',   1, 0),
(11, 0, '姜',       '克',   1, 0),
(12, 0, '小葱',     '把',   1, 0),
(13, 0, '香菇',     '克',   1, 0),
(14, 0, '鸡蛋',     '个',   2, 0),
(15, 0, '猪里脊',   '克',   2, 0),
(16, 0, '牛腩',     '克',   2, 0),
(17, 0, '五花肉',   '克',   2, 0),
(18, 0, '鸡翅中',   '个',   2, 0),
(19, 0, '鸡腿',     '个',   2, 0),
(20, 0, '排骨',     '克',   2, 0),
(21, 0, '鸡胸肉',   '克',   2, 0),
(22, 0, '鲈鱼',     '个',   3, 0),
(23, 0, '豆腐',     '克',   4, 0),
(24, 0, '生抽',     '勺',   5, 1),
(25, 0, '老抽',     '勺',   5, 1),
(26, 0, '蚝油',     '勺',   5, 1),
(27, 0, '料酒',     '勺',   5, 1),
(28, 0, '白糖',     '勺',   5, 1),
(29, 0, '盐',       '适量', 5, 1),
(30, 0, '淀粉',     '勺',   5, 1),
(31, 0, '咖喱块',   '个',   5, 0),
(32, 0, '可乐',     '毫升', 5, 0),
(33, 0, '醋',       '勺',   5, 1),
(34, 0, '干辣椒',   '个',   5, 0),
(35, 0, '花椒',     '适量', 5, 1),
(36, 0, '豆瓣酱',   '勺',   5, 0),
(37, 0, '食用油',   '毫升', 5, 1),
(38, 0, '大米',     '克',   6, 0);

-- ------------------------------------------------------------
-- 模板菜品（20 道）
-- meal_time_mask：1早 2午 4晚 8夜
-- ------------------------------------------------------------
INSERT INTO `dish` (`id`, `family_id`, `name`, `lunch_score`, `spicy_level`, `meat_type`, `veggie_ratio`,
                    `cooking_method`, `oil_level`, `taste_tags`, `meal_time_mask`, `estimate_minutes`,
                    `can_prep_ahead`, `status`) VALUES
(1,  0, '番茄炒蛋',   3, 0, 2, 2, 3,  2, '下饭',      7,  20, 0, 1),
(2,  0, '土豆炖牛肉', 3, 0, 3, 2, 8,  2, '下饭',      6,  50, 1, 1),
(3,  0, '可乐鸡翅',   3, 0, 3, 1, 9,  2, '酸甜,下饭', 6,  30, 0, 1),
(4,  0, '青椒肉丝',   2, 1, 2, 2, 3,  2, '下饭,香辣', 6,  25, 0, 1),
(5,  0, '红烧肉',     3, 0, 3, 1, 8,  3, '下饭',      6,  70, 1, 1),
(6,  0, '麻婆豆腐',   3, 2, 2, 1, 10, 3, '下饭,香辣', 6,  20, 0, 1),
(7,  0, '香菇滑鸡',   3, 0, 3, 2, 1,  1, '清淡',      6,  35, 0, 1),
(8,  0, '咖喱鸡块',   3, 1, 2, 2, 8,  2, '下饭',      6,  40, 0, 1),
(9,  0, '蒜蓉西兰花', 1, 0, 1, 3, 3,  1, '清淡',      6,  15, 0, 1),
(10, 0, '干煸四季豆', 2, 2, 1, 3, 3,  3, '香辣,下饭', 6,  20, 0, 1),
(11, 0, '醋溜土豆丝', 2, 1, 1, 3, 3,  2, '酸甜,下饭', 6,  18, 0, 1),
(12, 0, '肉沫茄子',   2, 1, 2, 2, 10, 3, '下饭',      6,  30, 0, 1),
(13, 0, '清蒸鲈鱼',   1, 0, 3, 1, 1,  1, '清淡',      4,  25, 0, 1),
(14, 0, '糖醋排骨',   3, 0, 3, 1, 10, 2, '酸甜',      6,  45, 1, 1),
(15, 0, '手撕包菜',   1, 1, 1, 3, 3,  2, '下饭,香辣', 6,  15, 0, 1),
(16, 0, '番茄牛腩',   3, 0, 3, 2, 8,  2, '汤水,下饭', 6,  80, 1, 1),
(17, 0, '卤鸡腿',     3, 0, 3, 1, 11, 1, '下饭',      6,  40, 1, 1),
(18, 0, '冬瓜排骨汤', 3, 0, 2, 3, 2,  1, '汤水,清淡', 6,  60, 0, 1),
(19, 0, '蒜苔炒肉',   2, 1, 2, 3, 3,  2, '下饭',      6,  22, 0, 1),
(20, 0, '蛋炒饭',     2, 0, 2, 1, 3,  2, '下饭',      7,  12, 0, 1);

-- ------------------------------------------------------------
-- 模板菜品食材（1 人份）
-- ------------------------------------------------------------
INSERT INTO `dish_ingredient` (`dish_id`, `ingredient_id`, `amount`, `unit`, `is_optional`) VALUES
-- 1 番茄炒蛋
(1, 1, 200, '克', 0), (1, 14, 2, '个', 0), (1, 28, 1, '勺', 0), (1, 29, 0, '适量', 0), (1, 37, 10, '毫升', 0),
-- 2 土豆炖牛肉
(2, 16, 300, '克', 0), (2, 2, 2, '个', 0), (2, 11, 10, '克', 0), (2, 24, 2, '勺', 0), (2, 25, 1, '勺', 0), (2, 27, 1, '勺', 0),
-- 3 可乐鸡翅
(3, 18, 8, '个', 0), (3, 32, 200, '毫升', 0), (3, 24, 1, '勺', 0), (3, 11, 10, '克', 0),
-- 4 青椒肉丝
(4, 15, 200, '克', 0), (4, 3, 2, '个', 0), (4, 24, 1, '勺', 0), (4, 30, 1, '勺', 0),
-- 5 红烧肉
(5, 17, 400, '克', 0), (5, 28, 2, '勺', 0), (5, 24, 2, '勺', 0), (5, 25, 1, '勺', 0), (5, 11, 10, '克', 0),
-- 6 麻婆豆腐
(6, 23, 300, '克', 0), (6, 36, 1, '勺', 0), (6, 35, 0, '适量', 0), (6, 12, 1, '把', 0), (6, 37, 15, '毫升', 0),
-- 7 香菇滑鸡
(7, 19, 2, '个', 0), (7, 13, 100, '克', 0), (7, 24, 1, '勺', 0), (7, 30, 1, '勺', 0), (7, 11, 10, '克', 0),
-- 8 咖喱鸡块
(8, 21, 250, '克', 0), (8, 2, 1, '个', 0), (8, 31, 2, '个', 0), (8, 10, 15, '克', 0),
-- 9 蒜蓉西兰花
(9, 4, 300, '克', 0), (9, 10, 20, '克', 0), (9, 37, 10, '毫升', 0), (9, 29, 0, '适量', 0),
-- 10 干煸四季豆
(10, 5, 300, '克', 0), (10, 34, 5, '个', 0), (10, 35, 0, '适量', 0), (10, 10, 10, '克', 0),
-- 11 醋溜土豆丝
(11, 2, 2, '个', 0), (11, 33, 2, '勺', 0), (11, 34, 2, '个', 0), (11, 10, 10, '克', 0),
-- 12 肉沫茄子
(12, 9, 2, '个', 0), (12, 15, 100, '克', 0), (12, 36, 1, '勺', 0), (12, 10, 10, '克', 0),
-- 13 清蒸鲈鱼
(13, 22, 1, '个', 0), (13, 11, 10, '克', 0), (13, 12, 1, '把', 0), (13, 24, 2, '勺', 0),
-- 14 糖醋排骨
(14, 20, 400, '克', 0), (14, 33, 3, '勺', 0), (14, 28, 3, '勺', 0), (14, 24, 1, '勺', 0), (14, 30, 1, '勺', 0),
-- 15 手撕包菜
(15, 6, 1, '个', 0), (15, 34, 3, '个', 0), (15, 10, 10, '克', 0), (15, 33, 1, '勺', 0),
-- 16 番茄牛腩
(16, 16, 300, '克', 0), (16, 1, 300, '克', 0), (16, 11, 10, '克', 0), (16, 27, 1, '勺', 0),
-- 17 卤鸡腿
(17, 19, 3, '个', 0), (17, 24, 3, '勺', 0), (17, 25, 1, '勺', 0), (17, 28, 1, '勺', 0), (17, 11, 10, '克', 0),
-- 18 冬瓜排骨汤
(18, 20, 300, '克', 0), (18, 8, 300, '克', 0), (18, 11, 10, '克', 0), (18, 29, 0, '适量', 0),
-- 19 蒜苔炒肉
(19, 7, 200, '克', 0), (19, 15, 150, '克', 0), (19, 24, 1, '勺', 0), (19, 30, 1, '勺', 0),
-- 20 蛋炒饭
(20, 38, 150, '克', 0), (20, 14, 2, '个', 0), (20, 12, 1, '把', 0), (20, 37, 10, '毫升', 0);
