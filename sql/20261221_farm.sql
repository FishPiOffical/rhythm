-- 来源 sql/20261221_farm.sql。先完成 V3 请求、账号、关注和 20261118_api_v3_game_wallet.sql 迁移。
-- MySQL 8，symphony_ 前缀。备份后低峰执行；DDL 自动提交，需短暂元数据锁。首次执行先建表，再部署应用。
-- 可重复执行，不会修复同名旧表。出错即停并核对表结构。回滚程序时保留玩家存档和原钱包流水。
CREATE TABLE IF NOT EXISTS symphony_farm (
  oId VARCHAR(19) NOT NULL PRIMARY KEY,
  visitable INT NOT NULL DEFAULT 0,
  stateJson TEXT NOT NULL,
  KEY idx_farm_visits (visitable, oId),
  CHECK (visitable IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
