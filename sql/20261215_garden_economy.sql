-- 游园中心。先执行 20261118_api_v3_game_wallet.sql、20261212_cultivation_guild_study.sql 和已有宠物、车库迁移。
-- 先建表再部署，重复执行不重置余额。回滚应用时保留表，先结清委托、挂单和红包，勿删除托管记录。
CREATE TABLE IF NOT EXISTS symphony_game_trade (
  `oId` VARCHAR(19) NOT NULL PRIMARY KEY,
  `kind` VARCHAR(16) NOT NULL,
  `ownerId` VARCHAR(19) NOT NULL,
  `peerId` VARCHAR(19) NOT NULL,
  `itemId` VARCHAR(24) NOT NULL,
  `quantity` INT NOT NULL,
  `price` INT NOT NULL,
  `state` VARCHAR(16) NOT NULL,
  `createdAt` BIGINT NOT NULL,
  `acceptedAt` BIGINT NOT NULL,
  `closedAt` BIGINT NOT NULL,
  KEY idx_trade_open (kind,state,createdAt,oId),
  KEY idx_trade_owner (ownerId,kind,state,createdAt),
  KEY idx_trade_peer (peerId,kind,closedAt),
  CHECK (quantity > 0 AND price > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS symphony_garden_showcase (
  `oId` VARCHAR(64) NOT NULL PRIMARY KEY,
  `stateJson` TEXT NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS symphony_garden_envelope (
  `oId` VARCHAR(32) NOT NULL PRIMARY KEY,
  `ownerId` VARCHAR(19) NOT NULL,
  `kind` VARCHAR(12) NOT NULL,
  `guildId` VARCHAR(19) NOT NULL,
  `amount` INT NOT NULL,
  `fee` INT NOT NULL,
  `pieces` INT NOT NULL,
  `remainingAmount` INT NOT NULL,
  `remainingCount` INT NOT NULL,
  `createdAt` BIGINT NOT NULL,
  `expiresAt` BIGINT NOT NULL,
  `returnedAt` BIGINT NOT NULL,
  KEY idx_envelope_owner (ownerId,createdAt),
  CHECK (amount BETWEEN 10 AND 2000 AND fee > 0 AND pieces BETWEEN 1 AND 20),
  CHECK (remainingAmount BETWEEN 0 AND amount AND remainingCount BETWEEN 0 AND pieces AND remainingCount <= remainingAmount)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS symphony_garden_claim (
  `oId` VARCHAR(32) NOT NULL PRIMARY KEY,
  `envelopeId` VARCHAR(32) NOT NULL,
  `userId` VARCHAR(19) NOT NULL,
  `amount` INT NOT NULL,
  `createdAt` BIGINT NOT NULL,
  UNIQUE KEY uk_garden_claim (envelopeId,userId),
  KEY idx_garden_claim_time (userId,createdAt),
  CHECK (amount > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT INTO symphony_garden_showcase (oId,stateJson) VALUES ('write-lock','{}')
ON DUPLICATE KEY UPDATE oId='write-lock';
