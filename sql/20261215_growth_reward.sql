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
