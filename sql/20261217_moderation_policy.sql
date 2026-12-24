-- 在启动规则管理版本前执行；与待办表独立，不回填或修改既有待办。
-- 回退应用时保留本表及规则版本，无需逆向 DDL。
CREATE TABLE IF NOT EXISTS `symphony_moderation_policy` (
    `oId` varchar(19) NOT NULL,
    `revision` bigint NOT NULL,
    `rules` mediumtext NOT NULL,
    `actorId` varchar(19) NOT NULL,
    `createdAt` bigint NOT NULL,
    `restoredFrom` bigint NOT NULL DEFAULT -1,
    PRIMARY KEY (`oId`),
    UNIQUE KEY `uk_moderation_policy_revision` (`revision`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT INTO `symphony_moderation_policy` (`oId`, `revision`, `rules`, `actorId`, `createdAt`, `restoredFrom`)
VALUES ('0', 0, '{}', '', 0, -1) ON DUPLICATE KEY UPDATE `oId` = `oId`;
