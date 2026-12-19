-- 每笔订单保留一条计时会话。先备份并停止写入，出现错误立即停止。
-- MySQL 8.0.16+，仅在 01 至 09 完成后执行一次。回滚须还原备份。
USE fandianer;
SET NAMES utf8mb4;

-- 禁止合并正在计时或仅部分菜品已结束的订单，避免丢失暂停和阶段状态。
CREATE TEMPORARY TABLE tmp_cook_precheck (
    unresolved_orders BIGINT NOT NULL,
    CONSTRAINT finish_orders_before_migration CHECK (unresolved_orders = 0)
);
INSERT INTO tmp_cook_precheck
SELECT COUNT(*) FROM (
    SELECT order_id FROM cook_session GROUP BY order_id
    HAVING SUM(status IN (1, 2, 3)) > 0 OR (MIN(status) = 0 AND MAX(status) > 0)
) unresolved;
DROP TEMPORARY TABLE tmp_cook_precheck;

ALTER TABLE meal_order_dish
    ADD COLUMN done_time DATETIME NULL COMMENT '这道菜炒好的时刻（顿级计时下的进度标记）'
        AFTER rating_note;

-- ----------------------------------------------------------------------------
-- ② 放掉「一菜一会话」的唯一约束，允许 order_dish_id / dish_id 为空
-- ----------------------------------------------------------------------------
ALTER TABLE cook_session DROP INDEX uk_order_dish;

ALTER TABLE cook_session
    MODIFY COLUMN order_dish_id BIGINT UNSIGNED NULL
        COMMENT '旧模型字段：一菜一会话时用，顿级后不再写入',
    MODIFY COLUMN dish_id BIGINT UNSIGNED NULL
        COMMENT '旧模型字段：同上，顿级后不再写入';

-- ----------------------------------------------------------------------------
-- 历史总时长沿用各菜耗时之和，新会话直接按整餐计时。
START TRANSACTION;
UPDATE meal_order_dish od JOIN cook_session cs ON cs.order_dish_id = od.id
SET od.done_time = cs.end_time WHERE cs.status = 4;

DROP TEMPORARY TABLE IF EXISTS tmp_cook_merge;
CREATE TEMPORARY TABLE tmp_cook_merge AS
SELECT order_id,
       MIN(id)                                              AS keep_id,
       COUNT(*)                                             AS parts,
       MIN(start_time)                                      AS start_time,
       MAX(end_time)                                        AS end_time,
       SUM(total_seconds)                                   AS total_sum,
       SUM(pause_seconds)                                   AS pause_sum,
       MAX(is_manual)                                       AS is_manual,
       MAX(is_abnormal)                                     AS is_abnormal,
       SUM(CASE WHEN status IN (0, 1, 2, 3) THEN 1 ELSE 0 END) AS open_cnt,
       MAX(CASE WHEN status IN (0, 1, 2, 3) THEN status END)   AS max_open_status,
       SUM(CASE WHEN status = 4 THEN 1 ELSE 0 END)             AS done_cnt
FROM cook_session
GROUP BY order_id;

UPDATE cook_session s
    JOIN tmp_cook_merge t ON s.id = t.keep_id
SET s.order_dish_id = NULL,
    s.dish_id       = NULL,
    s.start_time    = t.start_time,
    s.end_time      = t.end_time,
    s.total_seconds = IFNULL(t.total_sum, 0),
    s.pause_seconds = IFNULL(t.pause_sum, 0),
    s.is_manual     = IFNULL(t.is_manual, 0),
    s.status        = CASE
                          WHEN t.open_cnt > 0 THEN t.max_open_status
                          WHEN t.done_cnt > 0 THEN 4
                          ELSE 5
                      END,
    s.is_abnormal   = CASE
                          WHEN t.open_cnt > 0 THEN 0
                          WHEN t.done_cnt = 0 THEN 1
                          ELSE IFNULL(t.is_abnormal, 0)
                      END;

-- 被并掉的那几条：阶段和会话一起删（阶段是菜级的，合并后没有意义）
DELETE st FROM cook_stage st
    JOIN cook_session s ON s.id = st.session_id
    JOIN tmp_cook_merge t ON t.order_id = s.order_id AND s.id <> t.keep_id;

DELETE s FROM cook_session s
    JOIN tmp_cook_merge t ON t.order_id = s.order_id AND s.id <> t.keep_id;

-- 多条历史会话或阶段缺失时，按 30%、50%、20% 估算三个阶段。
DELETE st FROM cook_stage st
    JOIN tmp_cook_merge t ON t.keep_id = st.session_id
WHERE t.parts > 1;

DROP TEMPORARY TABLE IF EXISTS tmp_stage_fill;
CREATE TEMPORARY TABLE tmp_stage_fill AS
SELECT s.id AS session_id, s.start_time, s.total_seconds
FROM cook_session s
    JOIN tmp_cook_merge t ON t.keep_id = s.id
WHERE (t.parts > 1 OR NOT EXISTS (SELECT 1 FROM cook_stage x WHERE x.session_id = s.id))
  AND s.start_time IS NOT NULL
  AND s.status IN (4, 5);

INSERT INTO cook_stage (session_id, stage_type, start_time, end_time, duration_seconds, pause_seconds)
SELECT f.session_id, 1,
       f.start_time,
       DATE_ADD(f.start_time, INTERVAL CAST(ROUND(f.total_seconds * 0.30) AS SIGNED) SECOND),
       CAST(ROUND(f.total_seconds * 0.30) AS SIGNED), 0
FROM tmp_stage_fill f;

INSERT INTO cook_stage (session_id, stage_type, start_time, end_time, duration_seconds, pause_seconds)
SELECT f.session_id, 2,
       DATE_ADD(f.start_time, INTERVAL CAST(ROUND(f.total_seconds * 0.30) AS SIGNED) SECOND),
       DATE_ADD(f.start_time, INTERVAL CAST(ROUND(f.total_seconds * 0.80) AS SIGNED) SECOND),
       CAST(ROUND(f.total_seconds * 0.80) AS SIGNED) - CAST(ROUND(f.total_seconds * 0.30) AS SIGNED), 0
FROM tmp_stage_fill f;

INSERT INTO cook_stage (session_id, stage_type, start_time, end_time, duration_seconds, pause_seconds)
SELECT f.session_id, 3,
       DATE_ADD(f.start_time, INTERVAL CAST(ROUND(f.total_seconds * 0.80) AS SIGNED) SECOND),
       DATE_ADD(f.start_time, INTERVAL CAST(f.total_seconds AS SIGNED) SECOND),
       f.total_seconds - CAST(ROUND(f.total_seconds * 0.80) AS SIGNED), 0
FROM tmp_stage_fill f;

DROP TEMPORARY TABLE IF EXISTS tmp_stage_fill;

-- ----------------------------------------------------------------------------
-- ④ 一顿一条：order_id 唯一
-- ----------------------------------------------------------------------------
COMMIT;
ALTER TABLE cook_session ADD UNIQUE KEY uk_order (order_id);

-- ----------------------------------------------------------------------------
-- ⑤ 日汇总换口径
--    total_seconds = 这天各顿时长之和（现在是真实墙钟，不再重复累加备菜）
--    meal_count    = 这天做了几顿（平均一顿多久的分母）
--    dish_count    = 这天做了几道菜（明细条数，保持原有含义）
-- ----------------------------------------------------------------------------
ALTER TABLE daily_summary
    ADD COLUMN meal_count INT NOT NULL DEFAULT 0 COMMENT '这天做了几顿（顿级计时的分母）'
        AFTER dish_count;

UPDATE daily_summary ds
    LEFT JOIN (SELECT cs.family_id                            AS family_id,
                 DATE(cs.start_time)                     AS stat_date,
                 SUM(cs.total_seconds)                   AS sec,
                 COUNT(*)                                AS meals,
                 SUM((SELECT COUNT(*) FROM meal_order_dish od
                      WHERE od.order_id = cs.order_id AND od.is_replaced = 0)) AS dishes
          FROM cook_session cs
          WHERE cs.start_time IS NOT NULL
            AND cs.status = 4 AND cs.is_abnormal = 0
          GROUP BY cs.family_id, DATE(cs.start_time)) t
    ON t.family_id = ds.family_id AND t.stat_date = ds.stat_date
SET ds.total_seconds = IFNULL(t.sec, 0),
    ds.meal_count    = IFNULL(t.meals, 0),
    ds.dish_count    = IFNULL(t.dishes, 0);

DROP TEMPORARY TABLE IF EXISTS tmp_cook_merge;
