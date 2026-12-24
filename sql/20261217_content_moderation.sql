-- 在启动审核中心版本前执行；依赖现有文章、评论、清风明月表，无需回填历史内容。
-- 回退先停止新版写入并回退应用；保留本表以免丢失复核记录。
CREATE TABLE IF NOT EXISTS `symphony_content_moderation` (
    `oId` varchar(19) NOT NULL,
    `scene` varchar(16) NOT NULL,
    `targetId` varchar(19) NOT NULL,
    `fingerprint` varchar(64) NOT NULL,
    `reason` varchar(16) NOT NULL,
    `evidence` text NOT NULL,
    `status` varchar(16) NOT NULL,
    `createdAt` bigint NOT NULL,
    `reviewerId` varchar(19) NOT NULL DEFAULT '',
    `reviewedAt` bigint NOT NULL DEFAULT 0,
    PRIMARY KEY (`oId`),
    KEY `idx_content_moderation_queue` (`status`, `scene`, `reason`, `oId`),
    KEY `idx_content_moderation_target` (`scene`, `targetId`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
