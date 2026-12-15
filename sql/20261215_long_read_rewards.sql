-- 先执行 20261030_api_v3_article_reads.sql。-1 保留存量窗口原计费，新增阅读由应用显式写 0。

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns
 WHERE table_schema=DATABASE() AND table_name='symphony_article_long_read_user' AND column_name='qualifiedAt'),
 'SELECT 1', 'ALTER TABLE symphony_article_long_read_user ADD COLUMN qualifiedAt BIGINT NOT NULL DEFAULT -1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns
 WHERE table_schema=DATABASE() AND table_name='symphony_article_long_read_window' AND column_name='qualifiedCnt'),
 'SELECT 1', 'ALTER TABLE symphony_article_long_read_window ADD COLUMN qualifiedCnt INT NOT NULL DEFAULT -1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns
 WHERE table_schema=DATABASE() AND table_name='symphony_article_long_read_window' AND column_name='registeredReward'),
 'SELECT 1', 'ALTER TABLE symphony_article_long_read_window ADD COLUMN registeredReward INT NOT NULL DEFAULT -1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
