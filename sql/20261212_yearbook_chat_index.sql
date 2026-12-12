-- 可选。MySQL 8.0.23+，前置为既有 symphony_chat_room，年报队列表之后执行。
-- 默认前缀 symphony，目标库 utf8mb4 / utf8mb4_0900_ai_ci。先备份，核对表前缀、同名列和索引。
-- 首次建索引需读一遍旧消息，请在低峰单独执行并预留磁盘。DDL 隐式提交，不能事务回滚。
-- 不允许退化为复制表或写锁。失败时排查后重跑，未装索引的环境直接省略聊天统计。
-- 隐藏虚拟列不改变旧 SELECT * 或插入的列清单，非 JSON 历史行不参与统计。
SET @yb_previous_lock_wait = @@session.lock_wait_timeout;
SET SESSION lock_wait_timeout = 5;
SET @yb_sql = IF(EXISTS(SELECT 1 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'symphony_chat_room' AND column_name = 'yearbookSender'),
    'DO 0',
    'ALTER TABLE symphony_chat_room ADD COLUMN yearbookSender VARCHAR(19)
     GENERATED ALWAYS AS (
       CASE WHEN JSON_VALID(content) THEN
         CASE WHEN CHAR_LENGTH(JSON_UNQUOTE(JSON_EXTRACT(content, ''$.userOId''))) BETWEEN 1 AND 19
              THEN JSON_UNQUOTE(JSON_EXTRACT(content, ''$.userOId'')) END
       END
     ) VIRTUAL INVISIBLE, ALGORITHM=INPLACE, LOCK=NONE');
PREPARE yb_stmt FROM @yb_sql;
EXECUTE yb_stmt;
DEALLOCATE PREPARE yb_stmt;

SET @yb_sql = IF(EXISTS(SELECT 1 FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'symphony_chat_room' AND index_name = 'idx_yearbook_sender_id'),
    'DO 0',
    'ALTER TABLE symphony_chat_room ADD INDEX idx_yearbook_sender_id (yearbookSender, oId), ALGORITHM=INPLACE, LOCK=NONE');
PREPARE yb_stmt FROM @yb_sql;
EXECUTE yb_stmt;
DEALLOCATE PREPARE yb_stmt;
SET SESSION lock_wait_timeout = @yb_previous_lock_wait;
-- 如需撤除，先停生成任务，再依次删除 idx_yearbook_sender_id 和 yearbookSender。已保存报告不回写。
