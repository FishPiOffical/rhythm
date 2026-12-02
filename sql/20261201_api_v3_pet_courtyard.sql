-- 小院布置按账号保存。旧存档空值表示免费小院，无需回填。
SET @pet_yard_ddl = IF(EXISTS (
  SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE()
    AND table_name='symphony_pet_account' AND column_name='courtyardJson'
), 'SELECT 1', 'ALTER TABLE symphony_pet_account ADD COLUMN courtyardJson VARCHAR(1024) NULL');
PREPARE pet_yard_stmt FROM @pet_yard_ddl;
EXECUTE pet_yard_stmt;
DEALLOCATE PREPARE pet_yard_stmt;
