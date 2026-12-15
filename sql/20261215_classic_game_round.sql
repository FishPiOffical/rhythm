-- 前置：游园币钱包及流水已迁移。停止旧版开新局，旧对局在旧节点按积分结清后再切换。
-- 旧积分流水仅供历史榜单、首奖判重和贪吃蛇均价读取，不抵扣、不返还、不换币。
-- 回滚前同样先结清游园币对局，保留本表及钱包流水，禁止重发或将旧版直接混跑。
CREATE TABLE IF NOT EXISTS symphony_classic_game_round (
  oId VARCHAR(64) NOT NULL PRIMARY KEY,
  userId VARCHAR(19) NOT NULL,
  opponentId VARCHAR(19) NOT NULL DEFAULT '',
  gameType INT NOT NULL,
  score INT NOT NULL,
  entryFee INT NOT NULL,
  award INT NOT NULL,
  outcome VARCHAR(24) NOT NULL DEFAULT '',
  passTime BIGINT NOT NULL,
  startedAt BIGINT NOT NULL,
  settledAt BIGINT NOT NULL,
  KEY idx_classic_owner_game (userId, gameType, startedAt),
  KEY idx_classic_rank (gameType, settledAt, userId, score, passTime),
  KEY idx_classic_opponent (opponentId, gameType, settledAt)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
