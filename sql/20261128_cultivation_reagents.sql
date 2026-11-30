-- 来源：Rhythm/sql/20261128_cultivation_reagents.sql，已有修仙物资表升级至地方丹方所需的完整脚本。
-- MySQL 8.4；数据库默认 utf8mb4 / utf8mb4_0900_ai_ci。默认 symphony_ 前缀，自定义前缀须替换脚本中的表名。
-- 先选择业务数据库，备份物资流水表并确认可恢复。首次安装先执行 sql/20261127_cultivation.sql。
-- 选低流量窗口，在启动新版前执行；ALTER TABLE 会取元数据锁并隐式提交，每列独立，不能依赖事务回滚。
-- 旧流水的三种新增材料从零起算；重复执行和中断重试均保留现有合计。

SET @cultivation_reagent_ddl = IF(EXISTS (
  SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
    AND table_name = 'symphony_cultivation_economy' AND column_name = 'dew'
), 'DO 0', 'ALTER TABLE symphony_cultivation_economy ADD COLUMN dew BIGINT NOT NULL DEFAULT 0');
PREPARE cultivation_reagent_step FROM @cultivation_reagent_ddl;
EXECUTE cultivation_reagent_step;
DEALLOCATE PREPARE cultivation_reagent_step;

SET @cultivation_reagent_ddl = IF(EXISTS (
  SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
    AND table_name = 'symphony_cultivation_economy' AND column_name = 'grit'
), 'DO 0', 'ALTER TABLE symphony_cultivation_economy ADD COLUMN grit BIGINT NOT NULL DEFAULT 0');
PREPARE cultivation_reagent_step FROM @cultivation_reagent_ddl;
EXECUTE cultivation_reagent_step;
DEALLOCATE PREPARE cultivation_reagent_step;

SET @cultivation_reagent_ddl = IF(EXISTS (
  SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
    AND table_name = 'symphony_cultivation_economy' AND column_name = 'marrow'
), 'DO 0', 'ALTER TABLE symphony_cultivation_economy ADD COLUMN marrow BIGINT NOT NULL DEFAULT 0');
PREPARE cultivation_reagent_step FROM @cultivation_reagent_ddl;
EXECUTE cultivation_reagent_step;
DEALLOCATE PREPARE cultivation_reagent_step;
-- 如中途失败，先检查选库、表前缀、DDL 权限和锁等待，处理后重跑整份脚本。
-- 三列都创建成功后再启动新版；若回退应用请保留已建列和已累计的药材流水。
