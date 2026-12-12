-- 来源 sql/20261212_cultivation_guild_study.sql。先执行 20261127_cultivation.sql，后启用新版 Rhythm。
-- MySQL 8.4 / InnoDB，utf8mb4 / utf8mb4_0900_ai_ci。使用当前业务库，非默认前缀请先统一替换 symphony_。
-- 先备份并确认可恢复。DDL 自动提交，不可整批回滚。低峰执行，建索引会读取旧存档并申请元数据锁。
-- 既有宗门保留，NULL 表示尚未共建。旧角色的 guildId 直接生成名册索引，无需重写玩家存档。
SET @study_ddl = IF(EXISTS (
  SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE()
    AND table_name='symphony_cultivation_guild' AND column_name='progressJson'
), 'DO 0', 'ALTER TABLE symphony_cultivation_guild ADD COLUMN progressJson TEXT NULL');
PREPARE guild_step FROM @study_ddl;
EXECUTE guild_step;
DEALLOCATE PREPARE guild_step;

SET @roster_ddl = IF(EXISTS (
  SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE()
    AND table_name='symphony_cultivation_player' AND index_name='idx_cultivation_guild_no'
), 'DO 0', '
ALTER TABLE symphony_cultivation_player
  ADD COLUMN guildNo VARCHAR(19) GENERATED ALWAYS AS (
    CASE WHEN JSON_VALID(stateJson) THEN JSON_VALUE(stateJson,''$.guildId'' RETURNING CHAR(19)) END
  ) VIRTUAL,
  ADD INDEX idx_cultivation_guild_no (guildNo)
');
PREPARE guild_step FROM @roster_ddl;
EXECUTE guild_step;
DEALLOCATE PREPARE guild_step;
-- 正常升级后可重复执行。失败时检查列和索引定义后再重跑。回退应用请保留新增列，删除会丢失宗门成果。
