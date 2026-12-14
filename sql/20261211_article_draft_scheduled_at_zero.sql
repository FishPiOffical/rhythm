-- 定时发帖：把历史 NULL 统一为 0（0 = 未定时）。
-- 前置迁移：sql/20261211_article_draft_scheduled_at.sql（新增 articleDraftScheduledAt），必须在其之后执行。
-- 背景：Latke 的 Repository#update 会把 JSONObject.NULL 直接交给 JDBC setObject()，
-- MySQL Connector/J 会抛 "Cannot convert class org.json.JSONObject$Null to SQL type"，
-- 导致定时任务认领到期草稿时静默失败。代码已改为写入 0。
-- 重复执行：可重复执行，第二次起影响行数为 0。
-- 回滚限制：数据归一不可逆，但 0 与 NULL 业务上都表示未定时，不影响功能。
UPDATE `symphony_article_draft`
SET `articleDraftScheduledAt` = 0
WHERE `articleDraftScheduledAt` IS NULL;
