-- MySQL 8。先备份，已有 symphony_liveness、user、cloud 和 api_v3_request 后执行。
-- 先完成本脚本，再统一重启 Rhythm，最后更新前端。历史活动计数及已领取积分不变。
-- 回滚时先停新写入，保留列和索引；回滚后的旧应用无法识别当日和昨日游戏分，须先核对未领积分。
-- 部署窗口内暂缓写入。首次升级时旧记录没有文章去重摘要或逐日发卡记录。

SET @daily_liveness_ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
    AND table_name = 'symphony_liveness' AND column_name = 'livenessGameMask'
), 'DO 0', 'ALTER TABLE `symphony_liveness` ADD COLUMN `livenessGameMask` INT NOT NULL DEFAULT 0');
PREPARE daily_liveness FROM @daily_liveness_ddl;
EXECUTE daily_liveness;
DEALLOCATE PREPARE daily_liveness;

SET @daily_liveness_ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
    AND table_name = 'symphony_liveness' AND column_name = 'livenessViewHashes'
), 'DO 0', 'ALTER TABLE `symphony_liveness` ADD COLUMN `livenessViewHashes` VARCHAR(224) NOT NULL DEFAULT ''''');
PREPARE daily_liveness FROM @daily_liveness_ddl;
EXECUTE daily_liveness;
DEALLOCATE PREPARE daily_liveness;

SET @daily_liveness_ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
    AND table_name = 'symphony_liveness' AND column_name = 'livenessGiftSent'
), 'DO 0', 'ALTER TABLE `symphony_liveness` ADD COLUMN `livenessGiftSent` INT NOT NULL DEFAULT -1');
PREPARE daily_liveness FROM @daily_liveness_ddl;
EXECUTE daily_liveness;
DEALLOCATE PREPARE daily_liveness;

-- 账号行锁保证首次建行串行。兼容旧库中可能重复的日记录，不删除或合并历史数据。
SET @daily_liveness_ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.statistics WHERE table_schema = DATABASE()
    AND table_name = 'symphony_liveness' GROUP BY index_name
    HAVING MAX(IF(seq_in_index=1 AND column_name='livenessDate',1,0))=1
       AND MAX(IF(seq_in_index=2 AND column_name='livenessUserId',1,0))=1
), 'DO 0', 'ALTER TABLE `symphony_liveness` ADD INDEX idx_liveness_daily_user (livenessDate,livenessUserId)');
PREPARE daily_liveness FROM @daily_liveness_ddl;
EXECUTE daily_liveness;
DEALLOCATE PREPARE daily_liveness;
