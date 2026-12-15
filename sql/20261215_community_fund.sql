-- 仅归集新版本实际收取的两类手续费，不迁移历史余额。

CREATE TABLE IF NOT EXISTS `symphony_community_fund` (
  `oId` varchar(24) NOT NULL,
  `received` bigint NOT NULL,
  `taskPaid` bigint NOT NULL,
  `rewardPaid` bigint NOT NULL,
  PRIMARY KEY (`oId`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `symphony_community_fund_entry` (
  `oId` varchar(40) NOT NULL,
  `kind` varchar(16) NOT NULL,
  `referenceId` varchar(19) NOT NULL,
  `transferId` varchar(19) NOT NULL,
  `actorId` varchar(19) NOT NULL,
  `userId` varchar(19) NOT NULL,
  `amount` bigint NOT NULL,
  `createdAt` bigint NOT NULL,
  PRIMARY KEY (`oId`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT INTO `symphony_community_fund` (oId,received,taskPaid,rewardPaid) VALUES ('total',0,0,0) ON DUPLICATE KEY UPDATE oId=oId;
