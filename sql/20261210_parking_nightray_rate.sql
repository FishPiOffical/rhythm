-- 在 20261118_api_v3_parking_social.sql 之后执行。
-- 已保存的 90 币费率同步至 105，售价、在售状态和其他车辆保持原样。
-- 回滚须核对后续运营改价与停车记录，不能直接反向批量更新。
UPDATE symphony_parking_catalog
SET settings = JSON_SET(settings, '$.nightray.rate', 105),
    version = version + 1
WHERE oId = 'catalog'
  AND JSON_EXTRACT(settings, '$.nightray.rate') = CAST('90' AS JSON);
