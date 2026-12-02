-- 修仙立绘款式为账号偏好。未设置时读取为男款，无需回填已有用户。
-- 默认 symphony_ 前缀，使用自定义前缀的安装请对应替换。
CREATE TABLE IF NOT EXISTS symphony_cultivation_portrait (
  oId VARCHAR(19) NOT NULL PRIMARY KEY,
  variant VARCHAR(6) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
