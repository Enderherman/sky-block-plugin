# 小游戏服 mini1（2026-12-06）

- Paper 26.3，127.0.0.1:30004。主世界 `pk_spiral` = Parkour Spiral 3（Hielke，26.3 版），
  `pk_rooms` = 100 Rooms Parkour（Kornelkoma，1.17 自动升级），主城 `zhucheng`（VoidGen 虚空 + gen_mini_hub.py 生成）。
- 插件：LuckPerms、Multiverse-Core、VoidGen、DecentHolograms、PlaceholderAPI、TAB、zMenu、WorldEdit、SG-Hub、
  SG-Mini（本仓库 sg-mini）、DummyPool 1.0.4-sg1（MIT 源码 + dummypool-1.0.4-sg1.patch：一局结束调 `sgmini poolwin`）、
  VaultUnlocked（DummyPool 需要 Vault 类）。不装 Essentials（26.3 未适配），/spawn /zc 由 SG-Mini 提供。
- 地图数据包：patch_dp.py 给 @a 加 `tag=sg_spiral`（SG-Mini 只给在这张图里的玩家打标签），@e 加 `distance=0..`，
  注释掉 `setdisplay sidebar`（和 TAB 侧边栏冲突）。
- 主城（v2 2026-12-07 收紧+加建筑）：`python3 gen_mini_hub.py out minecraft:zhucheng` → 主城命令.txt / holo.json / hub.json；
  `python3 run_cmds.py server.properties out/主城命令.txt` 走 RCON 执行；`write_holo.py` 写悬浮字。
  hub.json 的传送门/彩蛋/弹跳垫写进 SG-Mini config.yml 的 hub 段。
- 世界规则（26.3 名字）：advance_time false、advance_weather false、random_tick_speed 0、keep_inventory true；
  时间由 SG-Mini world-time 固定（主城 18000 雪夜，跑酷图 6000）。
- 已运行的服换主城：`run_hub_v2.py <服务器目录>`（同目录放 主城命令.txt holo.json hub.json write_holo.py apply_hub.py rcon.py），
  会先备份旧主城世界/悬浮字/SG-Mini 配置，再走 RCON 重建，并用 apply_hub.py 改 SG-Mini 的 hub 段后 `sgmini reload`。
