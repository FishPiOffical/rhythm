-- MySQL 8.4；先完成家园技能与九境历练迁移。以下使用默认 symphony_ 前缀。
-- 备份后在业务库低峰执行，ALTER TABLE 会取得元数据锁。历史技能经验均作为主动养成。
-- 待领奖励保留原内容，扩容以携带首领先前锁定的宠物身份、课业与实际作战战报。
SET @pet_practice_ddl = IF(EXISTS (
  SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
    AND table_name = 'symphony_cultivation_reward' AND column_name = 'lootJson' AND data_type = 'varchar'
), 'ALTER TABLE symphony_cultivation_reward MODIFY COLUMN lootJson TEXT NOT NULL', 'DO 0');
PREPARE pet_practice_step FROM @pet_practice_ddl;
EXECUTE pet_practice_step;
DEALLOCATE PREPARE pet_practice_step;

SET @pet_practice_ddl = IF(EXISTS (
  SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
    AND table_name = 'symphony_pet_skill' AND column_name = 'practiceExperience'
), 'DO 0', 'ALTER TABLE symphony_pet_skill ADD COLUMN practiceExperience INT NOT NULL DEFAULT 0');
PREPARE pet_practice_step FROM @pet_practice_ddl;
EXECUTE pet_practice_step;
DEALLOCATE PREPARE pet_practice_step;

CREATE TABLE IF NOT EXISTS symphony_cultivation_pet_practice (
  oId CHAR(64) NOT NULL PRIMARY KEY,
  userId VARCHAR(19) NOT NULL,
  petId VARCHAR(19) NOT NULL,
  earnedAt BIGINT NOT NULL,
  receiptJson VARCHAR(2048) NOT NULL,
  KEY idx_cultivation_pet_practice_owner_pet (userId,petId,earnedAt)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
