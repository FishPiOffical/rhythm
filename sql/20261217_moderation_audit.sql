-- 审核日志；在 20261217_moderation_presets.sql 之后、启动新版前执行。
-- 不回填历史记录。回退应用时保留此表；重复执行不会删除日志。
CREATE TABLE IF NOT EXISTS `symphony_moderation_audit` (
    `oId` varchar(32) NOT NULL,
    `scene` varchar(20) NOT NULL,
    `suggestion` varchar(16) NOT NULL,
    `category` varchar(16) NOT NULL,
    `failure` varchar(24) NOT NULL,
    `decision` varchar(16) NOT NULL,
    `policyRevision` bigint NOT NULL,
    `createdAt` bigint NOT NULL,
    `targetId` varchar(19) NOT NULL DEFAULT '',
    `articleId` varchar(19) NOT NULL DEFAULT '',
    `paragraphId` varchar(64) NOT NULL DEFAULT '',
    `reviewId` varchar(19) NOT NULL DEFAULT '',
    PRIMARY KEY (`oId`),
    KEY `idx_moderation_audit_time` (`createdAt`, `oId`),
    KEY `idx_moderation_audit_scene` (`scene`, `createdAt`, `oId`),
    KEY `idx_moderation_audit_suggestion` (`suggestion`, `createdAt`, `oId`),
    KEY `idx_moderation_audit_failure` (`failure`, `createdAt`, `oId`),
    KEY `idx_moderation_audit_decision` (`decision`, `createdAt`, `oId`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
