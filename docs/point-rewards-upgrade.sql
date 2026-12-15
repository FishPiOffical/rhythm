-- 2026-12-15 积分与活跃奖励合并升级。各段来源为同仓库 sql 文件，使用本汇总后无需单独再跑。
-- 适用 MySQL 8.4 / InnoDB，已选定目标库，默认表前缀 symphony_。自定义前缀要同时替换元数据检查与建表语句。
-- 既有长篇登记（20261030）、外部来源与订单约束、职业、游园币钱包等前置迁移应已完成。
-- 先做可恢复的备份，排空旧对局，暂停应用写入和后台结算。大表增列或建索引可能等待元数据锁，请留出维护窗口。
-- DDL 会隐式提交，不可用外层事务整体撤销。请在独立连接上逐段执行，出错即停，核对表结构和已完成段落。
-- 同结构重复执行会跳过已有列和索引，保留第一次启用时间；不要把同名但结构不同的列或表当成已经迁移成功。
-- 本脚本包含已合入的活跃日表前置升级。中途不要重启应用，全部完成后再依次更新后端和两套前端。

-- 来源 sql/20261215_daily_liveness.sql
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

-- 来源 sql/20261215_point_economy.sql
-- MySQL 8.4 / InnoDB。默认表前缀 symphony_，自定义前缀需同时修改检查和 DDL 中的表名。
-- 使用 20260717_external_point_source.sql、20260723_external_point_request_scope.sql、
-- 20261029_api_v3_point_source_scene.sql 的既有来源列及订单约束。此脚本只建索引，不改流水。
-- DDL 隐式提交，低峰执行。已有任意同前缀的可见索引时跳过，失败后核对索引定义再重试。
SET @economy_index_ddl = IF(EXISTS (
  SELECT 1 FROM information_schema.statistics
  WHERE table_schema = DATABASE() AND table_name = 'symphony_pointtransfer' AND is_visible = 'YES'
  GROUP BY index_name
  HAVING SUM(seq_in_index = 1 AND column_name = 'time') = 1
     AND SUM(seq_in_index = 2 AND column_name = 'oId') = 1
), 'DO 0', 'ALTER TABLE symphony_pointtransfer ADD INDEX idx_pointtransfer_time_oid (`time`,oId)');
PREPARE economy_index_step FROM @economy_index_ddl;
EXECUTE economy_index_step;
DEALLOCATE PREPARE economy_index_step;

-- 领取检查按账号、类型、系统发放方及实际入账时间定位。避免补领时锁读全站同日流水。
SET @economy_index_ddl = IF(EXISTS (
  SELECT 1 FROM information_schema.statistics
  WHERE table_schema = DATABASE() AND table_name = 'symphony_pointtransfer' AND is_visible = 'YES'
  GROUP BY index_name
  HAVING SUM(seq_in_index = 1 AND column_name = 'toId') = 1
     AND SUM(seq_in_index = 2 AND column_name = 'type') = 1
     AND SUM(seq_in_index = 3 AND column_name = 'fromId') = 1
     AND SUM(seq_in_index = 4 AND column_name = 'time') = 1
), 'DO 0', 'ALTER TABLE symphony_pointtransfer ADD INDEX idx_pointtransfer_reward (toId,`type`,fromId,`time`,oId)');
PREPARE economy_index_step FROM @economy_index_ddl;
EXECUTE economy_index_step;
DEALLOCATE PREPARE economy_index_step;

-- 来源 sql/20261215_growth_reward.sql
-- 前置：现有 user、liveness、pointtransfer / pointtransfer_redc、职业效果表。
-- 先迁移，再一起切换注册、资料、文章、评论、职业执行器和定时结算。不可混跑旧写节点。
-- 回滚应用前暂停新写入及定时任务，保留本表、启动时间和既有流水，禁止通过删表重置领取记录。
CREATE TABLE IF NOT EXISTS `symphony_growth_reward` (
  `oId` VARCHAR(40) NOT NULL COMMENT 'N:账号、W:周一:账号或 launch',
  `userId` VARCHAR(19) NOT NULL DEFAULT '',
  `startedAt` BIGINT NOT NULL COMMENT '激活、首次贡献或迁移启动时间，毫秒',
  `referralId` VARCHAR(19) NOT NULL DEFAULT '',
  `generatorId` VARCHAR(19) NOT NULL DEFAULT '',
  `weekStart` VARCHAR(10) NOT NULL DEFAULT '',
  `readyMask` INT NOT NULL DEFAULT 0 COMMENT '新人达标阶段或当周贡献日期位',
  `grantedMask` INT NOT NULL DEFAULT 0 COMMENT '已结算阶段，含邀请双方角色的独立标记',
  `nextCheckAt` BIGINT NOT NULL DEFAULT 0 COMMENT '下一次检查时间，0 表示无需调度',
  PRIMARY KEY (`oId`),
  KEY `idx_growth_reward_due` (`nextCheckAt`, `oId`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 首次启用边界只写一次，重复执行不移动时间，也不扫描历史职业效果。
INSERT INTO `symphony_growth_reward` (`oId`, `startedAt`)
VALUES ('launch', FLOOR(UNIX_TIMESTAMP(CURRENT_TIMESTAMP(3)) * 1000))
ON DUPLICATE KEY UPDATE `oId` = 'launch';

-- 新人按账号读取一段自然日。只在不存在同序前缀的索引时添加，与按日期找全站账号的索引用途不同。
SET @growth_reward_ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.statistics
    WHERE table_schema=DATABASE() AND table_name='symphony_liveness'
    GROUP BY index_name
    HAVING MAX(IF(seq_in_index=1 AND column_name='livenessUserId',1,0))=1
       AND MAX(IF(seq_in_index=2 AND column_name='livenessDate',1,0))=1
), 'DO 0', 'ALTER TABLE `symphony_liveness` ADD INDEX idx_growth_user_liveness_date (livenessUserId,livenessDate)');
PREPARE growth_reward_index FROM @growth_reward_ddl;
EXECUTE growth_reward_index;
DEALLOCATE PREPARE growth_reward_index;

-- 来源 sql/20261215_classic_game_round.sql
-- 前置：游园币钱包及流水已迁移。停止旧版开新局，旧对局在旧节点按积分结清后再切换。
-- 旧积分流水仅供历史榜单、首奖判重和贪吃蛇均价读取，不抵扣、不返还、不换币。
-- 回滚前同样先结清游园币对局，保留本表及钱包流水，禁止重发或将旧版直接混跑。
CREATE TABLE IF NOT EXISTS symphony_classic_game_round (
  oId VARCHAR(64) NOT NULL PRIMARY KEY,
  userId VARCHAR(19) NOT NULL,
  opponentId VARCHAR(19) NOT NULL DEFAULT '',
  gameType INT NOT NULL,
  score INT NOT NULL,
  entryFee INT NOT NULL,
  award INT NOT NULL,
  outcome VARCHAR(24) NOT NULL DEFAULT '',
  passTime BIGINT NOT NULL,
  startedAt BIGINT NOT NULL,
  settledAt BIGINT NOT NULL,
  KEY idx_classic_owner_game (userId, gameType, startedAt),
  KEY idx_classic_rank (gameType, settledAt, userId, score, passTime),
  KEY idx_classic_opponent (opponentId, gameType, settledAt)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 来源 sql/20261215_long_read_rewards.sql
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

-- 完成后核对本次新增列、索引、成长启用时间与游戏表，再恢复服务。回滚需先停新增写入并对账。
-- DDL 不可整体回滚，请保留新表和历史记录。若发生错误，先核对备份和已完成的 DDL，确认一致后再重跑。
