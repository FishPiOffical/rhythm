-- Align local symphony_profession_source_event with sql/20260809_profession_pending.sql defaults.
-- Fixes: Field 'reversalOfEventKey'/'sourceAppId' doesn't have a default value on article publish.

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
