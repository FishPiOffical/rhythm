-- 定时发帖：把历史 NULL 统一为 0（0 = 未定时）。
-- 背景：Latke 的 Repository#update 会把 JSONObject.NULL 直接交给 JDBC setObject()，
-- MySQL Connector/J 会抛 "Cannot convert class org.json.JSONObject$Null to SQL type"，
-- 导致定时任务认领到期草稿时静默失败。代码已改为写入 0。

UPDATE `symphony_article_draft`
SET `articleDraftScheduledAt` = 0
WHERE `articleDraftScheduledAt` IS NULL;
