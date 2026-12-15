-- 深海鎏金本次必需迁移，来源 Rhythm/sql/20261215_limited_appearance.sql。
-- 操作前备份并核对目标库及 symphony_ 表前缀，使用独立的自动提交会话，在低峰期预留元数据锁窗口。
-- MySQL DDL 会隐式提交，不能依赖事务整体回滚。已有同名表时先检查表结构和唯一索引是否一致。
-- MySQL 8。先执行 20261112_appearance_shop.sql、20261215_community_fund.sql 及既有 V3 幂等、积分流水来源迁移。
-- 在启用限定购买接口前执行本脚本。可重复执行，既有权益和已售赞助位不会被覆盖。
-- 回退应用须保留本表、外观购买记录、积分流水和社区基金明细，不能通过删表撤销交易。
CREATE TABLE IF NOT EXISTS `symphony_limited_appearance` (
  `oId` varchar(43) NOT NULL,
  `userId` varchar(19) NOT NULL,
  `productId` varchar(20) NOT NULL,
  `expiresAt` bigint NOT NULL,
  `equipped` int NOT NULL,
  `updatedAt` bigint NOT NULL,
  PRIMARY KEY (`oId`),
  UNIQUE KEY `uk_limited_owner_product` (`userId`, `productId`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 全站只锁同一条记录。占用期间不为其他用户创建第二个位置。
INSERT INTO `symphony_limited_appearance` (oId,userId,productId,expiresAt,equipped,updatedAt)
VALUES ('lighthouse','','lighthouse',0,0,0) ON DUPLICATE KEY UPDATE oId=oId;

-- 执行后检查表结构及唯一的 lighthouse 占位记录。锁等待超时或执行失败时停止发布，排查后再重跑。
-- 已有权益和席位不会因重跑而重置。发生过交易后须保留明细并核账，不可直接还原旧备份。
