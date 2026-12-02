-- 首先安装修仙与游园币钱包。MySQL 8.4 / InnoDB，使用非默认表前缀时替换 symphony_。
CREATE TABLE IF NOT EXISTS symphony_cultivation_print (
  oId VARCHAR(36) NOT NULL PRIMARY KEY,
  ownerId VARCHAR(19) NOT NULL,
  sourceId VARCHAR(36) NOT NULL,
  pageJson VARCHAR(2048) NOT NULL,
  frameStyle VARCHAR(8) NOT NULL,
  inscription VARCHAR(8) NOT NULL,
  signedPrint INT NOT NULL,
  received INT NOT NULL,
  madeAt BIGINT NOT NULL,
  UNIQUE KEY uk_cultivation_print_owner_source (sourceId,ownerId),
  KEY idx_cultivation_print_album (ownerId,madeAt)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
