-- 在当前 Rhythm 数据库执行。已在 MySQL 8.4 验证。依赖 20261107_api_v3_chat_appearance.sql。
-- 升级前备份用户聊天外观表。若 jdbc.tablePrefix 不是 symphony_，将下面两处表前缀一起替换。
-- ALTER TABLE 会隐式提交并申请元数据锁，请在低峰窗口独立执行。重复执行保留已选项。
SET @game_display_ddl = IF(EXISTS (
  SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
    AND table_name = 'symphony_user_chat_appearance' AND column_name = 'gameDisplay'
), 'DO 0', 'ALTER TABLE `symphony_user_chat_appearance` ADD COLUMN `gameDisplay` VARCHAR(16) DEFAULT NULL');
PREPARE game_display_step FROM @game_display_ddl;
EXECUTE game_display_step;
DEALLOCATE PREPARE game_display_step;
-- 如执行失败，先核对当前库、表前缀、前置迁移及 ALTER 权限，再重跑整段。迁移成功后再启动新版。
