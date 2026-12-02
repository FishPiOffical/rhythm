-- 搭子夜市，适用 MySQL 8.4 和原有搭子/游园币钱包。先建表再更新服务。
-- 按部署表前缀调整 symphony_。无历史数据回填，重复执行保留已有客单和收藏。
CREATE TABLE IF NOT EXISTS symphony_partner_stall (
  oId VARCHAR(19) NOT NULL PRIMARY KEY,
  stateJson TEXT NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
