-- 08 个人辣度上限。-1 表示继承，0 至 3 表示个人偏好。
-- 数据迁移仅可执行一次，重复执行会覆盖用户明确设置的 0。
USE fandianer;

ALTER TABLE family_member ALTER COLUMN spicy_limit SET DEFAULT -1;

-- 老数据里的 0 都是「没单独设过」，迁成 -1
UPDATE family_member SET spicy_limit = -1 WHERE spicy_limit = 0;
