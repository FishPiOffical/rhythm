-- 来源：sql/20261201_cultivation_draw_results.sql。修仙抽奖结果及运营报表。适用 MySQL 8.4、InnoDB、utf8mb4 / utf8mb4_0900_ai_ci。
-- 在业务库执行，默认表前缀为 symphony_。先备份，暂停旧版抽奖，在低峰运行迁移后启动新版。
-- 自定义前缀时整体替换表名（含索引检查中的表名）。DDL 自动提交，索引构建期间可能申请元数据锁。
-- 执行中断时先检查报错及已建表/索引，再重跑全文件；最后一条回填为单条事务，只补缺失行。
CREATE TABLE IF NOT EXISTS symphony_cultivation_draw_result (
  oId VARCHAR(19) NOT NULL PRIMARY KEY,
  artifact VARCHAR(32) NOT NULL,
  won INT NOT NULL CHECK (won IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

SET @draw_index_ddl = IF(EXISTS (
  SELECT 1 FROM information_schema.statistics WHERE table_schema = DATABASE()
    AND table_name = 'symphony_pointtransfer' AND index_name = 'idx_pointtransfer_scene_time'
), 'DO 0', 'ALTER TABLE symphony_pointtransfer ADD INDEX idx_pointtransfer_scene_time (sourceScene, time)');
PREPARE draw_index_step FROM @draw_index_ddl;
EXECUTE draw_index_step;
DEALLOCATE PREPARE draw_index_step;

-- 原抽奖回执与原始积分流水没有共同编号。按完整交易特征两侧各自唯一时才关联。
-- 无回执、冲突或非布尔结果保留为未知。重复执行可补齐旧服务在滚动升级期间成交的流水。
INSERT INTO symphony_cultivation_draw_result (oId, artifact, won)
WITH targets AS (
  SELECT 'bottle' AS artifact, '修仙神器抽取·凝霞丹瓶' AS label
  UNION ALL SELECT 'mirror', '修仙神器抽取·山海留影镜'
  UNION ALL SELECT 'mist-bell', '修仙神器抽取·听澜铃'
  UNION ALL SELECT 'bamboo-traveler', '修仙神器抽取·青篁行者'
), debits AS (
  SELECT MIN(t.oId) AS transferId,t.fromId,t.time,t.sum,targets.artifact
  FROM symphony_pointtransfer t JOIN targets ON t.dataId=targets.label
  WHERE t.sourceScene='cultivation.artifact-draw' AND t.type=60 AND t.toId='sys' AND t.sum>0
  GROUP BY t.fromId,t.time,t.sum,targets.artifact HAVING COUNT(*)=1
), docs AS (
  SELECT userId, IF(JSON_VALID(responseJson),responseJson,'{}') AS doc
  FROM symphony_api_v3_request WHERE operation='cultivation.artifact-draw'
), receipts AS (
  SELECT userId, JSON_VALUE(doc,'$.at' RETURNING SIGNED) AS atMs,
         JSON_VALUE(doc,'$.paidPoints' RETURNING SIGNED) AS paid,
         JSON_UNQUOTE(JSON_EXTRACT(doc,'$.artifact')) AS artifact,
         CASE WHEN JSON_TYPE(JSON_EXTRACT(doc,'$.won'))='BOOLEAN'
              THEN JSON_UNQUOTE(JSON_EXTRACT(doc,'$.won'))='true' END AS won
  FROM docs
  WHERE JSON_VALUE(doc,'$.action')='artifact-draw' AND JSON_CONTAINS_PATH(doc,'one','$.transferId')=0
    AND JSON_TYPE(JSON_EXTRACT(doc,'$.at')) IN ('INTEGER','UNSIGNED INTEGER')
    AND JSON_TYPE(JSON_EXTRACT(doc,'$.paidPoints')) IN ('INTEGER','UNSIGNED INTEGER')
), certain AS (
  SELECT userId,atMs,paid,artifact,MIN(won) AS won FROM receipts
  GROUP BY userId,atMs,paid,artifact HAVING COUNT(*)=1 AND MIN(won) IS NOT NULL
)
SELECT d.transferId,d.artifact,c.won FROM debits d JOIN certain c
  ON c.userId=d.fromId AND c.atMs=d.time AND c.paid=d.sum AND c.artifact=d.artifact
LEFT JOIN symphony_cultivation_draw_result saved ON saved.oId=d.transferId
WHERE saved.oId IS NULL;

-- 如存在滚动升级，待最后一个旧实例停写后再执行一次本脚本，补齐切换期间的旧单。
