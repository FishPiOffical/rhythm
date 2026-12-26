-- 来源 sql/20261221_town_pond.sql。先完成原有四款游戏、游园钱包、20261221_farm.sql、20261221_town.sql。
-- MySQL 8，symphony_ 前缀，utf8mb4 / utf8mb4_0900_ai_ci。先备份，低峰执行以下三条，再启动新代码。
-- DDL 逐条自动提交，短暂持有元数据锁。可重复执行，不覆盖同名表或修复已有结构。

CREATE TABLE IF NOT EXISTS symphony_town_pond (
  oId VARCHAR(19) NOT NULL PRIMARY KEY,
  visitGate INT NOT NULL,
  stateJson TEXT NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS symphony_town_pond_mail (
  oId VARCHAR(39) NOT NULL PRIMARY KEY,
  senderId VARCHAR(19) NOT NULL,
  receiverId VARCHAR(19) NOT NULL,
  lastAt BIGINT NOT NULL,
  stateJson TEXT NOT NULL,
  UNIQUE KEY uk_town_pond_pair (senderId, receiverId),
  KEY idx_town_pond_arrival (receiverId, lastAt)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS symphony_town_ferry (
  oId VARCHAR(10) NOT NULL PRIMARY KEY,
  lights INT NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 若失败，停止切换，检查已建表和索引后重试。回退应用时先停止新的互动，保留存档、来信和共建记录。
-- 本脚本不更新原有表，不清理数据。DDL 不受事务回滚保护，需要恢复时使用事前备份。
