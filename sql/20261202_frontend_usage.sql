-- 前置：使用 Rhythm 的 MySQL 8 生产表前缀 symphony，默认字符集 utf8mb4、排序规则 utf8mb4_0900_ai_ci。
-- 在启用两端采集前执行。此迁移仅建新表，可重复执行；采集开始日由第一笔实际记录确定。
-- 回滚应用时保留此表即可。删除数据会丢失使用记录，无法从旧访问数据准确重建。
CREATE TABLE IF NOT EXISTS symphony_frontend_usage (
  oId VARCHAR(32) NOT NULL PRIMARY KEY,
  usageDay VARCHAR(10) NOT NULL,
  modern INT NOT NULL,
  classic INT NOT NULL,
  KEY idx_frontend_usage_day (usageDay, modern, classic),
  CONSTRAINT chk_frontend_usage_flags CHECK (
    modern IN (0, 1) AND classic IN (0, 1) AND (modern = 1 OR classic = 1)
  )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
