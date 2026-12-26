# 圣光之城 · 自写插件

Minecraft 服务器「圣光之城」用到的自写插件、部署脚本和给第三方插件打的补丁。Paper 26.3，Java 25，Gradle 多模块工程：每个功能一个独立插件，可以单独编译、单独更新。

每个版本改了什么看 [update.md](update.md)。

## 各服

| 服 | 服务端 | 内容 |
|---|---|---|
| velocity | Velocity 4.3.1 | 代理，玩家从这里进 |
| lobby | Paper 26.3（12-24 从 26.1.2 升） | 登录大厅 |
| sky1 | Paper 26.3 | 空岛一区（BSkyBlock） |
| acid1 | Paper 26.3 | 酸岛一区（AcidIsland） |
| surv1 | Paper 26.3 | 生存一区（资源、建筑、领地、公会世界） |
| mini1 | Paper 26.3 | 小游戏服（跑酷、台球） |

## 项目结构

```
├─ sg-*/                 每个目录是一个插件（清单见下）
│   ├─ build.gradle.kts        版本号和依赖
│   └─ src/main/
│       ├─ java/pw/mc1800/sg/  代码
│       └─ resources/          plugin.yml、默认配置（config.yml 等）
├─ sg-common/            公共库：数据库连接池、文案、版本检查。打进用到它的插件，不单独安装
├─ shared/yaml/          yml 存档的安全读写，源码直接编进用到它的插件
├─ stubs/residence/      Residence 的编译用空壳，只有方法签名，不会打进插件
├─ patches/              给第三方插件打的补丁源码
├─ deploy/               部署包：配置、数据包、合并脚本、部署说明
│   ├─ surv1/ sky1/ acid1/ mini1/   按区分，里面按功能或日期分
│   ├─ review_1224/            12-24 整体检查的修复和汉化
│   ├─ tower_v1/ tower_v2/     杀戮尖塔的场地和怪物生成脚本
│   └─ skills_v2/ skin_1223/ log_1223/ title/ …   几个区共用的
├─ build.gradle.kts      所有模块共用的编译设置
├─ settings.gradle.kts   模块列表，加新插件要在这里加一行
├─ gradle.properties     Paper 版本和依赖版本
├─ README.md
└─ update.md             更新日志
```

用到 `sg-common` 的：SG-Board、SG-Guild、SG-Mini、SG-Rank、SG-Shop、SG-Title。
用到 `shared/yaml` 的：SG-Abyss、SG-Board、SG-PvE、SG-Qiugou、SG-Quest、SG-RPG、SG-Surv、SG-Taoyuan、SG-Yewai、SG-Yu、SG-Gengxin、SG-Choujiang。

## 自写插件

「数据」一栏写玩家数据存在哪；没写的不存数据。

### 各区通用

| 插件 | 功能 | 装在 | 数据 | 主要指令 |
|---|---|---|---|---|
| SG-Chat | 聊天和私聊改用系统消息，离线客户端收消息不卡 | 全部 Paper 服 | | `/msg` `/r`（没装 EssentialsX 的服） |
| SG-ChunkFix | 自动救活生成到一半卡死的区块（Paper 的 bug，修好后可删） | 生存 | — | `/sgchunk` |
| SG-Stall | 主线程卡住超过 5 秒时记下所有线程和锁 | 生存 | — | — |
| SG-Hub | 菜单物品、大厅道具和保护、进服标题、小贴士、聊天格式 | 全部 Paper 服 | | `/sghub` |
| SG-Log | 控制台只看玩家行为，刷屏日志静默，密码打码 | 全部 Paper 服 | | `sglog all / quiet` |
| SG-Title | 全服称号，部分称号带效果 | 全部 Paper 服 | 全服库 `sg_global` | `/chenghao` |
| SG-Rank | 军衔：PVP 击杀攒经验，16 级，全服共用 | 大厅、三个玩法区 | 全服库 `sg_global` | `/rank` `/junxian` |
| SG-Skin | 读 LittleSkin 同名角色的皮肤，交给 SkinsRestorer 显示 | 代理 | | `/pifu` |

### 玩法区（空岛、酸岛、生存一区）

| 插件 | 功能 | 装在 | 数据 | 主要指令 |
|---|---|---|---|---|
| SG-Shop | 系统回收、系统商店、付费飞行、限时增益 | 三区 | 本区库 | `/huishou` `/shangdian` `/feixing` |
| SG-Sign | 每日签到，连续签到奖励递增 | 三区 | `data.yml` | `/qd` |
| SG-RPG | 刷怪奖励、战利品兑换装备、宝石镶嵌（目前只有生存一区）、神器、技能券、世界 BOSS | 三区 | yml | `/dh` |
| SG-PvE | 杀戮尖塔：连杀、悬赏、词缀、图鉴、首领机制 | 三区 | `data.yml` | `/xs` `/tujian` |
| SG-Quest | 任务树、远征悬赏、地皮评选、钓鱼大赛、每日委托、藏宝图（各区可单独开关） | 三区 | `data/` 每人一个 yml | `/renwu` `/yz` `/px` `/dy` `/wt` `/cbt` |
| SG-Carry | 抱生物的保护和中文名，配合 ClickMobs | 三区 | | `/sgcarry` |
| SG-IceWater | 打碎冰留水、免费附魔台、铁块电梯、金币榜 | 三区 | | `/baltop` |
| SG-Guild | 公会、公会地、等级增益、周目标、公会宴 | 空岛、生存 | 本区库 + `weekly.yml` | `/g` `/公会` |
| SG-Abyss | 深渊之塔：随机场景、祝福三选一 | 空岛、生存 | `data.yml` | `/shenyuan` |
| SG-Qiugou | 求购：预扣货款，卖家交货拿钱 | 空岛、生存 | `orders.yml` | `/pm buy` |
| SG-Respawn | 在主城等世界死亡时回自己的岛 | 空岛、酸岛 | | |
| SG-Island | 岛屿设置里加「幻翼生成」开关 | 空岛 | BentoBox | |
| SG-Thirst | 口渴值 | 酸岛 | 玩家身上 | `/shuifen` |

### 生存一区和小游戏服专用

| 插件 | 功能 | 装在 | 数据 | 主要指令 |
|---|---|---|---|---|
| SG-Surv | 演武场、资源世界复活和定时重置、随机传送 | 生存 | `data.yml` | `/rtp` `/yanwu` `/jianzhu` |
| SG-Board | 主城告示亭：租牌子给店铺打广告 | 生存 | 本区库 | `/ggl` |
| SG-Lingdi | 领地面板、地皮面板、领地飞行 | 生存 | | `/ldgl` `/dpgl` |
| SG-Visit | 随机参观别人的公开地皮，清理路面下的草径 | 生存 | | `/guangdipi` |
| SG-Taoyuan | 共建桃花源（交材料一截一截盖主城建筑）、农夫厨房（做菜、每日订单）、酒坊加成、万物图鉴、温泉、每月主题 | 生存 | `state.yml` | `/gongjian` `/chufang` `/jiufang` `/zhenbao` |
| SG-Yu | 各水域不同的钓鱼加成、40 种鱼、鱼类图鉴、鱼王榜 | 生存 | `codex.yml` | `/yutu` `/yuwang` |
| SG-Yewai | 资源世界的野外精英、随机事件、遗迹宝箱、陨石空投、探索图鉴（遗迹的建筑靠 BetterStructures） | 生存 | `codex.yml` | `/yewai` |
| SG-Choujiang | 抽奖：金币或活动券，90 次保底，每 30 天换一期 | 生存 | `state.yml`、`logs/` | `/choujiang` |
| SG-Zhuangxiu | 盔甲架摆姿势、头颅杂货铺（坐下、躺下靠 GSit） | 生存 | | `/zahuo` |
| SG-Gengxin | 进服告诉回来的玩家错过了什么更新，更新日志书 | 生存 | `state.yml` | `/gengxin` |
| SG-ResTool | 控制台按坐标建服务器领地，只在搭建时用 | 生存 | | `/sgres` |
| SG-Mini | 跑酷记录、台球胜场 | 小游戏 | 库 `sg_mini1` | `/pk` `/back` `/zc` |

酸岛的 SG-Quest 还是 1.0.4，没跟着升，升之前要单独测。

## 编译

需要 JDK 25。

```bash
./gradlew build              # 全部，带单元测试；Windows 用 gradlew.bat
./gradlew :sg-shop:build     # 只编一个
```

成品在 `sg-*/build/libs/`，文件名带版本号。

- 改了哪个插件，就升它 `build.gradle.kts` 里的 `version`，并在 `update.md` 加一节。
- 编译按 `gradle.properties` 里的 Paper 26.1.2 接口，26.3 上能直接用。要用 26.3 新增的内容再改 `paperVersion`、`paperApiVersion`。
- 用到 Residence 的新方法时，照真 jar 的签名在 `stubs/residence` 里补一个。

## 部署

1. 新 jar 放进该服的 `plugins/update/`，**文件名要和 `plugins/` 里现有的那个一样**，重启时自动换上。线上文件名里的版本号常常是旧的，真实版本看 `/version 插件名`。
2. 配置不整份覆盖，线上有手工改过的地方。用 `deploy/` 里的合并脚本，先带 `--check` 看要改什么，脚本会自动备份。
3. 用数据库的插件，在 `plugins/<插件>/config.yml` 的 `database` 段填密码，表会自动建。
4. 玩家看得到的改动，同时往 `plugins/SG-Gengxin/updates/` 放一个新 yml（目前只有生存一区），写法见 `sg-gengxin/src/main/resources/updates/README.txt`。

### 容易踩的坑

- SG-Guild 的 `softdepend` 不能写 AuraSkills 和 BentoBox：会和 `loadbefore: Multiverse-Core` 成环，服务端有时起不来。
- SG-RPG 用反射调 SG-Shop 的 `Recycler`、`Catalog`、`Settings`，改这几个类的方法签名时，要一起改 SG-RPG 的 `ShopBridge`。
- PlaceholderAPI 变量前缀不能带下划线，所以是 `%sgrank_…%`、`%sgguild_…%`。
- 日志里出现「读不出来，原文件已另存为 …broken-…」，说明存档坏了：先停服，用另存的那份修好再开。
- 所有玩家在后端看到的 IP 都一样，新插件里按 IP 判断的限制要关掉。

### 别放进仓库

本仓库是公开的。数据库和 RCON 密码、线上完整配置、玩家数据、付费插件的 jar 都不要提交。示例配置里的密码写 `CHANGE_ME`。

## 打过补丁的第三方插件

| 插件 | 改了什么 | 源码 |
|---|---|---|
| X-Clearlag 1.8-sgfix3（扫地娘） | 不再把 Paper 误判成 Folia；修扫描数量溢出；加空的 bStats 类 | `patches/x-clearlag`、`deploy/xclearlag-stub` |
| DummyPool 1.0.4-sg4（台球） | 控制台建桌、离桌指令；提示只发给桌边的人；球杆能正常出杆 | `deploy/mini1/dummypool-1.0.4-sg4.patch` |
| MagicCobblestoneGenerator 2.10.1（刷石机） | 购买确认从聊天框改成界面 | `patches/magiccobblestonegenerator` |

## 第三方插件清单

版本是 2026-12-24 凌晨在线上读到的。「三区」指空岛、酸岛、生存一区。jar 不放在仓库里，要用去来源下载。

| 插件 | 版本 | 用途 | 装在 | 来源 |
|---|---|---|---|---|
| LuckPerms | 5.5.71 | 权限 | 全部 | Modrinth |
| SkinsRestorer | 15.12.6 | 皮肤 | 全部 | Modrinth |
| AuthMe | 6.0.1-b2770 | 登录注册 | 大厅 | Modrinth（AuthMeReloaded） |
| AuthMeVelocity | 4.3.0 | 登录状态同步到代理 | 代理、大厅 | Modrinth |
| ViaVersion / ViaBackwards | 代理 5.12.3；三区 5.13.1 快照 / 5.13.0 | 不同版本的客户端都能进 | 代理、三区 | Modrinth |
| PlaceholderAPI | 2.12.3 | 变量 | 全部 Paper 服 | Modrinth |
| TAB | 6.2.1 | 玩家列表、侧边栏 | 全部 Paper 服 | Modrinth |
| DecentHolograms | 2.10.2 | 悬浮字 | 全部 Paper 服 | Modrinth |
| zMenu | 1.1.2.1 | 菜单 | 全部 Paper 服 | Modrinth |
| FancyNpcs | 2.12.1 | NPC | 大厅、三区 | Modrinth |
| Vault（VaultUnlocked） | 2.20.3 | 经济接口 | 三区、小游戏 | Modrinth |
| Multiverse-Core | 5.8.2 | 多世界 | 三区、小游戏 | Modrinth |
| VoidGen | 2.3.9 | 虚空世界 | 三区、小游戏 | Modrinth |
| WorldEdit | 7.4.6 | 建筑工具 | 三区、小游戏 | Modrinth |
| OpenEco | 1.8.0 快照 | 金币 | 三区 | Modrinth |
| EssentialsX（含 Spawn） | 2.22.1-dev+29 | 传送、家、私聊等基础指令 | 三区 | Modrinth |
| AuraSkills | 2.4.0 | 技能 | 三区 | Modrinth |
| MythicMobs | 5.14.0 快照 | 自定义怪物 | 三区 | Modrinth |
| CoreProtect | 25.0 | 方块和物品记录、回滚 | 三区 | Modrinth |
| QuickShop-Hikari | 6.3.0.4 | 箱子商店 | 三区 | Modrinth |
| zAuctionHouse | 4.0.1.6 | 拍卖行 | 三区 | Modrinth |
| MarriageMaster | 2.9.4 | 结婚 | 三区 | 作者发布页 |
| ClickMobs | 1.3.1 | 抱生物 | 三区 | Modrinth |
| Scythe | 6.1.0 | 右键收割 | 三区 | Modrinth |
| X-Clearlag | 1.8-sgfix3 | 扫地娘，清掉落物 | 三区 | GitHub 上游 + 本仓库补丁 |
| BentoBox | 3.26.0 | 空岛框架 | 空岛、酸岛 | Modrinth |
| 　BSkyBlock | 1.21.0 | 空岛玩法 | 空岛 | BentoBox 附加包 |
| 　AcidIsland | 2.1.2 | 酸岛玩法 | 酸岛 | BentoBox 附加包 |
| 　Biomes / Challenges / Level | 2.4.2 / 1.9.0 / 2.33.0 | 群系、任务、岛屿等级 | 空岛、酸岛 | BentoBox 附加包 |
| 　Limits / Upgrades / Warps | 1.33.2 / 1.0.5 / 1.19.2 | 数量上限、扩岛、岛屿传送 | 空岛、酸岛 | BentoBox 附加包 |
| 　MagicCobblestoneGenerator | 2.10.1 | 刷石机 | 空岛、酸岛 | BentoBox 附加包 + 本仓库补丁 |
| Residence | 6.0.4.2 | 领地 | 生存 | 作者 Zrips 发布页（付费） |
| CMILib | 1.6.1.5 | Residence 的前置 | 生存 | 作者 Zrips 发布页 |
| QuickShop 领地兼容 | 6.3.0.4 | 领地里开箱子商店 | 生存 | QuickShop-Hikari 附加包 |
| PlotSquared | 7.6.1 | 地皮 | 生存 | IntellectualSites 发布页 |
| Insights | 6.23.1 | 每区块漏斗上限 | 生存 | Modrinth |
| ChunkSpawnerLimiter | 5.1.0 | 每区块生物上限 | 生存 | Modrinth |
| Multiverse-NetherPortals | 5.1.0 | 下界门对应到哪个世界 | 生存 | Modrinth |
| DummyPool | 1.0.4-sg4 | 台球 | 小游戏 | Modrinth + 本仓库补丁 |
