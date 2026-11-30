-- MySQL 8，依赖 20261107_api_v3_chat_appearance.sql 和 20261112_appearance_shop.sql。
-- 部署前备份上述表。以下使用默认 symphony_ 前缀，若已更改须同步替换。
-- DDL 有元数据锁且会隐式提交。重复执行保留玩家选择、已有租期和运营调整的报价。
SET @packet_skin_ddl = IF(EXISTS (
  SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
    AND table_name = 'symphony_user_chat_appearance' AND column_name = 'redPacketSkinId'
), 'DO 0', 'ALTER TABLE `symphony_user_chat_appearance` ADD COLUMN `redPacketSkinId` VARCHAR(32) NOT NULL DEFAULT ''classic''');
PREPARE packet_skin_step FROM @packet_skin_ddl;
EXECUTE packet_skin_step;
DEALLOCATE PREPARE packet_skin_step;

START TRANSACTION;
INSERT IGNORE INTO `symphony_appearance_product` (oId,price7,price30,enabled,revision) VALUES
    ('red-packet-pet-momota',128,0,1,1),
    ('red-packet-pet-hexiaotun',128,0,1,1),
    ('red-packet-pet-yubingmiao',128,0,1,1),
    ('red-packet-sakura-letter',256,0,1,1),
    ('red-packet-sakura-moon',256,0,1,1);
COMMIT;
