-- 前置：emoji_share、用户与 V3 幂等表已存在。先执行迁移，再部署 Rhythm。
-- 本脚本可重复执行。回退代码时保留投稿与审核记录。
CREATE TABLE IF NOT EXISTS symphony_emoji_market (
    oId VARCHAR(19) NOT NULL,
    ownerId VARCHAR(19) NOT NULL,
    groupId VARCHAR(19) NOT NULL,
    shareCode VARCHAR(16) NOT NULL,
    status VARCHAR(16) NOT NULL,
    createdAt BIGINT NOT NULL,
    reviewerId VARCHAR(19) NOT NULL DEFAULT '',
    reviewedAt BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (oId),
    UNIQUE KEY uk_emoji_market_share (shareCode),
    KEY idx_emoji_market_status (status,oId),
    KEY idx_emoji_market_owner (ownerId,groupId,status,oId)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
