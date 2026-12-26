-- 先核对积分流水来源字段（20260717_external_point_source.sql、20261029_api_v3_point_source_scene.sql）
-- 和 V3 通知修订表，再建此表，最后启用 Credit 订单结算。
-- 回退先停止新请求并核对在途订单。保留本表用于查单、退款与去重，不得删除或清空。
CREATE TABLE IF NOT EXISTS `symphony_settlement_order` (
  `oId` VARCHAR(36) NOT NULL,
  `appId` VARCHAR(64) NOT NULL,
  `appName` VARCHAR(40) NOT NULL,
  `payerId` VARCHAR(19) NOT NULL,
  `payeeId` VARCHAR(19) NOT NULL,
  `amount` INT NOT NULL,
  `payeeAmount` INT NOT NULL,
  `status` VARCHAR(16) NOT NULL,
  `paymentDebitId` VARCHAR(19) NOT NULL DEFAULT '',
  `paymentCreditId` VARCHAR(19) NOT NULL DEFAULT '',
  `refundDebitId` VARCHAR(19) NOT NULL DEFAULT '',
  `refundCreditId` VARCHAR(19) NOT NULL DEFAULT '',
  `createdAt` BIGINT NOT NULL,
  `updatedAt` BIGINT NOT NULL,
  PRIMARY KEY (`oId`),
  CHECK (`payerId` <> `payeeId`),
  CHECK (`amount` BETWEEN 1 AND 1000000 AND `payeeAmount` BETWEEN 0 AND `amount`),
  CHECK (`status` IN ('paid', 'refunded', 'failed'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
