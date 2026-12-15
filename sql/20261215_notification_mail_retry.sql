-- 前置：20261215_notification_mail.sql。MySQL 8，symphony_，utf8mb4 / utf8mb4_0900_ai_ci。
-- 先备份并暂停旧邮件任务，执行后再启动新版；新旧邮件任务不可混跑。
-- DDL 隐式提交。可重复执行；回退应用前暂停发送并保留待发送状态。
SET @mail_retry_ddl = IF(EXISTS (
  SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE()
    AND table_name='symphony_notification_mail' AND column_name='pendingThrough'
), 'DO 0', 'ALTER TABLE symphony_notification_mail ADD COLUMN pendingThrough BIGINT NOT NULL DEFAULT 0');
PREPARE mail_retry_step FROM @mail_retry_ddl;
EXECUTE mail_retry_step;
DEALLOCATE PREPARE mail_retry_step;
