-- 前置：20261211_article_draft_scheduled_at.sql、20261211_article_draft_scheduled_at_zero.sql。
-- 然后执行本脚本，再升级所有定时发布节点。先停旧节点，避免旧任务提前清除预约。
-- MySQL 8，默认前缀 symphony_，目标库 utf8mb4 / utf8mb4_0900_ai_ci。先备份，低峰执行。
-- DDL 隐式提交，不能事务回滚。应用回退时保留新增列；不要删除已记录的预约设置。
SET @draft_retry_ddl = IF(EXISTS(
  SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE()
    AND table_name='symphony_article_draft' AND column_name='articleDraftScheduleRetryAt'
), 'DO 0', 'ALTER TABLE symphony_article_draft ADD COLUMN articleDraftScheduleRetryAt BIGINT NOT NULL DEFAULT 0');
PREPARE draft_schedule_step FROM @draft_retry_ddl;
EXECUTE draft_schedule_step;
DEALLOCATE PREPARE draft_schedule_step;

SET @draft_good_post_ddl = IF(EXISTS(
  SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE()
    AND table_name='symphony_article_draft' AND column_name='articleDraftGoodPost'
), 'DO 0', 'ALTER TABLE symphony_article_draft ADD COLUMN articleDraftGoodPost BOOLEAN NOT NULL DEFAULT 0');
PREPARE draft_schedule_step FROM @draft_good_post_ddl;
EXECUTE draft_schedule_step;
DEALLOCATE PREPARE draft_schedule_step;

SET @draft_cover_ddl = IF(EXISTS(
  SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE()
    AND table_name='symphony_article_draft' AND column_name='articleDraftColumnCoverURL'
), 'DO 0', 'ALTER TABLE symphony_article_draft ADD COLUMN articleDraftColumnCoverURL VARCHAR(1024) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT ''''');
PREPARE draft_schedule_step FROM @draft_cover_ddl;
EXECUTE draft_schedule_step;
DEALLOCATE PREPARE draft_schedule_step;
