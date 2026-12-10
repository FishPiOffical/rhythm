ALTER TABLE `symphony_article_draft`
  ADD COLUMN `articleDraftScheduledAt` BIGINT NULL DEFAULT NULL AFTER `articleDraftUpdatedTime`,
  ADD KEY `idx_article_draft_scheduled_at` (`articleDraftScheduledAt`);
