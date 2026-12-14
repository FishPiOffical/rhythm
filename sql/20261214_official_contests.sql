-- 来源：sql/20261214_official_contests.sql。MySQL 8，默认表前缀 symphony_。
-- 先备份；须已有 user、liveness、api_v3_request 及其唯一键。部署评选代码前按下列顺序建表。
-- 在低峰执行，DDL 取得元数据锁并隐式提交，不能依赖事务回滚。只创建新表，不写历史数据。
-- 表结构一致时可重复执行；若同名表已存在请先比对索引和字段，失败则停止部署并核对后重试。

CREATE TABLE IF NOT EXISTS `symphony_contest` (
  `oId` varchar(19) NOT NULL,
  `title` varchar(80) NOT NULL,
  `description` varchar(2000) NOT NULL,
  `format` varchar(12) NOT NULL,
  `groupSize` int NOT NULL,
  `maxChoices` int NOT NULL,
  `minReviews` int NOT NULL,
  `accountDays` int NOT NULL,
  `activeDays` int NOT NULL,
  `extensionDays` int NOT NULL,
  `extended` int NOT NULL,
  `award` varchar(200) NOT NULL,
  `winners` int NOT NULL,
  `creatorId` varchar(19) NOT NULL,
  `createdAt` bigint NOT NULL,
  `submitUntil` bigint NOT NULL,
  `voteFrom` bigint NOT NULL,
  `voteUntil` bigint NOT NULL,
  `publishedAt` bigint NOT NULL,
  `resultJson` text NOT NULL,
  `eligibleCount` int NOT NULL,
  PRIMARY KEY (`oId`),
  KEY `idx_contest_time` (`createdAt`,`oId`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `symphony_contest_entry` (
  `oId` varchar(19) NOT NULL,
  `contestId` varchar(19) NOT NULL,
  `authorId` varchar(19) NOT NULL,
  `title` varchar(80) NOT NULL,
  `content` text NOT NULL,
  `imageUrl` varchar(512) NOT NULL,
  `status` varchar(12) NOT NULL,
  `reason` varchar(300) NOT NULL,
  `version` int NOT NULL,
  `updatedAt` bigint NOT NULL,
  PRIMARY KEY (`oId`),
  KEY `idx_contest_entry_owner` (`contestId`,`authorId`),
  KEY `idx_contest_entry_phase` (`contestId`,`status`,`oId`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `symphony_contest_ballot` (
  `oId` varchar(40) NOT NULL,
  `contestId` varchar(19) NOT NULL,
  `voterId` varchar(19) NOT NULL,
  `status` varchar(12) NOT NULL,
  `version` int NOT NULL,
  `entryIds` varchar(512) NOT NULL,
  `choices` varchar(64) NOT NULL,
  `drawnAt` bigint NOT NULL,
  `votedAt` bigint NOT NULL,
  `reason` varchar(300) NOT NULL,
  `appeal` varchar(300) NOT NULL,
  `appealResolved` int NOT NULL,
  `voidedAt` bigint NOT NULL,
  `flags` varchar(160) NOT NULL,
  PRIMARY KEY (`oId`),
  UNIQUE KEY `uq_contest_voter` (`contestId`,`voterId`),
  KEY `idx_contest_drawn` (`contestId`,`drawnAt`,`oId`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `symphony_contest_audit` (
  `oId` varchar(19) NOT NULL,
  `contestId` varchar(19) NOT NULL,
  `operatorId` varchar(19) NOT NULL,
  `action` varchar(32) NOT NULL,
  `targetId` varchar(40) NOT NULL,
  `reason` varchar(300) NOT NULL,
  `at` bigint NOT NULL,
  PRIMARY KEY (`oId`),
  KEY `idx_contest_audit` (`contestId`,`at`,`oId`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 回退时先下线新入口，保留选票和审计数据；不自动删除已创建的表。
