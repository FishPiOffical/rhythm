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
