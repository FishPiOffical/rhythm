-- 在 20261217_moderation_policy.sql 之后执行；保留已有生效策略和历史版本。
-- 回退应用时保留预设及绑定；重复执行不会覆盖已保存的版本。
CREATE TABLE IF NOT EXISTS `symphony_moderation_preset` (
    `oId` varchar(19) NOT NULL,
    `presetKey` varchar(32) NOT NULL,
    `revision` bigint NOT NULL,
    `presetName` varchar(64) NOT NULL,
    `rules` mediumtext NOT NULL,
    `actorId` varchar(19) NOT NULL,
    `createdAt` bigint NOT NULL,
    PRIMARY KEY (`oId`),
    UNIQUE KEY `uk_moderation_preset_version` (`presetKey`, `revision`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `symphony_moderation_preset_settings` (
    `oId` varchar(19) NOT NULL,
    `bindings` mediumtext NOT NULL,
    PRIMARY KEY (`oId`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT INTO `symphony_moderation_preset` (`oId`, `presetKey`, `revision`, `presetName`, `rules`, `actorId`, `createdAt`)
SELECT defaults.id, defaults.presetKey, 1, defaults.presetName,
       JSON_OBJECTAGG(CONCAT(s.suggestion,'.',c.category),
          CASE defaults.presetKey
          WHEN 'review' THEN CASE
              WHEN s.suggestion = 'UNKNOWN' OR c.category = 'UNKNOWN' OR s.suggestion = 'REVIEW' THEN 'REVIEW'
              WHEN s.suggestion = 'BLOCK' AND c.category IN ('POLITICS','TERRORISM','PORNOGRAPHY','CONTRABAND') THEN 'REJECT'
              WHEN s.suggestion = 'PASS' AND c.category NOT IN ('POLITICS','TERRORISM','PORNOGRAPHY','CONTRABAND') THEN 'PASS'
              ELSE 'REVIEW' END
          WHEN 'strict' THEN CASE
              WHEN s.suggestion = 'UNKNOWN' OR c.category = 'UNKNOWN' THEN 'RETRY'
              WHEN s.suggestion <> 'PASS' OR c.category IN ('POLITICS','TERRORISM','PORNOGRAPHY','CONTRABAND') THEN 'REJECT'
              ELSE 'PASS' END
          ELSE CASE WHEN c.category IN ('POLITICS','TERRORISM','PORNOGRAPHY','CONTRABAND') THEN 'REJECT' ELSE 'PASS' END
          END), '', 0
FROM (SELECT '1' id, 'review' presetKey, '放行后复核' presetName
      UNION ALL SELECT '2', 'strict', '发布前严格审核'
      UNION ALL SELECT '3', 'category', '按分类拦截') defaults
CROSS JOIN JSON_TABLE('["PASS","BLOCK","REVIEW","UNKNOWN"]', '$[*]' COLUMNS (suggestion varchar(16) PATH '$')) s
CROSS JOIN JSON_TABLE('["NORMAL","SPAM","ADVERTISING","POLITICS","TERRORISM","ABUSE","PORNOGRAPHY","FLOOD","CONTRABAND","MEANINGLESS","UNKNOWN"]',
                     '$[*]' COLUMNS (category varchar(16) PATH '$')) c
GROUP BY defaults.id, defaults.presetKey, defaults.presetName
ON DUPLICATE KEY UPDATE `revision` = `symphony_moderation_preset`.`revision`;

INSERT INTO `symphony_moderation_preset_settings` (`oId`, `bindings`)
SELECT CAST(policy.revision AS CHAR), JSON_OBJECTAGG(s.scene,
       JSON_OBJECT('presetKey', CASE WHEN JSON_CONTAINS_PATH(policy.rules, 'one', CONCAT('$.',s.scene)) = 1
                   THEN 'legacy' ELSE s.presetKey END,
                   'revision', CASE WHEN JSON_CONTAINS_PATH(policy.rules, 'one', CONCAT('$.',s.scene)) = 1 THEN 0 ELSE 1 END))
FROM `symphony_moderation_policy` policy
CROSS JOIN JSON_TABLE('[{"scene":"ARTICLE_TITLE","preset":"review"},{"scene":"ARTICLE","preset":"review"},{"scene":"ARTICLE_REWARD","preset":"review"},{"scene":"COMMENT","preset":"review"},{"scene":"PARAGRAPH","preset":"review"},{"scene":"BREEZEMOON","preset":"review"},{"scene":"REPEATER","preset":"strict"},{"scene":"PET_NAME","preset":"strict"},{"scene":"REGISTRATION","preset":"category"},{"scene":"USER_NAME","preset":"category"},{"scene":"PROFILE","preset":"category"},{"scene":"CHAT_TAIL","preset":"category"}]',
                     '$[*]' COLUMNS (scene varchar(32) PATH '$.scene', presetKey varchar(32) PATH '$.preset')) s
GROUP BY policy.revision
ON DUPLICATE KEY UPDATE `oId` = `symphony_moderation_preset_settings`.`oId`;
