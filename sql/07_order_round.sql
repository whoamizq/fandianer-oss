-- ============================================================
-- 07 同一天同一餐可以吃第二顿
--
-- 原来唯一键是 (family_id, order_date, meal_type)，一天一餐只能有一单，
-- 结果「晚饭吃完了想再加个菜」会被拦成「这一餐已经接了」，只能改库。
--
-- 现在加 round：1 是第一次，2 是第二顿。唯一键带上 round，
-- 已完成的单不再拦新单，而是自动开下一轮。
--
-- 本脚本幂等：列/索引已存在则跳过。
-- ============================================================

USE fandianer;

-- 1. 加 round 列
SET @col_exists := (SELECT COUNT(*)
                    FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE()
                      AND TABLE_NAME = 'meal_order'
                      AND COLUMN_NAME = 'round');

SET @ddl := IF(@col_exists = 0,
        'ALTER TABLE `meal_order`
            ADD COLUMN `round` TINYINT NOT NULL DEFAULT 1
                COMMENT ''同一天同一餐的第几顿，1 是第一次'' AFTER `meal_type`',
        'SELECT ''meal_order.round 已存在，跳过'' AS result');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 2. 换唯一键：老的只到 meal_type，新的带上 round
SET @idx_exists := (SELECT COUNT(*)
                    FROM information_schema.STATISTICS
                    WHERE TABLE_SCHEMA = DATABASE()
                      AND TABLE_NAME = 'meal_order'
                      AND INDEX_NAME = 'uk_family_date_meal_round');

SET @ddl2 := IF(@idx_exists = 0,
        'ALTER TABLE `meal_order`
            DROP INDEX `uk_family_date_meal`,
            ADD UNIQUE KEY `uk_family_date_meal_round` (`family_id`, `order_date`, `meal_type`, `round`)',
        'SELECT ''唯一键已是带 round 版本，跳过'' AS result');
PREPARE stmt2 FROM @ddl2;
EXECUTE stmt2;
DEALLOCATE PREPARE stmt2;

-- 核对
SELECT COLUMN_NAME, COLUMN_TYPE, COLUMN_DEFAULT FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'meal_order' AND COLUMN_NAME = 'round';

SELECT INDEX_NAME, GROUP_CONCAT(COLUMN_NAME ORDER BY SEQ_IN_INDEX) AS cols
FROM information_schema.STATISTICS
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'meal_order' AND NON_UNIQUE = 0
GROUP BY INDEX_NAME;
