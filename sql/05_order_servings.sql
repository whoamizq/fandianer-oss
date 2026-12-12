-- ============================================================
-- 05 订单份数（聚会备餐）
--
-- 菜谱用量按「1 人份」标注，采购量 = 用量 × 份数。
-- 以前份数只存在 family.default_servings（全家一个值，默认 2）。
-- 单笔订单可覆盖家庭默认份数，不修改家庭配置。
--
-- 本脚本幂等：列已存在则跳过，可以反复执行。
-- ============================================================

USE fandianer;

SET @col_exists := (SELECT COUNT(*)
                    FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE()
                      AND TABLE_NAME = 'meal_order'
                      AND COLUMN_NAME = 'servings');

SET @ddl := IF(@col_exists = 0,
        'ALTER TABLE `meal_order`
            ADD COLUMN `servings` TINYINT NOT NULL DEFAULT 2
                COMMENT ''本单份数（1 份 = 1 人份）；采购量 = 菜谱用量 × 份数'' AFTER `dish_count`',
        'SELECT ''meal_order.servings 已存在，跳过'' AS result');

PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 核对：应看到 servings 列，默认值 2
SELECT COLUMN_NAME, COLUMN_TYPE, COLUMN_DEFAULT, COLUMN_COMMENT
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'meal_order'
  AND COLUMN_NAME = 'servings';
