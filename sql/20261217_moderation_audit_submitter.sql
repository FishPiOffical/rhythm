-- 在 20261217_moderation_audit_summary.sql 之后、启动新版前执行。
-- 不回填历史日志。应用回退后保留字段及已写入的日志。
SET @moderation_audit_submitter_ddl = IF(
    EXISTS (SELECT 1 FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE()
            AND TABLE_NAME = 'symphony_moderation_audit' AND COLUMN_NAME = 'submitterId'),
    'SELECT 1',
    'ALTER TABLE `symphony_moderation_audit` ADD COLUMN `submitterId` varchar(19) DEFAULT NULL'
);
PREPARE moderation_audit_submitter_stmt FROM @moderation_audit_submitter_ddl;
EXECUTE moderation_audit_submitter_stmt;
DEALLOCATE PREPARE moderation_audit_submitter_stmt;

SET @moderation_audit_fields_ddl = IF(
    EXISTS (SELECT 1 FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE()
            AND TABLE_NAME = 'symphony_moderation_audit' AND COLUMN_NAME = 'summaryFields'),
    'SELECT 1',
    'ALTER TABLE `symphony_moderation_audit` ADD COLUMN `summaryFields` text NULL'
);
PREPARE moderation_audit_fields_stmt FROM @moderation_audit_fields_ddl;
EXECUTE moderation_audit_fields_stmt;
DEALLOCATE PREPARE moderation_audit_fields_stmt;
