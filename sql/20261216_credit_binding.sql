-- 在 20261016_api_v3.sql 和 20261019_api_v3_oauth.sql 之后执行。
-- 回退先停止同步并保留本表，删除映射会导致客户端无法继续管理。
CREATE TABLE IF NOT EXISTS `symphony_api_v3_credit_binding` (
  `oId` VARCHAR(36) NOT NULL,
  `generation` BIGINT NOT NULL DEFAULT 0,
  `digest` VARCHAR(64) NOT NULL DEFAULT '',
  `clientId` VARCHAR(64) NOT NULL DEFAULT '',
  `mode` VARCHAR(16) NOT NULL DEFAULT 'pause',
  PRIMARY KEY (`oId`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
