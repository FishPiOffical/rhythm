-- MySQL 8，先安装抢车位基础迁移。非默认表前缀请替换 symphony_。
-- 旧车库起始涂装为原厂。重复执行保留已经解锁和装备的涂装。
SET @parking_paint_ddl = IF(EXISTS (
  SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
    AND table_name = 'symphony_parking_garage' AND column_name = 'paintwork'
), 'DO 0', 'ALTER TABLE `symphony_parking_garage` ADD COLUMN `paintwork` VARCHAR(2048) NOT NULL DEFAULT ''{}''');
PREPARE parking_paint_migration FROM @parking_paint_ddl;
EXECUTE parking_paint_migration;
DEALLOCATE PREPARE parking_paint_migration;
