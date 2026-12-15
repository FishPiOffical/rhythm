-- 摸鱼派积分流通升级。仅在已完整应用 docs/point-rewards-upgrade.sql 的 MySQL 8 上执行。
-- 操作前暂停转账、积分红包及奖励的写入，备份。建索引可能耗时，DDL 无法整体回滚。
-- 必需迁移 1/2，来自 sql/20261215_community_fund.sql
-- 仅归集新版本实际收取的两类手续费，不迁移历史余额。

CREATE TABLE IF NOT EXISTS `symphony_community_fund` (
  `oId` varchar(24) NOT NULL,
  `received` bigint NOT NULL,
  `taskPaid` bigint NOT NULL,
  `rewardPaid` bigint NOT NULL,
  PRIMARY KEY (`oId`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `symphony_community_fund_entry` (
  `oId` varchar(40) NOT NULL,
  `kind` varchar(16) NOT NULL,
  `referenceId` varchar(19) NOT NULL,
  `transferId` varchar(19) NOT NULL,
  `actorId` varchar(19) NOT NULL,
  `userId` varchar(19) NOT NULL,
  `amount` bigint NOT NULL,
  `createdAt` bigint NOT NULL,
  PRIMARY KEY (`oId`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT INTO `symphony_community_fund` (oId,received,taskPaid,rewardPaid) VALUES ('total',0,0,0) ON DUPLICATE KEY UPDATE oId=oId;

-- 必需迁移 2/2，来自 sql/20261215_point_reward_limits.sql
-- MySQL 8 / InnoDB。新装、升级均先完成 20261215_point_economy.sql、20261215_growth_reward.sql。
-- 在切换全部节点前暂停奖励结算。DDL 隐式提交，大表请预留变更窗口。
-- 首次执行日及以前的活跃保留旧兑换金额。回退须暂停领取与职业任务，保存启用标记、荣誉记录和全部流水。
-- 两个方向按账号及时间定位，InnoDB 二级索引已含主键 oId。已有同序可见前缀时复用。
SELECT COALESCE(MAX(first_col='fromId'),0), COALESCE(MAX(first_col='toId'),0)
INTO @has_debit_time, @has_credit_time
FROM (
  SELECT MAX(IF(seq_in_index=1,column_name,NULL)) AS first_col
  FROM information_schema.statistics
  WHERE table_schema=DATABASE() AND table_name='symphony_pointtransfer'
    AND is_visible='YES' AND index_type='BTREE'
  GROUP BY index_name
  HAVING MAX(IF(seq_in_index=2 AND column_name='time' AND sub_part IS NULL,1,0))=1
     AND MAX(IF(seq_in_index=1 AND sub_part IS NULL,1,0))=1
) prefixes;
SET @reward_limits_indexes = CONCAT_WS(', ',
  IF(@has_debit_time, NULL, 'ADD INDEX idx_pointtransfer_debit_time (fromId,`time`)'),
  IF(@has_credit_time, NULL, 'ADD INDEX idx_pointtransfer_credit_time (toId,`time`)'));
SET @reward_limits_ddl = IF(@reward_limits_indexes='', 'DO 0',
  CONCAT('ALTER TABLE `symphony_pointtransfer` ', @reward_limits_indexes));
PREPARE reward_limits_step FROM @reward_limits_ddl;
EXECUTE reward_limits_step;
DEALLOCATE PREPARE reward_limits_step;

-- 不使用每次进程启动时间。首次迁移之后的第一个北京时间自然日启用。
INSERT INTO `symphony_growth_reward`
  (`oId`,userId,startedAt,referralId,generatorId,weekStart,readyMask,grantedMask,nextCheckAt)
VALUES ('reward_limits_launch','',FLOOR(UNIX_TIMESTAMP(CURRENT_TIMESTAMP(3))*1000),'','','',0,0,0)
ON DUPLICATE KEY UPDATE `oId`='reward_limits_launch';
