-- 停用空岛任务里原来的 5 个每日委托（粮仓、木材、渔获、讨伐、矿石），换成 SG-Quest 的每日委托，免得拿两份。
-- 在本区的库（sg_sky1）里、停服时执行：开着服改会被插件写回。先 mysqldump 备份 bb_challenge。
-- 应该改到 5 行。还原：把下面的 'false' 改成 'true' 再执行一次。
UPDATE bb_challenge
SET json = JSON_SET(json, '$.deployed', JSON_EXTRACT('false', '$'))
WHERE JSON_UNQUOTE(JSON_EXTRACT(json, '$.uniqueId')) IN
      ('bskyblock_d_liangcang', 'bskyblock_d_mucai', 'bskyblock_d_yuhuo', 'bskyblock_d_taofa', 'bskyblock_d_kuangshi');
SELECT JSON_UNQUOTE(JSON_EXTRACT(json, '$.uniqueId')) AS id, JSON_EXTRACT(json, '$.deployed') AS deployed
FROM bb_challenge WHERE JSON_UNQUOTE(JSON_EXTRACT(json, '$.uniqueId')) LIKE 'bskyblock\_d\_%';
