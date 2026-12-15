-- 前置：用户、通知和私信表已存在，私信已执行 20261019_api_v3_private_messages.sql。
-- 先执行迁移，再部署 Rhythm。可重复执行。回退代码时保留用户订阅及已验证地址的摘要。
CREATE TABLE IF NOT EXISTS symphony_notification_mail (
    oId VARCHAR(19) NOT NULL,
    verifiedHash CHAR(64) NOT NULL DEFAULT '',
    codeHash CHAR(64) NOT NULL DEFAULT '',
    codeAddressHash CHAR(64) NOT NULL DEFAULT '',
    codeSentAt BIGINT NOT NULL DEFAULT 0,
    choiceMask INT NOT NULL DEFAULT 0,
    checkedThrough BIGINT NOT NULL DEFAULT 0,
    nextCheckAt BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (oId),
    KEY idx_notification_mail_due (nextCheckAt,oId)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
