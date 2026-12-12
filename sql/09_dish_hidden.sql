-- 09 家庭对公用推荐菜的隐藏标记
USE fandianer;
-- 公用模板（dish.family_id = 0）所有家庭共享，不能改不能删；
-- 某一家不想看到某道菜时，在这张表记一笔，只影响自己家。
-- 幂等：重复执行不会报错。

CREATE TABLE IF NOT EXISTS `dish_hidden` (
  `id`          BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`   BIGINT NOT NULL COMMENT '家庭 id',
  `dish_id`     BIGINT NOT NULL COMMENT '被隐藏的菜（只能是公用模板）',
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '隐藏时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_family_dish` (`family_id`, `dish_id`),
  KEY `idx_family` (`family_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '家庭隐藏的公用菜';
