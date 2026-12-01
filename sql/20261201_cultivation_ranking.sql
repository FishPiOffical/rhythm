-- 修仙境界榜，适用于 MySQL 8.4 / InnoDB、utf8mb4 / utf8mb4_0900_ai_ci。
-- 先执行基础迁移 20261127_cultivation.sql。默认前缀 symphony_，自定义前缀请统一替换。
-- 请备份并确认可恢复，低峰执行。ALTER 自动提交，建索引会扫描旧档并申请元数据锁。
-- 三项变更放在同一条 ALTER 内；失败时检查表结构和报错再重跑。榜单只读取进度，无需重写历史存档。
SET @rank_ddl = IF(EXISTS (
  SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE()
    AND table_name='symphony_cultivation_player' AND index_name='idx_cultivation_rank'
), 'DO 0', '
ALTER TABLE symphony_cultivation_player
  ADD COLUMN rankRealm TINYINT GENERATED ALWAYS AS (
    CASE WHEN JSON_VALID(stateJson) THEN
      CASE WHEN JSON_TYPE(JSON_EXTRACT(stateJson,''$.realm'')) IN (''INTEGER'',''UNSIGNED INTEGER'')
             AND JSON_TYPE(JSON_EXTRACT(stateJson,''$.ascended''))=''BOOLEAN''
             AND JSON_VALUE(stateJson,''$.realm'' RETURNING SIGNED) BETWEEN 0 AND 8 THEN
        CASE WHEN JSON_UNQUOTE(JSON_EXTRACT(stateJson,''$.ascended''))=''false'' THEN JSON_VALUE(stateJson,''$.realm'' RETURNING SIGNED)
             WHEN JSON_VALUE(stateJson,''$.realm'' RETURNING SIGNED)=8 THEN 9 END
      END
    END
  ) VIRTUAL,
  ADD COLUMN rankXp BIGINT GENERATED ALWAYS AS (
    CASE WHEN JSON_VALID(stateJson) THEN
      CASE WHEN JSON_TYPE(JSON_EXTRACT(stateJson,''$.xp'')) IN (''INTEGER'',''UNSIGNED INTEGER'') THEN JSON_VALUE(stateJson,''$.xp'' RETURNING SIGNED) END
    END
  ) VIRTUAL,
  ADD INDEX idx_cultivation_rank (rankRealm DESC,rankXp DESC,oId)
');
PREPARE rank_step FROM @rank_ddl;
EXECUTE rank_step;
DEALLOCATE PREPARE rank_step;
