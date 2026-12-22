# 圣光之城 · 自写插件

Paper 26.1.2（Java 25）插件，Gradle 多模块工程。每个功能一个独立插件，互不依赖，公共代码 `sg-common` 打进各自的 jar。

| 插件 | 功能 | 数据库 | 装在哪 |
|---|---|---|---|
| `SG-Rank` | 军衔：PVP 世界击杀攒经验，16 级（列兵→海陆空大元帅），LuckPerms 前缀，全服晋升广播 | `sg_global`（全服共用） | 有 PVP 世界的区（空岛一区） |
| `SG-Guild` | 公会 + 公会岛（只有指令，没有 GUI） | 本区库 `sg_sky1` | 每个区一份 |
| `SG-Hub` | 大厅与游玩体验：Shift+F 菜单、大厅道具与保护、进服标题、动作栏小贴士、聊天格式 | 不用数据库 | 大厅 + 每个区（用配置开关功能） |
| `SG-Sign` | 个人每日签到：连续签到递增奖励（封顶 30 天）、上线聊天提醒带可点击按钮、30 天日历界面 | 插件目录 `data.yml` | 每个区一份 |
| `SG-Shop` | 系统回收（个人递减价 + 全服动态价 + 异常自动停收，`/huishou`）、系统商店（`/shangdian`，含刷怪笼、限时增益）、岛上付费飞行（`/feixing`）、新号在线时长门槛、同 IP 转账拦截。设计：项目文件 `设计/金融经济架构-v2.md` | 本区库 `sg_sky1`（`sg_shop_*`） | 每个空岛区一份（飞行要 BentoBox） |
| `SG-Artifact` | 神器 | — | **后续再做**（见文末待办） |

设计稿：项目文件 `设计/自写插件设计-公会军衔神器.md`。

## 编译

需要 JDK 25。

```bash
./gradlew build          # Windows 用 gradlew.bat build
```

产物：`sg-rank/build/libs/SG-Rank-1.0.2.jar`、`sg-guild/build/libs/SG-Guild-1.0.2.jar`、`sg-hub/build/libs/SG-Hub-1.0.0.jar`。

1.0.2：变量前缀改为 `sgrank_` / `sgguild_`（PlaceholderAPI 的标识符不能带下划线，原来的 `sg_rank_` 解析不了）。1.0.1 新增排行榜变量（悬浮字用）：`%sgrank_top_name_N%` `%sgrank_top_rank_N%` `%sgrank_top_exp_N%`，`%sgguild_top_name_N%` `%sgguild_top_funds_N%` `%sgguild_top_members_N%`（N=1~10），以及聊天用 `%sgguild_chat_tag%`（没有公会时为空）。

升级 MC 版本：只改 `gradle.properties` 里的 `paperVersion` / `paperApiVersion`，重新编译。

## 部署到空岛一区

### 1. 数据库

用项目文件里的 `配置/v1-代理与大厅/mysql/init.sql`（已加上 `sg_global` 库和授权）。已经执行过旧版的话，补执行：

```sql
CREATE DATABASE IF NOT EXISTS sg_global DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
GRANT ALL PRIVILEGES ON sg_global.* TO 'shengguang'@'localhost';
FLUSH PRIVILEGES;
```

表不用手动建：插件第一次启动时自动建（`sg_rank_*`、`sg_guild_*`）。

### 2. 前置插件（空岛一区）

| 插件 | 必需？ | 用途 |
|---|---|---|
| VaultUnlocked（或 Vault）+ OpenEco | SG-Guild 必需 | 创建公会、捐献扣金币 |
| LuckPerms | SG-Rank 建议 | 军衔前缀写进权限系统，TAB/聊天显示 |
| PlaceholderAPI | 可选 | `%sgrank_*%`、`%sgguild_*%` 变量 |
| Multiverse-Core + VoidGen | SG-Guild 必需 | 建 `pvp` 世界和虚空的 `gonghui` 公会世界（命令见 `配置/v1-空岛一区/sky1/worlds/命令.md`） |
| WorldEdit / FAWE | 可选 | 用 schematic 做初始公会岛；没装就生成内置 15 格小圆岛 |

MySQL 驱动由 Paper 按 `plugin.yml` 的 `libraries` 自动从 Maven 中央仓库下载（第一次启动要能上网）。

### 3. 放 jar、改配置

1. 把两个 jar 放进 `sky1/plugins/`，启动一次生成配置后关服。
2. 改 `plugins/SG-Rank/config.yml` 和 `plugins/SG-Guild/config.yml` 的 `database.password`（和 init.sql 里设的一样）。
3. 跨区晋升广播：Velocity 的 `velocity.toml` 要有 `bungee-plugin-message-channel = true`（v1 配置包里默认就是开的）。不开也能用，只是广播只在本区。
4. 再启动，控制台看到下面几行就是装好了：
   - `[SG-Rank] ...`（无报错）
   - `[SG-Guild] 已加载 0 个公会、0 名成员、0 块公会地`
   - 如果提示「找不到公会世界 gonghui」，先按命令.md 建世界再重启。

### 4. 上线后手动验收（设计稿 4.6 / 5.7）

- 两个号在 `pvp` 世界互杀：击杀方 +10，被杀方 -3；10 分钟内再杀同一人不加。（新号保护：被杀者在本服累计在线不足 30 分钟不给经验，测试时可在配置里把 `newbie-protect-minutes` 设成 0。）
- `/rank admin set <玩家> 50`：前缀变成「上等兵」并全服广播。
- `/g create 测试`（扣 20000）：自动分到 50×50 公会岛并传送上去；`/g donate 20000` → `/g land buy` → `/g confirm` 扩到 100×100。
- 外人在公会岛上不能拆、不能开箱子；岛外谁都不能建。

## 指令速查

**军衔** `/rank`、`/rank info <玩家>`、`/rank top [页]`、`/rank admin set|add <玩家> <经验>`、`/rank admin reload`

**公会**（`/g` 或 `/公会`）`create` `invite` `accept` `deny` `leave` `kick` `role` `transfer` `disband` `rename` `confirm` `donate` `upgrade` `signin` `land [buy]` `home` `sethome` `c [消息]` `info` `list` `top [funds|members|land]` `notice` `ff` `build`，管理员 `/g admin disband|funds|land|tp|reload`

权限：`sg.rank.use`、`sg.rank.admin`、`sg.guild.use`、`sg.guild.create`、`sg.guild.admin`、`sg.guild.bypass`（公会世界无视保护）。

## 和设计稿不一样的地方

- 公会格子中心 = 格子号 × 1024 **+ 256**（2026-12-03 公会岛满级改为 500×500 后从 512 加大到 1024），每块公会岛仍然只在一个 region 文件里，满级岛之间隔 500 多格。
- 创建公会免费送 50×50 公会岛（1.0.4 起）；档位 50→500 每 50 一档，公会等级 1~5 对应边长上限 100/200/300/400/500。
- 解散 7 天后的清空：在游戏里分批把方块设成空气（每 tick 2 万格），不删 region 文件（世界由 Multiverse 加载着，删文件不安全）。清完才释放格子。
- 军衔新号保护用的是被杀者「在本服的累计在线时长」（游戏自带统计）。
- 被防刷规则拦下的击杀，被杀方照样扣经验、计死亡数。
- 公会世界默认允许刷怪（和 `命令.md` 一致），要关就设 `land.block-monster-spawn: true`。
- 签到给的公会资金不算进「累计捐献」排行。
- 公会标签（tag）只在数据库留了字段，第一版没有设置指令，变量 `%sgguild_tag%` 先显示公会名。

## 待办

- [ ] **SG-Artifact 神器**（2026-12-02 用户定：先不做，优先部署）。草稿代码存档在项目文件 `代码存档/sg-artifact-草稿-2026-12-02.tar.gz`。
- [ ] 公会 GUI、QuickShop 箱子商店对外人放行。
- [ ] 还没在真服务器上跑过，上线前按上面的验收步骤过一遍。
