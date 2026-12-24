-- 在 20261217_moderation_audit.sql 之后、启动新版前执行。
-- 不回填历史日志；回退应用保留此列及已有摘要。
SET @moderation_audit_summary_ddl = IF(
    EXISTS (SELECT 1 FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE()
            AND TABLE_NAME = 'symphony_moderation_audit' AND COLUMN_NAME = 'summary'),
    'SELECT 1',
    'ALTER TABLE `symphony_moderation_audit` ADD COLUMN `summary` varchar(128) NOT NULL DEFAULT '''''
);
PREPARE moderation_audit_summary_stmt FROM @moderation_audit_summary_ddl;
EXECUTE moderation_audit_summary_stmt;
DEALLOCATE PREPARE moderation_audit_summary_stmt;
