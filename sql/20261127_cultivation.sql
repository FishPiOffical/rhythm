-- 修仙游戏完整迁移，适用 MySQL 8.4 / InnoDB、utf8mb4 / utf8mb4_0900_ai_ci。
-- 使用当前业务库的连接执行。以下采用默认 symphony_ 前缀；自定义前缀需整体替换并核对。
-- 部署前备份数据库并确认可恢复，先执行迁移再启用新版服务。DDL 自动提交，不能整批回滚。
-- 表创建会取得元数据锁，宜在低峰执行。若中途失败，核对报错和已建表结构后重跑。
-- 已有同名表不会被改造，请检查已有结构。重复执行种子保留现有战斗进度。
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
  `damageJson` VARCHAR(4096) NOT NULL,
  KEY idx_cultivation_monster_spawn (respawnAt)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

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
