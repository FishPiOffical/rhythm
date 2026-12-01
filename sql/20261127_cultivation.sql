-- 修仙基础迁移，适用 MySQL 8.4 / InnoDB、utf8mb4 / utf8mb4_0900_ai_ci。
-- 首次安装也须在本脚本之后执行 sql/20261201_cultivation_draw_results.sql 、sql/20261201_cultivation_ranking.sql 和 sql/20261201_cultivation_atelier.sql，再启动当前服务。
-- 使用当前业务库的连接执行。以下采用默认 symphony_ 前缀；自定义前缀需整体替换并核对。
-- 部署前备份数据库并确认可恢复，先执行迁移再启用新版服务。DDL 自动提交，不能整批回滚。
-- 表创建会取得元数据锁，宜在低峰执行。若中途失败，核对报错和已建表结构后重跑。
-- 既有魔兽表的 VARCHAR 贡献列会扩至 TEXT 并保留战斗进度。其余同名表需检查原结构。
-- 修仙角色属于账号，原有游园币和宠物继续使用各自的存储。
CREATE TABLE IF NOT EXISTS symphony_cultivation_player (
  oId VARCHAR(19) NOT NULL PRIMARY KEY,
  stateJson MEDIUMTEXT NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS symphony_cultivation_monster (
  `oId` VARCHAR(12) NOT NULL PRIMARY KEY,
  `generation` INT NOT NULL,
  `hp` INT NOT NULL,
  `respawnAt` BIGINT NOT NULL,
  `damageJson` TEXT NOT NULL,
  KEY idx_cultivation_monster_spawn (respawnAt)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 装备快照随参与者保存。当前世代可能已有贡献，扩容保留原值。
SET @cultivation_damage_ddl = IF(EXISTS (
  SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
    AND table_name = 'symphony_cultivation_monster' AND column_name = 'damageJson' AND data_type = 'varchar'
), 'ALTER TABLE symphony_cultivation_monster MODIFY COLUMN damageJson TEXT NOT NULL', 'DO 0');
PREPARE cultivation_damage_step FROM @cultivation_damage_ddl;
EXECUTE cultivation_damage_step;
DEALLOCATE PREPARE cultivation_damage_step;

CREATE TABLE IF NOT EXISTS symphony_cultivation_position (
  `oId` VARCHAR(19) NOT NULL PRIMARY KEY,
  `region` INT NOT NULL,
  `tileX` INT NOT NULL,
  `tileY` INT NOT NULL,
  `seenAt` BIGINT NOT NULL,
  KEY idx_cultivation_region_seen (region,seenAt)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS symphony_cultivation_reward (
  `oId` VARCHAR(64) NOT NULL PRIMARY KEY,
  `actor` VARCHAR(19) NOT NULL,
  `realm` INT NOT NULL,
  `earnedAt` BIGINT NOT NULL,
  `lootJson` VARCHAR(512) NOT NULL,
  KEY idx_cultivation_actor_reward (actor,earnedAt,oId)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 生产奖励时占用击杀或探索当日额度；待领奖励可在以后的自然日领取。
CREATE TABLE IF NOT EXISTS symphony_cultivation_daily (
  `oId` VARCHAR(30) NOT NULL PRIMARY KEY,
  `normal` INT NOT NULL DEFAULT 0,
  `elite` INT NOT NULL DEFAULT 0,
  `explore` INT NOT NULL DEFAULT 0
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS symphony_cultivation_guild (
  `oId` VARCHAR(19) NOT NULL PRIMARY KEY,
  `name` VARCHAR(32) NOT NULL,
  `theme` INT NOT NULL,
  `members` INT NOT NULL,
  KEY idx_cultivation_guild_directory (members,oId)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 九张地图各一只普通魔兽和一只精英。重复执行保留正在进行的战斗。
INSERT IGNORE INTO symphony_cultivation_monster (oId,generation,hp,respawnAt,damageJson) VALUES
  ('0:normal',0,0,0,'{}'),
  ('0:elite',0,0,0,'{}'),
  ('1:normal',0,0,0,'{}'),
  ('1:elite',0,0,0,'{}'),
  ('2:normal',0,0,0,'{}'),
  ('2:elite',0,0,0,'{}'),
  ('3:normal',0,0,0,'{}'),
  ('3:elite',0,0,0,'{}'),
  ('4:normal',0,0,0,'{}'),
  ('4:elite',0,0,0,'{}'),
  ('5:normal',0,0,0,'{}'),
  ('5:elite',0,0,0,'{}'),
  ('6:normal',0,0,0,'{}'),
  ('6:elite',0,0,0,'{}'),
  ('7:normal',0,0,0,'{}'),
  ('7:elite',0,0,0,'{}'),
  ('8:normal',0,0,0,'{}'),
  ('8:elite',0,0,0,'{}');

-- 驿站邀请由发起人持有，受邀人确认后双方各收藏同一张路线画页。
CREATE TABLE IF NOT EXISTS symphony_cultivation_trip_invite (
  oId VARCHAR(19) NOT NULL PRIMARY KEY,
  peer VARCHAR(19) NOT NULL,
  ticket VARCHAR(36) NOT NULL,
  expiresAt BIGINT NOT NULL,
  accepted INT NOT NULL,
  pageJson VARCHAR(1024) NOT NULL,
  UNIQUE KEY idx_cultivation_trip_ticket (ticket),
  KEY idx_cultivation_trip_peer (peer,accepted,expiresAt)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 积分商店永久权益记在修仙角色存档。改价时在同一次更新中递增 revision。
CREATE TABLE IF NOT EXISTS symphony_cultivation_price (
  oId VARCHAR(32) NOT NULL PRIMARY KEY,
  price INT NOT NULL,
  revision INT NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT IGNORE INTO symphony_cultivation_price (oId,price,revision) VALUES
  ('tide-sword',512,1), ('rain-robe',1280,1), ('tide-seal',4096,1),
  ('fisher',896,1), ('leaf-dye',128,1), ('rose-dye',128,1);

-- 北京时间实际入账日的修仙资源变动。切换时停旧版写入，再执行本迁移并启动新版。
-- 旧存档继续使用原余额；统计起点只初始化一次，历史流水不回填。
CREATE TABLE IF NOT EXISTS symphony_cultivation_economy (
  oId VARCHAR(80) NOT NULL PRIMARY KEY,
  bookDay VARCHAR(10) NOT NULL,
  realm INT NOT NULL,
  source VARCHAR(32) NOT NULL,
  direction VARCHAR(8) NOT NULL,
  stones BIGINT NOT NULL DEFAULT 0,
  herb BIGINT NOT NULL DEFAULT 0,
  beast BIGINT NOT NULL DEFAULT 0,
  dew BIGINT NOT NULL DEFAULT 0,
  grit BIGINT NOT NULL DEFAULT 0,
  marrow BIGINT NOT NULL DEFAULT 0,
  legacyMain BIGINT NOT NULL DEFAULT 0,
  ordinary BIGINT NOT NULL DEFAULT 0,
  fine BIGINT NOT NULL DEFAULT 0,
  rare BIGINT NOT NULL DEFAULT 0,
  perfect BIGINT NOT NULL DEFAULT 0,
  firstAt BIGINT NOT NULL,
  KEY idx_cultivation_economy_day (bookDay,realm,source,direction)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT IGNORE INTO symphony_cultivation_economy (oId,bookDay,realm,source,direction,firstAt)
VALUES ('coverage','',-1,'coverage','meta',CAST(UNIX_TIMESTAMP(CURRENT_TIMESTAMP(3))*1000 AS UNSIGNED));
