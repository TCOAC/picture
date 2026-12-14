-- 已有数据库的一次性升级：把旧版默认空间容量调整为 1000 MB（专业）和 10000 MB（旗舰）。
-- 只更新容量仍等于旧默认值的行，用户已手工调整过的空间不受影响。
UPDATE space
SET maxSize = 1000 * 1024 * 1024
WHERE spaceLevel = 1
  AND maxSize = 1024 * 1024 * 1024
  AND isDelete = 0;

UPDATE space
SET maxSize = 10000 * 1024 * 1024
WHERE spaceLevel = 2
  AND maxSize = 10240 * 1024 * 1024
  AND isDelete = 0;
