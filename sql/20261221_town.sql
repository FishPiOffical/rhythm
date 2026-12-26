-- 来源 sql/20261221_town.sql。先完成四款游园游戏、游园币钱包及 20261221_farm.sql 迁移。
-- MySQL 8，symphony_ 前缀。备份后低峰执行，DDL 自动提交并短暂锁定元数据。先建表，再部署。
-- 可重复执行，不会修复同名旧表。出错即停并核对表结构。回滚应用保留存档，先处理在途的农场配送。
CREATE TABLE IF NOT EXISTS symphony_town (
  oId VARCHAR(19) NOT NULL PRIMARY KEY,
  stateJson TEXT NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
