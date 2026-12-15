-- 对齐本地 symphony_profession_source_event 的缺省值，与 sql/20260809_profession_pending.sql（第 157 行建表）保持一致。
-- 背景：发帖写职业来源事件时报 Field 'reversalOfEventKey' / 'sourceAppId' doesn't have a default value。
-- 前置迁移：sql/20260809_profession_pending.sql（建立 symphony_profession_source_event）。
-- 执行顺序：在更新服务之前执行，与定时发帖的其它迁移互不依赖。
-- 重复执行：MODIFY COLUMN 可重复执行，不改变已有数据，仅调整列缺省值与可空性。
-- 回滚限制：反向 MODIFY 会去掉 DEFAULT，写入将重新报错，不建议回滚。
ALTER TABLE symphony_profession_source_event
  MODIFY COLUMN actorUserId VARCHAR(19) NOT NULL DEFAULT '',
  MODIFY COLUMN targetType VARCHAR(32) NOT NULL DEFAULT '',
  MODIFY COLUMN targetId VARCHAR(19) NOT NULL DEFAULT '',
  MODIFY COLUMN visibilityClass VARCHAR(24) NOT NULL DEFAULT 'SELF',
  MODIFY COLUMN reversalOfEventKey VARCHAR(191) NOT NULL DEFAULT '',
  MODIFY COLUMN sourceAppId VARCHAR(64) NULL DEFAULT NULL,
  MODIFY COLUMN externalRequestId VARCHAR(128) NULL DEFAULT NULL,
  MODIFY COLUMN status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
  MODIFY COLUMN processingAttempt INT NOT NULL DEFAULT 0,
  MODIFY COLUMN nextRetryAt BIGINT NOT NULL DEFAULT 0,
  MODIFY COLUMN lockedAt BIGINT NOT NULL DEFAULT 0,
  MODIFY COLUMN errorCode VARCHAR(64) NOT NULL DEFAULT '',
  MODIFY COLUMN errorMessage VARCHAR(2048) NOT NULL DEFAULT '';
