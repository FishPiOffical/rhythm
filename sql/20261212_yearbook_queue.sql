-- 前置：MySQL 8，表前缀 symphony，utf8mb4 / utf8mb4_0900_ai_ci。无其他新增表依赖。
-- 先执行本脚本再启动年报服务。首次建表和调度行初始化均可重跑，不重置已有预约、报告或租约。
-- 应用回滚时保留表和调度行。删除表会丢失未完成预约及已生成的个人年报。
CREATE TABLE IF NOT EXISTS symphony_yearbook_queue (
  oId VARCHAR(32) NOT NULL PRIMARY KEY,
  reportYear INT NOT NULL,
  userId VARCHAR(19) NOT NULL,
  requestedAt BIGINT NOT NULL,
  stage INT NOT NULL COMMENT '-1 调度行，0 待首份，1 待全年补齐，2 全年完成',
  dueAt BIGINT NOT NULL,
  attempts INT NOT NULL,
  leaseUntil BIGINT NOT NULL,
  leaseId VARCHAR(36) NOT NULL DEFAULT '',
  asOf BIGINT NOT NULL,
  reportJson MEDIUMTEXT NOT NULL,
  UNIQUE KEY uq_yearbook_owner (reportYear, userId),
  KEY idx_yearbook_due (reportYear, stage, dueAt, requestedAt, oId)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT INTO symphony_yearbook_queue
  (oId, reportYear, userId, requestedAt, stage, dueAt, attempts, leaseUntil, asOf, reportJson)
VALUES ('dispatcher', 0, '', 0, -1, 0, 0, 0, 0, '')
ON DUPLICATE KEY UPDATE oId='dispatcher';
