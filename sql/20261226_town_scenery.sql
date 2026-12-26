-- 来源 sql/20261226_town_scenery.sql。前置 20261221_town_pond.sql，MySQL 8，表前缀 symphony_。
-- 先备份，在低峰执行，再启动新服务。DDL 自动提交，短暂持有元数据锁。不清理旧周汇总。
-- 可重复执行，不修复同名旧表。失败立即停止，核对列和主键后重试。
CREATE TABLE IF NOT EXISTS symphony_town_scenery (
  oId VARCHAR(7) NOT NULL PRIMARY KEY,
  flowers INT NOT NULL DEFAULT 0,
  lanterns INT NOT NULL DEFAULT 0,
  CHECK (flowers >= 0 AND lanterns >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
-- 应用回退前先停用换景。保留月汇总、个人存档及原回执，DDL 无法事务回滚。
