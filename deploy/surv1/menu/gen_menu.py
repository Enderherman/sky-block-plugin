# 生成生存一区 zMenu 菜单：caidan.yml（总菜单）+ dipi.yml（地皮管理）
# 用法：python -X utf8 gen_menu.py <输出目录> [now|full]
#   now  = 刷怪塔/兑换/悬赏/图鉴还没装：这几个按钮点了提示「下次重启开放」
#   full = 装好 MythicMobs + SG-RPG + SG-PvE 之后
import sys, os

out = sys.argv[1]
mode = sys.argv[2] if len(sys.argv) > 2 else "now"
FULL = mode == "full"
os.makedirs(out, exist_ok=True)

def q(s):
    return '"' + s.replace('\\', '\\\\').replace('"', '\\"') + '"'

def item(key, slot, material, name, lore=(), actions=None, extra=None):
    L = [f"  {key}:", f"    slot: {slot}", "    item:", f"      material: {material}", f"      name: {q(name)}"]
    if lore:
        L.append("      lore:")
        L += [f"        - {q(x)}" for x in lore]
    if extra:
        L += ["      " + x for x in extra]
    if actions:
        L.append("    actions:")
        L += actions
    return "\n".join(L)

def cmd(*c):
    return ["      - type: close", "      - type: player-command", "        commands:"] + [f"          - {q(x)}" for x in c]

def msg(*m):
    return ["      - type: close", "      - type: message", "        messages:"] + [f"          - {q(x)}" for x in m]

def tp(world, x, y, z, yaw, text):
    return ["      - type: close", "      - type: teleport", f"        world: {world}", f"        x: {x}", f"        y: {y}",
            f"        z: {z}", f"        yaw: {yaw}", "        pitch: 0.0"] + ["      - type: message", "        messages:", f"          - {q(text)}"]

def suggest(command, text):
    # 聊天栏里出一行可点击提示，点了把指令填进输入框（填玩家名后回车）
    raw = ('{text:"' + text + '",color:"yellow",underlined:true,'
           'click_event:{action:"suggest_command",command:"' + command + '"},'
           'hover_event:{action:"show_text",value:"点我把指令填到聊天栏"}}')
    return ["      - type: close", "      - type: console-command", "        commands:",
            f"          - {q('tellraw %player% ' + raw)}"]

def soon(what):
    return msg(f"&e{what}&f 下次重启后开放，敬请期待！")

def inv(name):
    return ["      - type: inventory", f"        inventory: {q(name)}"]

# ================= 总菜单 caidan.yml =================
parts = []
parts.append("""# 生存一区总菜单（2026-12-08 重做，gen_menu.py 生成，模式 %s）。Shift+F、右键时钟或 /caidan（/cd）打开
# 第一行 签到 · 个人信息 · 回大厅
# 第二行「传送」：我的地皮 回主城 市集 附魔台 村塾 演武场(PVP) 刷怪塔(PvE)
# 第三行「交易」：/sd /hs /dh 拍卖行 悬赏板 经济指南
# 第四行「功能」：资源世界 地皮管理 军衔 技能 图鉴
# 第五行「排行 · 活动」：金币 军衔 技能 远征悬赏 建筑评选 钓鱼大赛
# 功能行 33：我的公会（zMenu gonghui.yml，从 sky1 复制改字）
# 最后一行：左下角生存任务，右下角关闭。改完 /zm reload
name: "&8圣光之城 · 生存一区"
size: 54
items:
  background:
    slots: [1,2,3,5,6,7,25,34,43,46,47,48,49,50,51,52]
    item:
      material: GRAY_STAINED_GLASS_PANE
      name: "&r"
  label_chuansong:
    slots: [9,17]
    item:
      material: LIGHT_BLUE_STAINED_GLASS_PANE
      name: "&b&l传送"
      lore:
        - "&f这一行点了就走"
  label_jiaoyi:
    slots: [18,26]
    item:
      material: YELLOW_STAINED_GLASS_PANE
      name: "&e&l交易"
      lore:
        - "&f买、卖、兑换、拍卖、悬赏"
  label_gongneng:
    slots: [27,35]
    item:
      material: LIME_STAINED_GLASS_PANE
      name: "&a&l功能"
      lore:
        - "&f资源世界、地皮、军衔、技能、图鉴、公会"
  label_paihang:
    slots: [36,44]
    item:
      material: ORANGE_STAINED_GLASS_PANE
      name: "&6&l排行 · 活动"
      lore:
        - "&f看看谁最厉害，参加活动拿奖"
  qiandao:
    slot: 0
    item:
      material: SUNFLOWER
      name: "&e&l每日签到"
      lore:
        - "&f今天：%%sgsign_signed%% &f· 已连续 &a%%sgsign_streak%% &f天"
        - "&f连续签到越久奖励越多（最多 30 天）"
        - ""
        - "&e点击打开签到日历"
    actions:
      - type: close
      - type: player-command
        commands:
          - "qd gui"
  info:
    slot: 4
    item:
      playerHead: "%%player%%"
      name: "&e&l个人信息"
      lore:
        - ""
        - "&f金币：&6%%openeco_balance_formatted%%"
        - "&f军衔：&d%%sgrank_name%% &f（经验 &a%%sgrank_exp%%&f/&a%%sgrank_next_exp%%&f）"
  lobby:
    slot: 8
    item:
      material: COMPASS
      name: "&f&l返回大厅"
      lore:
        - "&f去大厅换区或改密码"
      components:
        lodestone-tracker:
          tracked: false
        tooltip-display:
          hidden-components:
            - lodestone_tracker
    actions:
      - type: close
      - type: connect
        server: "lobby"
""" % mode)

# ---- 第二行：传送 ----
parts.append(item("dipi_home", 10, "GRASS_BLOCK", "&a&l我的地皮",
    ["&f回到自己的地皮；还没有就去建筑世界领一块（第一块免费）", "&f管理地皮在下面「功能」行的 &e地皮管理"],
    cmd("jianzhu", "p home")))
parts.append(item("spawn", 11, "BEACON", "&f&l回主城", ["&f商店、回收、拍卖、免费附魔台都在主城"], cmd("zhucheng")))
parts.append(item("shangdian", 12, "CHEST", "&6&l花园市集",
    ["&f主城东边的系统商店，各个摊位点悬浮字打开", "&f在这里回收免手续费", "", "&e点击传送到市集门口"],
    tp("zhucheng", 26.5, 65.0, 0.5, -90.0, "&e已到花园市集门口，直走尽头是回收站。")))
parts.append(item("fumo", 13, "ENCHANTING_TABLE", "&d&l免费附魔台",
    ["&f主城书院里的附魔台，书架满级，免费用", "", "&e点击传送"],
    tp("zhucheng", 0.5, 65.0, 16.5, 0.0, "&d已到书院附魔台。")))
parts.append(item("cunshu", 14, "BOOKSHELF", "&b&l村塾 · 新手指南",
    ["&f不知道怎么玩？村塾里有全部说明", "", "&e点击传送"],
    tp("zhucheng", -12.5, 65.0, 0.5, 90.0, "&b已到村塾，右键悬浮字看说明。")))
parts.append(item("yanwu", 15, "DIAMOND_SWORD", "&c&l演武场 · PVP",
    ["&f主城西边的竞技场，只有场内能 PVP", "&f击杀玩家涨军衔", "&a死亡不掉落 &f· 也可以输入 &e/yanwu", "", "&e点击传送"],
    cmd("yanwu")))
parts.append(item("shuaguai", 16, "IRON_SWORD", "&6&l分层刷怪塔 · PvE",
    ["&f8 层，越往上怪越强、掉落越值钱", "&f战利品卖给系统换金币，或 /dh 兑换装备", "&f还能涨军衔经验和战斗技能", "",
     "&a死亡不掉落 &f· 也可以输入 &e/ta", "&e点击打开电梯，选择楼层" if FULL else "&e下次重启后开放"],
    inv("ta") if FULL else soon("分层刷怪塔")))

# ---- 第三行：交易 ----
parts.append(item("sd", 19, "EMERALD", "&a&l系统商店",
    ["&f种子、建材、彩色方块、材料、功能……", "&f输入 &e/sd 名字 &f直接搜索，比如 &e/sd 陶瓦", "", "&e点击打开商店界面"], cmd("sd")))
parts.append(item("huishou", 20, "HOPPER", "&6&l系统回收",
    ["&f看看什么东西能卖多少钱，点物品直接卖", "&f在主城回收免手续费，在别处收 5%"], cmd("hs list")))
parts.append(item("duihuan", 21, "NETHERITE_SWORD", "&5&l兑换商店",
    ["&f用刷怪塔战利品 + 金币兑换猎魔 / 暗影 / 王者装备", "&f还有不可损坏的镐、辣条、闪烁、旋风棒等神器", "&f也可以输入 /dh", "",
     "&e点击打开兑换界面" if FULL else "&e下次重启后开放"],
    cmd("dh") if FULL else soon("兑换商店")))
parts.append(item("auction", 22, "GOLD_INGOT", "&e&l拍卖行", ["&f买卖其他玩家上架的物品", "&f也可以输入 /pm"], cmd("zauctionhouse")))
parts.append(item("xuanshang", 23, "PAPER", "&c&l悬赏板",
    ["&f接悬赏任务，打指定的怪拿额外奖励", "&f也可以输入 /xs", "", "&e点击打开悬赏板" if FULL else "&e下次重启后开放"],
    cmd("xs") if FULL else soon("悬赏板")))
jj = ["&f货币：&e金币 &f（新人起步 666）",
      "&a赚钱：&f挖矿 · 砍树 · 种田 · 钓鱼 · 刷怪 → &e/hs &f卖给系统",
      "&f回收价固定，卖多少都是原价",
      "&b花钱：&f系统商店 &e/sd &f· 拍卖行 &e/pm &f· 地皮 · 兑换装备",
      "&d转账：&e/pay 玩家 金额 &f（收 2% 手续费）"]
parts.append(item("jingji", 24, "BOOK", "&6&l经济指南", jj, msg(*jj, "&f在主城回收免手续费，在别处用 /hs 收 5%")))

# ---- 第四行：功能 ----
parts.append(item("ziyuan", 28, "DIAMOND_PICKAXE", "&a&l资源世界 · 随机传送",
    ["&f随机传到离出生点 1000~20000 格的野外", "&f挖矿、砍树、打怪、探险", "&c每两周（周一 4:00）重置，别在这里盖房子",
     "&f冷却 3 分钟", "", "&e点击传送"], cmd("rtp")))
parts.append(item("dipi", 29, "OAK_FENCE", "&2&l地皮管理",
    ["&f领地皮、回地皮、加好友、踢人、合并、设传送点……", "&f地皮最多 4 块：第 1 块免费，", "&f第 2/3/4 块 20,000 / 50,000 / 80,000 金", "",
     "&e点击打开"], inv("dipi")))
parts.append(item("rank", 30, "NETHERITE_HELMET", "&d&l我的军衔",
    ["&f当前：&d%sgrank_name%", "&f经验：&a%sgrank_exp%&f/&a%sgrank_next_exp%", "&f击杀 &c%sgrank_kills% &f· 阵亡 &7%sgrank_deaths%", "",
     "&fPVP 击杀、刷怪都能涨军衔经验", "&f军衔越高，技能上限越高", "", "&e点击查看详情"], cmd("rank")))
parts.append(item("skills", 31, "ENCHANTED_BOOK", "&e&l我的技能",
    ["&f挖矿、砍树、钓鱼、打怪都会涨技能等级", "&f生存一区技能经验 4 倍", "", "&e点击打开技能界面"], cmd("skills")))
parts.append(item("tujian", 32, "KNOWLEDGE_BOOK", "&b&l怪物图鉴",
    ["&f看看打过哪些怪、各自掉什么", "&f也可以输入 /tujian", "", "&e点击打开图鉴" if FULL else "&e下次重启后开放"],
    cmd("tujian") if FULL else soon("怪物图鉴")))

parts.append(item("gonghui", 33, "WHITE_BANNER", "&b&l我的公会",
    ["&f公会：&b%sgguild_name%", "&f和朋友一起在公会世界建城", "&f创建 &e/g create 名字 &f· 回公会地 &e/g home", "", "&e点击打开公会菜单"],
    inv("gonghui")))

# ---- 第五行：排行 ----
parts.append(item("baltop", 37, "GOLD_BLOCK", "&6&l金币排行", [], cmd("baltop")))
parts.append(item("ranktop", 38, "DIAMOND", "&d&l军衔排行", [], cmd("rank top")))
parts.append(item("skilltop", 39, "EXPERIENCE_BOTTLE", "&a&l技能排行",
    ["&f挖矿、砍树、钓鱼、战斗……谁的技能最高", "", "&e点击打开排行"], cmd("skills top")))

parts.append(item("yuanzheng", 40, "FILLED_MAP", "&6&l远征悬赏",
    ["&f跟资源世界一起两周一期", "&f找结构、到群系、带回稀有物品", "&f前三名大奖，之后也有参与奖", "&f本期还剩 &e%sgquest_bounty_left%", "", "&e点击查看 &f(/yz)"],
    cmd("yz")))
parts.append(item("pingxuan", 41, "BRICKS", "&d&l每周建筑评选",
    ["&f站在别人地皮上 &e/p rate 1~10 &f打分", "&f每周日 20:00 结算，前三拿金币", "&f离结算还有 &e%sgquest_build_next%", "", "&e点击查看排行、参观佳作 &f(/px)"],
    cmd("px")))
parts.append(item("diaoyu", 42, "FISHING_ROD", "&b&l钓鱼大赛",
    ["&f每天 20:00~22:00，在哪钓都算分", "&f状态：&e%sgquest_fish_state%", "", "&e点击查看排行 &f(/dy)"],
    cmd("dy")))

# ---- 最后一行 ----
parts.append(item("renwu", 45, "WRITABLE_BOOK", "&e&l生存任务",
    ["&f安家落户 → 深入地下 → 下界远征 → 终末之地", "&f探险家、技能、每日委托", "&f远征悬赏 · 建筑评选 · 钓鱼大赛也在里面", "", "&e点击打开 &f(/renwu)"],
    cmd("renwu")))
parts.append(item("close", 53, "BARRIER", "&c&l关闭", [], ["      - type: close"]))

open(os.path.join(out, "caidan.yml"), "w", encoding="utf-8").write("\n".join(parts) + "\n")

# ================= 地皮管理 dipi.yml =================
d = ["""# 生存一区 · 地皮管理（2026-12-08，gen_menu.py 生成）。总菜单「地皮管理」打开，也可 /zm open dipi
# 需要填玩家名的按钮：点了聊天栏出一行黄字，点黄字把指令填进输入框，补上玩家名回车
name: "&8地皮管理"
size: 45
items:
  background:
    slots: [0,1,2,3,4,5,6,7,8,9,17,18,26,27,31,35,37,38,39,41,42,43]
    item:
      material: GREEN_STAINED_GLASS_PANE
      name: "&r"
"""]
d.append(item("auto", 10, "GRASS_BLOCK", "&a&l自动领一块地皮",
    ["&f在建筑世界找一块空地皮给你", "&f第 1 块免费，第 2/3/4 块 20,000 / 50,000 / 80,000 金", "&f最多 4 块 · 地皮 64×64 · 不活跃不回收"],
    cmd("jianzhu", "p auto")))
d.append(item("home", 11, "RED_BED", "&a&l回我的地皮", ["&f有多块的话，聊天栏 &e/p home 2 &f去第 2 块"], cmd("jianzhu", "p home")))
d.append(item("claim", 12, "WOODEN_SHOVEL", "&a&l领脚下这块",
    ["&f站在想要的空地皮上点这个", "&f价格同自动领取"], cmd("p claim")))
d.append(item("plotinfo", 13, "OAK_SIGN", "&f&l地皮信息", ["&f站在地皮上查看主人、成员、设置"], cmd("p info")))
d.append(item("sethome", 14, "RESPAWN_ANCHOR", "&f&l设地皮传送点", ["&f把 /p home 的落脚点设到你站的位置"], cmd("p sethome")))
d.append(item("fly", 15, "FEATHER", "&b&l飞行开关", ["&f建筑世界免费飞行", "&f再点一次关闭"], cmd("fly")))
d.append(item("mylist", 16, "FILLED_MAP", "&f&l我的地皮列表", ["&f看看自己有哪几块地皮"], cmd("p list mine")))

d.append(item("add", 19, "PLAYER_HEAD", "&a&l加成员",
    ["&f你在线时，对方可以在你的地皮上建造", "&e点击后在聊天栏填玩家名"], suggest("/p add ", "[点我] /p add 玩家名")))
d.append(item("trust", 20, "TOTEM_OF_UNDYING", "&a&l加信任",
    ["&f不管你在不在线，对方都能建造", "&e点击后在聊天栏填玩家名"], suggest("/p trust ", "[点我] /p trust 玩家名")))
d.append(item("remove", 21, "SHEARS", "&6&l移除成员/信任",
    ["&e点击后在聊天栏填玩家名"], suggest("/p remove ", "[点我] /p remove 玩家名")))
d.append(item("deny", 22, "IRON_BARS", "&c&l拉黑（禁止进入）",
    ["&f对方不能进你的地皮", "&f取消拉黑：/p undeny 玩家名", "&e点击后在聊天栏填玩家名"], suggest("/p deny ", "[点我] /p deny 玩家名")))
d.append(item("kick", 23, "LEATHER_BOOTS", "&c&l踢出地皮",
    ["&f把站在你地皮上的人请出去", "&e点击后在聊天栏填玩家名"], suggest("/p kick ", "[点我] /p kick 玩家名")))
d.append(item("visit", 24, "ENDER_EYE", "&b&l参观别人的地皮",
    ["&f去看看别人盖了什么", "&e点击后在聊天栏填玩家名"], suggest("/p visit ", "[点我] /p visit 玩家名")))
d.append(item("rate", 25, "NETHER_STAR", "&e&l给这块地皮打分",
    ["&f站在别人地皮上打 1~10 分", "&f每周建筑评选按平均分排名（即将开放）", "&e点击后在聊天栏填分数"], suggest("/p rate ", "[点我] /p rate 分数(1~10)")))

d.append(item("merge", 28, "SLIME_BALL", "&d&l合并地皮",
    ["&f两块相邻的自己的地皮可以合成一块大的", "&f站在一块上，朝另一块的方向", "&e点击后在聊天栏填方向 north/east/south/west 或 all"],
    suggest("/p merge ", "[点我] /p merge 方向")))
d.append(item("biome", 29, "OAK_SAPLING", "&2&l改生物群系",
    ["&f比如 plains、cherry_grove、desert", "&e点击后在聊天栏填群系名"], suggest("/p setbiome ", "[点我] /p setbiome 群系名")))
d.append(item("flags", 30, "COMPARATOR", "&f&l地皮设置",
    ["&f天气、时间、谁能进门/开箱子等", "&f例：&e/p flag set time 6000"], suggest("/p flag set ", "[点我] /p flag set 设置名 值")))
d.append(item("clear", 32, "TNT", "&c&l清空地皮",
    ["&c把地皮恢复成刚领时的平地，建筑全没！", "&f会再让你确认一次"], suggest("/p clear", "[点我] /p clear（回车后还要确认）")))
d.append(item("delete", 33, "LAVA_BUCKET", "&4&l放弃地皮",
    ["&c清空并放弃这块地皮，不退钱！", "&f会再让你确认一次"], suggest("/p delete", "[点我] /p delete（回车后还要确认）")))
d.append(item("help", 34, "BOOK", "&f&l全部地皮指令", ["&f/p help 查看所有指令"], cmd("p help")))

d.append(item("back", 36, "ARROW", "&f&l返回总菜单", [], inv("caidan")))
d.append(item("jianzhu", 40, "BRICKS", "&6&l去建筑世界", ["&f建筑世界不刷怪，可以免费飞"], cmd("jianzhu")))
d.append(item("close", 44, "BARRIER", "&c&l关闭", [], ["      - type: close"]))

open(os.path.join(out, "dipi.yml"), "w", encoding="utf-8").write("\n".join(d) + "\n")
print("ok", mode)
