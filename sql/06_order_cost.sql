-- ============================================================
-- 06 每餐花费（记账）
--
-- 打卡时顺手填一句「这顿花了多少」，落到订单上。
-- 按订单记录总额，不拆分到食材或菜品。
--
-- 本脚本幂等：列已存在则跳过。
-- ============================================================

USE fandianer;

SET @col_exists := (SELECT COUNT(*)
                    FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE()
                      AND TABLE_NAME = 'meal_order'
                      AND COLUMN_NAME = 'cost_amount');

SET @ddl := IF(@col_exists = 0,
        'ALTER TABLE `meal_order`
            ADD COLUMN `cost_amount` DECIMAL(10, 2) NOT NULL DEFAULT 0.00
                COMMENT ''这一餐花的钱（元），打卡时填，0 表示没记'' AFTER `servings`',
        'SELECT ''meal_order.cost_amount 已存在，跳过'' AS result');

PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SELECT COLUMN_NAME, COLUMN_TYPE, COLUMN_DEFAULT, COLUMN_COMMENT
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'meal_order'
  AND COLUMN_NAME = 'cost_amount';
