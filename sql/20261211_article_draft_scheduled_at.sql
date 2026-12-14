-- 定时发帖：草稿表增加计划发布时间字段与到期认领用的索引（NULL 表示未定时）。
-- 前置迁移：sql/20260515_article_draft.sql（建立 symphony_article_draft，该历史脚本不回改）。
-- 执行顺序：本文件 → 20261211_article_draft_scheduled_at_zero.sql（历史 NULL 归一为 0）→ 更新服务。
-- 重复执行：字段或索引已存在时 MySQL 报 1060/1061，跳过本句即可，不影响已写入的定时时间。
-- 回滚限制：先删索引 idx_article_draft_scheduled_at 再删字段 articleDraftScheduledAt，会丢弃全部定时时间；
-- 需先把服务代码回退到本迁移之前的版本再执行，否则认领任务会因缺字段报错。
ALTER TABLE `symphony_article_draft`
  ADD COLUMN `articleDraftScheduledAt` BIGINT NULL DEFAULT NULL AFTER `articleDraftUpdatedTime`,
  ADD KEY `idx_article_draft_scheduled_at` (`articleDraftScheduledAt`);
