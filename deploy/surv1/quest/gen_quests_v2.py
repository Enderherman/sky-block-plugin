# -*- coding: utf-8 -*-
# 注意：quests.yml 后来又用脚本改过（杀戮尖塔改名；12-22 章节纪念品换成称号，见 deploy/title/update_1222b/apply.py），别直接重跑覆盖
"""生存一区任务树 v2（2026-12-17 扩展版）生成脚本。

用法：python3 gen_quests_v2.py  →  在同目录写出 quests.yml（CRLF），放到 plugins/SG-Quest/quests.yml。
底稿：quests-线上-1216.yml（老任务原样保留，id 不变）+ quests-每日委托-1216.yml（每日委托数值）。
以后改任务都改这个脚本，别再用仓库里的旧 gen_quests.py（会把每日委托改回 384 那版）。
"""
import copy
import os
import yaml

HERE = os.path.dirname(os.path.abspath(__file__))
LIVE = os.path.join(HERE, "quests-线上-1216.yml")
DAILY = os.path.join(HERE, "quests-每日委托-1216.yml")
OUT = os.path.join(HERE, "quests.yml")


def load(p):
    with open(p, encoding="utf-8") as f:
        return yaml.safe_load(f)["chapters"]


live = load(LIVE)
daily = load(DAILY)

# ---------------------------------------------------------------- 小工具


def adv(key, text):
    return {"type": "advancement", "key": "minecraft:" + key, "text": text}


def crit(key, mn, text):
    return {"type": "advancement-criteria", "key": "minecraft:" + key, "min": mn, "text": text}


def stat(statistic, mn, text, materials=None, entities=None, scale=None):
    c = {"type": "stat", "statistic": statistic, "text": text, "min": mn}
    if scale:
        c["scale"] = scale
    if materials:
        c["materials"] = materials
    if entities:
        c["entities"] = entities
    return c


def kill(entity, n, text):
    return stat("KILL_ENTITY", n, text, entities=[entity])


def ph(placeholder, mn, text):
    return {"type": "placeholder", "placeholder": placeholder, "min": mn, "text": text}


def struct(key, text):
    return {"type": "structure", "key": "minecraft:" + key, "text": text}


def cmd(keys, text):
    return {"type": "command", "keys": keys, "text": text}


def item(material, n, text, take=False):
    c = {"type": "item", "amount": n, "take": take, "text": text}
    if isinstance(material, list):
        c["materials"] = material
    else:
        c["material"] = material
    return c


def reward(money=0, items=None, commands=None, text=None):
    r = {}
    if money:
        r["money"] = money
    if items:
        r["items"] = items
    if commands:
        r["commands"] = commands
    if text:
        r["text"] = text
    return r


def q(name, icon, story, desc, conds, rew):
    d = []
    if story:
        d.append("&7&o" + story)
    d += desc if isinstance(desc, list) else [desc]
    return {"name": "&e" + name, "icon": icon, "desc": ["&f" + x if not x.startswith("&") else x for x in d],
            "conditions": conds if isinstance(conds, list) else [conds], "reward": rew}


def badge(material, name, lore):
    return {"material": material, "amount": 1, "name": name,
            "lore": lore + ["&8纪念品 · 不能卖给系统"], "trophy": True}


def rank(n):
    return "rank admin add {player} %d" % n


def old(chapter, qid, story=None, **change):
    """取线上老任务（id 不变），可在描述前加一行剧情、改数值。"""
    x = copy.deepcopy(live[chapter]["quests"][qid])
    if story:
        x["desc"] = ["&7&o" + story] + x["desc"]
    for k, v in change.items():
        x[k] = v
    return x


# 原木列表：每日委托也用同一份（YAML 里是 &id001 锚点）
LOGS = live["anjia"]["quests"]["mutou"]["conditions"][0]["materials"]

# ---------------------------------------------------------------- 第一章 安家落户

anjia_q = {}
anjia_q["dipi"] = old("anjia", "dipi", "村长：先有块地，才算这座城的人。")
anjia_q["chuang"] = old("anjia", "chuang", "床铺好了，你就是有家的人了。")
anjia_q["qiandao"] = q("村塾报到", "WRITABLE_BOOK", "书院先生在名册上写下了你的名字。",
                       "输入 &e/qd &f签到一次，以后天天来", ph("%sgsign_total%", 1, "签到过"), reward(200))
anjia_q["rtp"] = old("anjia", "rtp", "城外的山林随便挖，挖空了两周后又长回来。")
mutou = old("anjia", "mutou", "盖房子、做工具，都得先有木头。")
mutou["conditions"][0]["materials"] = LOGS
anjia_q["mutou"] = mutou
anjia_q["shiqi"] = q("石器时代", "STONE_PICKAXE", "木镐挖不动多少东西，换把石镐。",
                     "做一把石镐", adv("story/upgrade_tools", "做出石镐"), reward(200, ["TORCH 32"]))
anjia_q["tie"] = old("anjia", "tie", "铁匠：铁矿多带点回来，我教你打铁。")
anjia_q["lian"] = old("anjia", "lian", "铁匠：矿石要进炉子烧，才是铁。")
anjia_q["tiegao"] = q("铁镐在手", "IRON_PICKAXE", "有了铁镐，地底下的好东西才挖得动。",
                      "做一把铁镐", adv("story/iron_tools", "做出铁镐"), reward(300))
anjia_q["tiejia"] = old("anjia", "tiejia", "出门在外，护甲比钱要紧。")
anjia_q["dangjian"] = q("举盾", "SHIELD", "骷髅的箭躲不开，就挡下来。",
                        "举着盾牌挡下一支箭", adv("story/deflect_arrow", "用盾挡下弹射物"), reward(300))
anjia_q["zhongtian"] = q("第一亩田", "WHEAT", "老农：光会挖矿不行，人得吃饭。",
                         ["种下种子，再收 64 株小麦", "&7地皮上自己种，或去资源世界开荒"],
                         [adv("husbandry/plant_seed", "种下种子"),
                          stat("MINE_BLOCK", 64, "收割小麦", materials=["WHEAT"])],
                         reward(400, ["BONE_MEAL 32"]))
anjia_q["gaifang"] = q("盖房子", "BRICKS", "村长：房子盖起来，这才像个家。",
                       ["放下 500 个建材", "&7木板、圆石、石头、石砖、玻璃、砖块都算"],
                       stat("USE_ITEM", 500, "放下建材", materials=[
                           "OAK_PLANKS", "SPRUCE_PLANKS", "BIRCH_PLANKS", "JUNGLE_PLANKS", "ACACIA_PLANKS",
                           "DARK_OAK_PLANKS", "MANGROVE_PLANKS", "CHERRY_PLANKS", "PALE_OAK_PLANKS",
                           "BAMBOO_PLANKS", "CRIMSON_PLANKS", "WARPED_PLANKS", "COBBLESTONE", "STONE",
                           "STONE_BRICKS", "GLASS", "BRICKS"]),
                       reward(800, ["GLASS 32"]))
anjia_q["maimai"] = q("第一笔买卖", "EMERALD", "用不完的矿和怪物掉落，拿去换钱。",
                      ["输入 &e/hs &f打开回收", "&7菜单里点进去的不算，要自己输入一次"],
                      cmd(["hs", "huishou", "回收"], "输入过 /hs"), reward(300))

anjia = {
    "name": live["anjia"]["name"], "icon": live["anjia"]["icon"], "slot": 11, "ordered": True,
    "desc": ["&7&o你揣着一纸拓荒令来到圣光之城。", "&7&o村长说：先有个落脚的地方，再谈别的。",
             "&f领地皮、安个家、去资源世界挖第一桶金"],
    "reward": reward(3000, ["GOLDEN_APPLE 2",
                            badge("PAPER", "&a&l拓荒令", ["&7盖着村长的红印", "&7完成第一章「安家落户」"])]),
    "broadcast": live["anjia"]["broadcast"],
    "quests": anjia_q,
}

# ---------------------------------------------------------------- 第二章 深入地下

d = {}
d["yanjiang"] = q("熔岩之桶", "LAVA_BUCKET", "铁匠：炉子要旺，得有岩浆。",
                  "用桶装一桶岩浆", adv("story/lava_bucket", "装一桶岩浆"), reward(300))
d["heiyao"] = q("黑曜石", "OBSIDIAN", "水浇在岩浆上，能得到最硬的石头。",
                "得到黑曜石", adv("story/form_obsidian", "得到黑曜石"), reward(300))
d["shen"] = old("dixia", "shen", "火把插好，往下走，越深越暗。")
d["kuangjing"] = old("dixia", "kuangjing", "前人挖过的矿道，箱子里可能还有东西。")
d["hongshi"] = q("红石与青金", "REDSTONE", "书院先生要红石做机关，青金石拿来附魔。",
                 "挖 32 个红石矿、16 个青金石矿",
                 [stat("MINE_BLOCK", 32, "挖红石矿", materials=["REDSTONE_ORE", "DEEPSLATE_REDSTONE_ORE"]),
                  stat("MINE_BLOCK", 16, "挖青金石矿", materials=["LAPIS_ORE", "DEEPSLATE_LAPIS_ORE"])],
                 reward(600))
d["zuanshi"] = old("dixia", "zuanshi", "那抹蓝光，就是钻石。")
d["zuanjia"] = q("钻石护身", "DIAMOND_CHESTPLATE", "铁匠：好钢用在刀刃上，好钻石穿在身上。",
                 "穿上任意一件钻石盔甲", adv("story/shiny_gear", "穿上钻石盔甲"), reward(1000))
d["fumo"] = old("dixia", "fumo", "书院先生：附魔台前，经验就是墨水。")
d["shujia"] = q("自己的书房", "BOOKSHELF", "书院先生：附魔台四周摆满书架，才附得出好东西。",
                "合成 15 个书架", stat("CRAFT_ITEM", 15, "合成书架", materials=["BOOKSHELF"]), reward(600))
d["dengji"] = old("dixia", "dengji", "攒够三十级，附魔才出好词条。")
z16 = old("dixia", "zuanshi16", "铁匠：一两颗不够，我要打一整套。")
z16["name"] = "&e钻石矿工"
z16["desc"] = ["&7&o铁匠：一两颗不够，我要打一整套。", "&f一共挖 32 个钻石矿"]
z16["conditions"][0]["min"] = 32
z16["reward"] = reward(2000, ["LAPIS_LAZULI 32"])
d["zuanshi16"] = z16
d["shilianyaoshi"] = q("试炼钥匙", "TRIAL_KEY", "试炼密室深处锁着宝库，钥匙要从刷怪笼那里赢来。",
                       "用试炼钥匙打开一个宝库", adv("adventure/under_lock_and_key", "打开宝库"), reward(1500))
d["xuanfeng"] = q("旋风人", "BREEZE_ROD", "试炼密室里有会刮风的怪，小心别被吹飞。",
                  "击杀 3 个旋风人", kill("BREEZE", 3, "击杀旋风人"), reward(1000))
d["gucheng"] = old("dixia", "gucheng", "地底最深处，有一座不该吵醒的城。")
d["qiaoqiao"] = q("蹑手蹑脚", "SCULK_SENSOR", "幽匿感测体听得见脚步，蹲着走过去。",
                  "潜行经过幽匿感测体或幽匿尖啸体", adv("adventure/avoid_vibration", "潜行躲过感测"), reward(1000))
d["huixiang"] = q("回响碎片", "ECHO_SHARD", "古城的箱子里有一种会回响的碎片。",
                  ["背包里有 4 个回响碎片", "&7只看不收"], item("ECHO_SHARD", 4, "回响碎片"), reward(1500))

dixia = {
    "name": live["dixia"]["name"], "icon": live["dixia"]["icon"], "slot": 12, "ordered": True,
    "requires": ["anjia"], "requires-count": 10,
    "desc": ["&7&o铁匠说城里缺矿，村长说地底下还有老祖宗留下的东西。", "&7&o带上火把，往下走。",
             "&f钻石、矿井、试炼密室、古城"],
    "reward": reward(8000, ["GOLDEN_APPLE 2",
                            badge("AMETHYST_SHARD", "&b&l深渊矿工", ["&7在地底见过古城的人", "&7完成第二章「深入地下」"])],
                     commands=[rank(50)], text=["军衔经验 50"]),
    "broadcast": live["dixia"]["broadcast"],
    "quests": d,
}

# ---------------------------------------------------------------- 第三章 下界远征

x = {}
x["jinru"] = old("xiajie", "jinru", "书院先生：门那边热得很，带点吃的。")
x["yaosai"] = old("xiajie", "yaosai", "下界砖砌的长廊，是烈焰人的地盘。")
x["huoyan"] = old("xiajie", "huoyan", "烈焰棒能点燃酿造台，也是去末地的钥匙。")
x["yaoshui"] = old("xiajie", "yaoshui", "书院先生：抗火药水，下界保命用。")
x["kulou"] = q("凋灵骷髅猎手", "STONE_SWORD", "要塞里拿石剑的黑骷髅，掉的头骨可是宝贝。",
               "击杀 20 个凋灵骷髅", kill("WITHER_SKELETON", 20, "击杀凋灵骷髅"), reward(1500))
x["tougu"] = q("阴森的骷髅头", "WITHER_SKELETON_SKULL", "三个这样的头骨，能召唤出一个怪物。先留着。",
               "拿到一个凋灵骷髅头", adv("nether/get_wither_skull", "拿到凋灵骷髅头"), reward(3000))
x["zhuling"] = q("和猪灵做生意", "GOLD_INGOT", "猪灵爱金子，扔一块过去，它就顾不上打你了。",
                 "用金子分散猪灵的注意力", adv("nether/distract_piglin", "用金子引开猪灵"), reward(500))
x["baolei"] = old("xiajie", "baolei", "猪灵的老巢，金块堆成了山。")
x["duobao"] = q("夺宝", "CHEST", "堡垒的箱子里，什么好东西都有。",
                "打开堡垒遗迹里的箱子", adv("nether/loot_bastion", "开过堡垒的箱子"), reward(1500))
x["chizu"] = q("骑炽足兽", "WARPED_FUNGUS_ON_A_STICK", "岩浆海上走不了路，就骑炽足兽过去。",
               "骑着炽足兽在岩浆上走", adv("nether/ride_strider", "骑炽足兽"), reward(1000))
x["youke"] = q("下界观光客", "CRIMSON_NYLIUM", "绯红森林、诡异森林、玄武岩三角洲……都去看看。",
               "走过 5 种下界群系", crit("nether/explore_nether", 5, "走过的下界群系"), reward(2000))
x["kuaixing"] = q("地狱捷径", "COMPASS", "下界走一格，主世界走八格。修条路，赶路快得多。",
                  "借下界在主世界移动 7 公里", adv("nether/fast_travel", "曲速泡"), reward(2000))
x["canhai"] = old("xiajie", "canhai", "远古残骸埋在下界深处，炸开才找得到。")
x["hejin"] = q("下界合金锭", "NETHERITE_INGOT", "铁匠：四块碎片加四块金子，熔成比钻石还硬的东西。",
               "合成 1 个下界合金锭", stat("CRAFT_ITEM", 1, "合成下界合金锭", materials=["NETHERITE_INGOT"]),
               reward(3000))
x["fanji"] = q("以彼之道", "FIRE_CHARGE", "恶魂吐火球，你就打回去。",
               "把恶魂的火球打回去打死它", adv("nether/return_to_sender", "用火球打死恶魂"), reward(1500))
x["maodian"] = q("重生锚", "RESPAWN_ANCHOR", "下界睡不了床，用重生锚记住这个地方。",
                 "给重生锚充满能量", adv("nether/charge_respawn_anchor", "重生锚充满能"), reward(800))

xiajie = {
    "name": live["xiajie"]["name"], "icon": live["xiajie"]["icon"], "slot": 13, "ordered": True,
    "requires": ["dixia"], "requires-count": 8,
    "desc": ["&7&o书院先生翻出一本残卷：地狱门那边有烈焰与黄金，", "&7&o也有比钻石更硬的东西。",
             "&f要塞、堡垒、远古残骸、下界合金"],
    "reward": reward(15000, ["GOLDEN_APPLE 4",
                             badge("MAGMA_CREAM", "&c&l烈焰远征", ["&7从下界全身而退", "&7完成第三章「下界远征」"])],
                     commands=[rank(100)], text=["军衔经验 100"]),
    "broadcast": live["xiajie"]["broadcast"],
    "quests": x,
}

# ---------------------------------------------------------------- 第四章 终末之地

m = {}
m["moyingren"] = q("收集珍珠", "ENDER_PEARL", "末影之眼要用末影珍珠做，先去打末影人。",
                   "击杀 16 个末影人", kill("ENDERMAN", 16, "击杀末影人"), reward(800))
m["yaosai"] = old("modi", "yaosai", "扔出末影之眼，它会飞向要塞。")
m["jinru"] = old("modi", "jinru", "传送门那头，是世界的尽头。")
m["long"] = old("modi", "long", "村长：资源末地两周重置一次，龙也会回来。")
m["longxi"] = q("瓶中龙息", "DRAGON_BREATH", "龙吐出的紫雾，书院先生要拿来做滞留药水。",
                "用玻璃瓶装一瓶龙息", adv("end/dragon_breath", "装到龙息"), reward(1500))
m["menkong"] = q("外岛", "ENDER_PEARL", "龙死后会出现折跃门，扔珍珠钻过去，外岛才是正地方。",
                 "钻进末地折跃门", adv("end/enter_end_gateway", "穿过折跃门"), reward(1500))
m["mocheng"] = old("modi", "mocheng", "紫色的高塔，潜影贝守着宝箱。")
m["fukong"] = q("浮空", "SHULKER_SHELL", "被潜影贝打中会飘起来，飘高了别慌。",
                "被潜影贝打得飘起 50 格", adv("end/levitate", "飘起 50 格"), reward(1500))
m["qiaochi"] = old("modi", "qiaochi", "末地船的船头，挂着一对翅膀。")
m["qianying"] = q("潜影盒的料", "SHULKER_BOX", "两个潜影壳加一个箱子，就是随身仓库。",
                  ["背包里有 8 个潜影壳", "&7只看不收"], item("SHULKER_SHELL", 8, "潜影壳"), reward(2000))
m["feixing"] = q("翱翔", "FEATHER", "有了鞘翅，天就是你的路。",
                 "用鞘翅飞行 10 公里",
                 stat("AVIATE_ONE_CM", 1000000, "鞘翅飞行（公里）", scale=100000), reward(2000))

modi = {
    "name": live["modi"]["name"], "icon": live["modi"]["icon"], "slot": 14, "ordered": True,
    "requires": ["xiajie"], "requires-count": 9,
    "desc": ["&7&o村长说，传说世界尽头有一条龙。", "&f找到要塞，击败末影龙，飞向末地城"],
    "reward": reward(30000, ["TOTEM_OF_UNDYING 1",
                             badge("DRAGON_BREATH", "&d&l屠龙者", ["&7亲手击败过末影龙", "&7完成第四章「终末之地」"])],
                     commands=[rank(200)], text=["军衔经验 200"]),
    "broadcast": "&d[生存任务] &e{player} &f完成了第四章「终末之地」！",
    "quests": m,
}

# ---------------------------------------------------------------- 第五章 圣光守护者

s = {}
s["zhaohuan"] = q("召唤凋灵", "SOUL_SAND", "三个头骨、四块灵魂沙。书院先生说：去荒郊野外召唤。",
                  ["召唤一只凋灵", "&c别在主城和地皮上召唤，去资源世界"],
                  adv("nether/summon_wither", "召唤凋灵"), reward(5000))
s["diaoling"] = q("击败凋灵", "WITHER_SKELETON_SKULL", "它会炸，会飞，会放黑骷髅头。打赢它。",
                  ["击败凋灵", "&c去资源世界打，别在城里召唤"], kill("WITHER", 1, "击败凋灵"), reward(10000))
s["xinbiao"] = q("点亮信标", "BEACON", "下界之星做成信标，一束光直冲天上。",
                 "放下并点亮一座信标", adv("nether/create_beacon", "点亮信标"), reward(3000))
s["manji"] = q("满级信标", "DIAMOND_BLOCK", "四层金字塔，满级的光。",
               "建一座满级信标", adv("nether/create_full_beacon", "满级信标"), reward(10000))
s["hejinjia"] = q("全身下界合金", "NETHERITE_CHESTPLATE", "铁匠：这身行头，城里没几个人穿得起。",
                  "穿上全套下界合金盔甲", adv("nether/netherite_armor", "全套下界合金"), reward(10000))
s["shoulie"] = q("百怪图谱", "ZOMBIE_HEAD", "书院先生在编一本怪物图谱，每种都要见过。",
                 "打过 30 种怪物", crit("adventure/kill_all_mobs", 30, "打过的怪物种类"), reward(5000))
s["junxian"] = q("军中尉官", "IRON_HELMET", "守城要有官衔，兵才听你的。",
                 ["军衔到少尉", "&7刷怪、杀戮尖塔、演武场都涨军衔，/rank 查看"],
                 ph("%sgrank_level%", 6, "军衔等级"), reward(5000))
s["jineng"] = q("技艺精通", "ENCHANTED_BOOK", "样样都会一点，才镇得住场子。",
                ["技能总等级到 120", "&7/skills 查看，技能上限看军衔"],
                ph("%auraskills_power%", 120, "技能总等级"), reward(5000))
s["yaoshi"] = q("药剂大师", "BREWING_STAND", "书院先生：每一种药水都酿过，才算出师。",
                "喝过所有种类的药水效果", adv("nether/all_potions", "狂乱的鸡尾酒"), reward(5000))
s["xianxing"] = q("献上星辰", "NETHER_STAR", "把凋灵留下的星星交给书院先生，圣光由此点亮。",
                  ["交 1 个下界之星", "&c领取时会收走"], item("NETHER_STAR", 1, "下界之星", take=True),
                  reward(10000))

shouhu = {
    "name": "&6&l第五章 · 圣光守护者", "icon": "NETHER_STAR", "slot": 15, "ordered": True,
    "requires": ["modi"], "requires-count": 4,
    "desc": ["&7&o书院先生说：要守住这座城，得有能镇住凋灵的人。", "&7&o拿一颗下界之星来，我替你点亮圣光。",
             "&f凋灵、信标、下界合金、军衔与技能"],
    "reward": reward(50000, [badge("NETHER_STAR", "&6&l圣光守护者", ["&7圣光之城的守护者", "&7通关生存主线"])],
                     commands=['minecraft:give {player} minecraft:enchanted_book[minecraft:stored_enchantments={"minecraft:mending":1}]',
                               rank(300)],
                     text=["附魔书 · 经验修补", "军衔经验 300"]),
    "broadcast": "&6[生存任务] &e{player} &f成为了圣光守护者，通关生存主线！",
    "quests": s,
}

# ---------------------------------------------------------------- 大探险家（扩充）

t = {}
for k, v in live["tanxian"]["quests"].items():
    t[k] = copy.deepcopy(v)
t["cunzhuang"] = q("村庄", "BELL", None, "找到一座村庄", struct("village", "进入村庄"), reward(500))
t["shaosuo"] = q("掠夺者前哨", "CROSSBOW", None, "找到掠夺者前哨站", struct("pillager_outpost", "进入掠夺者前哨站"), reward(1000))
t["xuewu"] = q("雪屋", "SNOW_BLOCK", None, "找到一座雪屋", struct("igloo", "进入雪屋"), reward(800))
t["wuwu"] = q("女巫小屋", "CAULDRON", None, "找到沼泽里的女巫小屋", struct("swamp_hut", "进入女巫小屋"), reward(800))
t["feixu"] = q("废弃传送门", "CRYING_OBSIDIAN", None, "找到一座废弃传送门", struct("ruined_portal", "进入废弃传送门"), reward(500))
t["yiji"] = q("古迹废墟", "SUSPICIOUS_GRAVEL", None, "找到古迹废墟", struct("trail_ruins", "进入古迹废墟"), reward(1500))
t["kaogu"] = q("考古学家", "BRUSH", None, "用刷子刷出一块陶片", adv("adventure/salvage_sherd", "刷出陶片"), reward(1000))
t["qunxi50"] = q("踏遍世界", "FILLED_MAP", None, "走过 50 种生物群系",
                 crit("adventure/adventuring_time", 50, "走过的群系"), reward(10000))
t["zou500"] = q("苦行僧", "DIAMOND_BOOTS", None, "步行 500 公里",
                stat("WALK_ONE_CM", 50000000, "步行（公里）", scale=100000), reward(5000))
t["chuan"] = q("船夫", "OAK_BOAT", None, "坐船 10 公里",
               stat("BOAT_ONE_CM", 1000000, "坐船（公里）", scale=100000), reward(800))
t["qima"] = q("骑手", "SADDLE", None, "骑马 10 公里",
              stat("HORSE_ONE_CM", 1000000, "骑马（公里）", scale=100000), reward(800))
t["gaochu"] = q("信仰之跃", "WATER_BUCKET", None, ["从世界顶上一路掉到世界底部附近", "&7记得带水桶"],
                adv("adventure/fall_from_world_height", "这样不行"), reward(1000))

tanxian = {
    "name": live["tanxian"]["name"], "icon": live["tanxian"]["icon"], "slot": 20, "ordered": False,
    "desc": ["&7&o书院先生要画一张天下地图，缺的地方，你去补上。", "&f探索各种结构和群系，随便哪个先做"],
    "reward": reward(10000, [badge("FILLED_MAP", "&6&l大探险家", ["&7走遍了这片大陆", "&7完成支线「大探险家」"])]),
    "broadcast": "&6[生存任务] &e{player} &f完成了支线「大探险家」！",
    "quests": t,
}

# ---------------------------------------------------------------- 田园牧歌（新）

f = {}
f["shouge"] = q("丰收", "HAY_BLOCK", "老农：地种好了，全城都吃得饱。",
                "收割小麦、胡萝卜、马铃薯、甜菜共 1000 株",
                stat("MINE_BLOCK", 1000, "收割庄稼", materials=["WHEAT", "CARROTS", "POTATOES", "BEETROOTS"]),
                reward(2000))
f["fanzhi100"] = q("大牧场", "WHEAT", "牛羊成群，才叫牧场。", "繁殖动物 100 次",
                   stat("ANIMALS_BRED", 100, "繁殖次数"), reward(1500))
f["quanzhong"] = q("成双成对", "LEAD", "每种动物都配上对。", "繁殖过 10 种动物",
                   crit("husbandry/bred_all_animals", 10, "繁殖过的种类"), reward(3000))
f["meishi20"] = q("美食家", "COOKED_BEEF", "尝遍百味。", "吃过 20 种食物",
                  crit("husbandry/balanced_diet", 20, "吃过的食物"), reward(2000))
f["meishi"] = q("什么都吃", "GOLDEN_CARROT", "连毒马铃薯和腐肉都吃过了。", "完成进度「均衡饮食」",
                adv("husbandry/balanced_diet", "均衡饮食"), reward(5000))
f["fengmi"] = q("采蜜", "HONEY_BOTTLE", "蜂箱下面点堆营火，蜜蜂就不蜇人。", "用营火熏着采蜂蜜",
                adv("husbandry/safely_harvest_honey", "安全采蜜"), reward(800))
f["fengchao"] = q("搬蜂巢", "BEE_NEST", "精准采集的工具，能把整窝蜂搬回家。", "用精准采集搬走有蜜蜂的蜂巢",
                  adv("husbandry/silk_touch_nest", "举巢搬迁"), reward(1000))
f["mao"] = q("猫奴", "COD", "村里的猫，花色各不相同。", "驯服 5 种猫",
             crit("husbandry/complete_catalogue", 5, "驯服的猫种类"), reward(1500))
f["lang"] = q("狼群", "BONE", "不同的地方，狼也长得不一样。", "驯服 5 种狼",
              crit("husbandry/whole_pack", 5, "驯服的狼种类"), reward(2000))
f["yuanyu"] = q("一桶六角恐龙", "AXOLOTL_BUCKET", "繁茂洞穴的水里，有粉色的小家伙。", "用桶装一只美西螈",
                adv("husbandry/axolotl_in_a_bucket", "装到美西螈"), reward(800))
f["xiutan"] = q("嗅探兽", "SNIFFER_EGG", "海底遗迹里有古老的蛋，孵出来的家伙会刨种子。",
                ["拿到嗅探兽蛋，并种下一颗古种子"],
                [adv("husbandry/obtain_sniffer_egg", "拿到嗅探兽蛋"),
                 adv("husbandry/plant_any_sniffer_seed", "种下古种子")], reward(2500))
f["wa"] = q("青蛙灯", "PEARLESCENT_FROGLIGHT", "三种青蛙吃岩浆怪，吐出三种灯。", "集齐三种蛙明灯",
            adv("husbandry/froglights", "集齐蛙明灯"), reward(2000))
f["jiaoyi50"] = q("老主顾", "EMERALD", "村民记得你的脸。", "和村民交易 50 次",
                  stat("TRADED_WITH_VILLAGER", 50, "交易次数"), reward(1500))
f["jiaoyi300"] = q("大商人", "EMERALD_BLOCK", "整个村子的生意都是你的。", "和村民交易 300 次",
                   stat("TRADED_WITH_VILLAGER", 300, "交易次数"), reward(5000))
f["zhiyu"] = q("医生", "GOLDEN_APPLE", "虚弱药水加金苹果，僵尸也能变回人。", "治好一个僵尸村民",
               adv("story/cure_zombie_villager", "治好僵尸村民"), reward(2000))
f["tiekuilei"] = q("召唤铁傀儡", "CARVED_PUMPKIN", "四块铁块加个南瓜头，村子就有了守卫。", "召唤一只铁傀儡",
                   adv("adventure/summon_iron_golem", "召唤铁傀儡"), reward(800))
f["diaoyu500"] = q("渔王", "FISHING_ROD", "一竿一竿，钓出一座鱼塘。", "一共钓 500 次鱼",
                   stat("FISH_CAUGHT", 500, "钓鱼次数"), reward(3000))
f["hejinchu"] = q("认真的？", "NETHERITE_HOE", "老农：你拿下界合金做了把锄头？", "得到一把下界合金锄",
                  adv("husbandry/obtain_netherite_hoe", "终极奉献"), reward(3000))

tianyuan = {
    "name": "&a&l田园牧歌", "icon": "HAY_BLOCK", "slot": 21, "ordered": False, "requires": ["anjia"], "requires-count": 10,
    "desc": ["&7&o村里的老农说：拓荒的人光会挖矿不行，得让大家吃饱。", "&f种地、养殖、交易、钓鱼，随便哪个先做"],
    "reward": reward(10000, ["GOLDEN_CARROT 64",
                             badge("WHEAT", "&a&l田园牧歌", ["&7五谷丰登，六畜兴旺", "&7完成支线「田园牧歌」"])]),
    "broadcast": "&a[生存任务] &e{player} &f完成了支线「田园牧歌」！",
    "quests": f,
}

# ---------------------------------------------------------------- 猎魔人（新）

L = {}
L["sha100"] = q("初次狩猎", "WOODEN_SWORD", "教头：先杀一百只，再来跟我说话。", "击杀怪物 100 个",
                stat("MOB_KILLS", 100, "击杀怪物"), reward(500))
L["sha1000"] = q("屠夫", "IRON_SWORD", "刀口卷了，换一把。", "击杀怪物 1000 个",
                 stat("MOB_KILLS", 1000, "击杀怪物"), reward(2000))
L["sha5000"] = q("怪物克星", "DIAMOND_SWORD", "怪物见了你都绕着走。", "击杀怪物 5000 个",
                 stat("MOB_KILLS", 5000, "击杀怪物"), reward(6000))
for qid, nm, icon, ent, n in [("jiangshi", "僵尸", "ROTTEN_FLESH", "ZOMBIE", 100),
                              ("kulou", "骷髅", "BONE", "SKELETON", 100),
                              ("zhizhu", "蜘蛛", "STRING", "SPIDER", 100),
                              ("kulipa", "苦力怕", "GUNPOWDER", "CREEPER", 50),
                              ("huanyi", "幻翼", "PHANTOM_MEMBRANE", "PHANTOM", 20),
                              ("nvwu", "女巫", "GLASS_BOTTLE", "WITCH", 10)]:
    L[qid] = q(nm, icon, None, ["击杀 %d 个%s" % (n, nm), "&7杀戮尖塔里打的也算"],
               kill(ent, n, "击杀" + nm), reward(800))
L["tujian20"] = q("怪物图鉴", "SPYGLASS", "书院先生的图谱，你先帮他填一半。", "打过 20 种怪物",
                  crit("adventure/kill_all_mobs", 20, "打过的怪物种类"), reward(2000))
L["juji"] = q("狙击手", "BOW", "五十格外一箭封喉。", "在 50 格外用箭射死一只骷髅",
              adv("adventure/sniper_duel", "狙击手的对决"), reward(1000))
L["xiji"] = q("保卫者", "WHITE_BANNER", "掠夺者打上门来，守住村子。", "打赢 5 场袭击",
              stat("RAID_WIN", 5, "打赢袭击"), reward(5000))
L["ta"] = q("杀戮尖塔", "SPAWNER", "教头：城外有座杀戮尖塔，一层比一层凶。",
            ["输入 &e/ta &f去杀戮尖塔看看", "&7菜单里点进去的不算，要自己输入一次"],
            cmd(["ta"], "输入过 /ta"), reward(300))
L["dh"] = q("兑换商店", "GOLD_INGOT", "塔里掉的战利品，可以换装备。",
            ["输入 &e/dh &f打开兑换", "&7菜单里点进去的不算，要自己输入一次"],
            cmd(["dh", "duihuan"], "输入过 /dh"), reward(300))
for qid, nm, lvl, money, extra in [("jx2", "上等兵", 2, 1000, "技能上限 15 级"),
                                   ("jx3", "下士", 3, 2000, "能进暗影地窟"),
                                   ("jx4", "中士", 4, 3000, "技能上限 25 级"),
                                   ("jx5", "上士", 5, 5000, "技能上限 30 级"),
                                   ("jx8", "上尉", 8, 10000, "技能上限 45 级")]:
    L[qid] = q(nm, "IRON_HELMET", None, ["军衔到%s（%s）" % (nm, extra), "&7刷怪、杀戮尖塔、演武场都涨军衔，/rank 查看"],
               ph("%sgrank_level%", lvl, "军衔等级"), reward(money))
L["yanwu"] = q("演武场首胜", "TARGET", "教头：演武场上赢一场，才算真本事。", "在演武场击败一名玩家",
               ph("%sgrank_kills%", 1, "演武场胜场"), reward(500))

lieren = {
    "name": "&4&l猎魔人", "icon": "IRON_SWORD", "slot": 22, "ordered": False, "requires": ["anjia"], "requires-count": 10,
    "desc": ["&7&o怪越来越多。演武场的教头说：会打的人，城里才认。", "&f刷怪、杀戮尖塔、军衔，随便哪个先做"],
    "reward": reward(10000, ["GOLDEN_APPLE 4",
                             badge("IRON_SWORD", "&4&l猎魔人", ["&7城外的怪都怕你", "&7完成支线「猎魔人」"])]),
    "broadcast": "&4[生存任务] &e{player} &f完成了支线「猎魔人」！",
    "quests": L,
}

# ---------------------------------------------------------------- 身怀绝技（扩充）

SK = [("mining", "挖矿", "IRON_PICKAXE"), ("foraging", "砍伐", "IRON_AXE"), ("farming", "耕种", "IRON_HOE"),
      ("fishing", "钓鱼", "FISHING_ROD"), ("fighting", "战斗", "IRON_SWORD"), ("excavation", "挖掘", "IRON_SHOVEL")]
RANK_LINE = "&7列兵最高 10 级，中士 25 级，到 /rank 看军衔"
j = {}
for k, v in live["jineng"]["quests"].items():
    v = copy.deepcopy(v)
    v["desc"] = v["desc"] + [RANK_LINE]
    j[k] = v
for key, nm, icon in SK:
    j[key + "40"] = q("%s 40 级" % nm, icon.replace("IRON", "DIAMOND"), None,
                      ["AuraSkills %s技能到 40 级（/skills）" % nm, "&7要军衔中尉以上"],
                      ph("%%auraskills_%s%%" % key, 40, nm + "等级"), reward(6000))
for n, nm, money in [(50, "初窥门径", 2000), (100, "融会贯通", 5000), (200, "登峰造极", 10000), (300, "一代宗师", 20000)]:
    j["power%d" % n] = q(nm, "ENCHANTED_BOOK", None, ["技能总等级到 %d（/skills）" % n, RANK_LINE],
                         ph("%auraskills_power%", n, "技能总等级"), reward(money))

jineng = {
    "name": live["jineng"]["name"], "icon": live["jineng"]["icon"], "slot": 23, "ordered": False,
    "desc": ["&7&o书院先生：一技傍身，走到哪都饿不着。", "&f全方位提升能力", RANK_LINE],
    "reward": reward(10000, [badge("ENCHANTED_BOOK", "&e&l身怀绝技", ["&7样样精通", "&7完成支线「身怀绝技」"])]),
    "broadcast": "&e[生存任务] &e{player} &f完成了支线「身怀绝技」！",
    "quests": j,
}

# ---------------------------------------------------------------- 城中名士（新）

c = {}
c["qiandao7"] = q("常客", "WRITABLE_BOOK", "书院先生：天天来，名册上就有你。", ["累计签到 7 天", "&7输入 /qd 签到"],
                  ph("%sgsign_total%", 7, "累计签到"), reward(1000))
c["qiandao30"] = q("老熟人", "BOOK", "一个月没落下。", ["累计签到 30 天", "&7输入 /qd 签到"],
                   ph("%sgsign_total%", 30, "累计签到"), reward(3000))
c["lianqian"] = q("风雨无阻", "CLOCK", "一天不落，连着来。", ["最长连续签到 7 天", "&7输入 /qd 签到"],
                  ph("%sgsign_best%", 7, "最长连续签到"), reward(1500))
c["dipi2"] = q("第二块地", "GRASS_BLOCK", "一块地不够盖了。", "拥有 2 块地皮",
               {"type": "plots", "min": 2, "text": "拥有地皮"}, reward(2000))
c["dipi4"] = q("地主", "OAK_SIGN", "连成片的地，城里的大户。", "拥有 4 块地皮",
               {"type": "plots", "min": 4, "text": "拥有地皮"}, reward(5000))
c["lingdi"] = q("圈一块领地", "GOLDEN_SHOVEL", "领地世界里，自己圈的地自己做主。", "在领地世界圈一块领地",
                ph("%residence_user_amount%", 1, "拥有领地"), reward(1000))
c["gonghui"] = q("加入公会", "WHITE_BANNER", "一个人走得快，一群人走得远。", "加入或创建一个公会",
                 ph("%sgguild_level%", 1, "在公会里"), reward(1000))
for qid, nm, icon, keys, show, story in [
        ("shangdian", "逛商店", "CHEST", ["sd", "shangdian", "商店"], "/sd", "缺什么，商店里买。"),
        ("paimai", "拍卖行", "GOLD_BLOCK", ["pm", "zauctionhouse"], "/pm", "好东西挂出来，价高者得。"),
        ("qiugou", "发个求购", "PAPER", ["pm buy", "qg", "qiugou", "求购"], "/pm buy", "要什么东西，贴个求购单。"),
        ("guang", "串门", "OAK_DOOR", ["guangdipi", "逛地皮", "suijidipi"], "/逛地皮", "去别人家看看，学学怎么盖房子。")]:
    c[qid] = q(nm, icon, story, ["输入 &e%s" % show, "&7菜单里点进去的不算，要自己输入一次"],
               cmd(keys, "输入过 " + show), reward(300))
c["huodong"] = q("城里的热闹", "FIREWORK_ROCKET", "远征悬赏、建筑评选、钓鱼大赛，城里天天有事。",
                 ["输入 &e/yz&f、&e/px&f、&e/dy &f各一次", "&7菜单里点进去的不算，要自己输入一次"],
                 [cmd(["yz", "yuanzheng", "远征"], "输入过 /yz"),
                  cmd(["px", "pingxuan", "评选"], "输入过 /px"),
                  cmd(["dy", "diaoyu", "钓鱼大赛"], "输入过 /dy")], reward(1000))
for qid, h, nm, money in [("zaixian10", 10, "住下来", 1000), ("zaixian50", 50, "常住居民", 5000),
                          ("zaixian200", 200, "城里的老人", 15000)]:
    c[qid] = q(nm, "CLOCK", None, "游戏时长 %d 小时" % h,
               stat("PLAY_ONE_MINUTE", h * 72000, "游戏时长（小时）", scale=72000), reward(money))
c["fumo50"] = q("附魔常客", "ENCHANTING_TABLE", "书院的附魔台，快被你磨平了。", "附魔物品 50 次",
                stat("ITEM_ENCHANTED", 50, "附魔次数"), reward(2000))

mingshi = {
    "name": "&b&l城中名士", "icon": "BELL", "slot": 24, "ordered": False, "requires": ["anjia"], "requires-count": 10,
    "desc": ["&7&o拓荒不是一个人的事。去认识城里的人，参加城里的事。", "&f签到、地皮、公会、商店和活动"],
    "reward": reward(8000, [badge("EMERALD", "&b&l城中名士", ["&7城里谁都认识你", "&7完成支线「城中名士」"])]),
    "broadcast": "&b[生存任务] &e{player} &f完成了支线「城中名士」！",
    "quests": c,
}

# ---------------------------------------------------------------- 每日委托（12-16 版数值）

meiri = copy.deepcopy(daily["meiri"])
meiri["slot"] = 30
meiri["quests"]["yuanmu"]["conditions"][0]["materials"] = LOGS

# ---------------------------------------------------------------- 每周大单（新）

w = {}
for qid, nm, mat, n, money, story in [
        ("huoyanbang", "烈焰棒", "BLAZE_ROD", 16, 1000, "书院先生的酿造台要烧火"),
        ("eyunlei", "恶魂之泪", "GHAST_TEAR", 8, 1900, "书院先生要配再生药水"),
        ("canhai", "远古残骸", "ANCIENT_DEBRIS", 4, 6400, "铁匠要熔合金"),
        ("qianyingke", "潜影壳", "SHULKER_SHELL", 16, 6400, "商会要做一批潜影盒"),
        ("qingjin", "青金石", "LAPIS_LAZULI", 64, 1500, "书院附魔台要用"),
        ("zishuijing", "紫水晶碎片", "AMETHYST_SHARD", 32, 1300, "书院先生要做望远镜"),
        ("kulougutou", "凋灵骷髅头", "WITHER_SKELETON_SKULL", 1, 4000, "城里收藏家出高价"),
        ("huanyimo", "幻翼膜", "PHANTOM_MEMBRANE", 16, 1500, "修鞘翅要用")]:
    w[qid] = q("交 %d 个%s" % (n, nm), mat, None, story, item(mat, n, nm, take=True), reward(money))

meizhou = {
    "name": "&3&l每周大单", "icon": "CHEST_MINECART", "slot": 32, "ordered": False, "cooldown-hours": 160,
    "desc": ["&f交稀有材料换大笔金币", "&f每个大单 160 小时（约一周）冷却"],
    "quests": w,
}

# ---------------------------------------------------------------- 输出

chapters = {"anjia": anjia, "dixia": dixia, "xiajie": xiajie, "modi": modi, "shouhu": shouhu,
            "tanxian": tanxian, "tianyuan": tianyuan, "lieren": lieren, "meiri": meiri, "meizhou": meizhou,
            "jineng": jineng, "mingshi": mingshi}

HEADER = """# 生存一区任务树（SG-Quest 1.0.8+）。由 gen_quests_v2.py 生成，改完 /sgquest reload
# 别再用仓库里的旧 gen_quests.py 重跑，会把这一版盖掉
# 条件 type：stat advancement advancement-criteria placeholder plots respawn-world world structure depth level item command
# 章节 ordered: true 要按顺序做；requires: 前置章节；cooldown-hours: 可重复（每日委托、每周大单）
# slot: 章节在主界面的格子。1.0.8 界面：第 2 行(10~16)主线，第 3 行(19~25)支线，第 4 行(28~34)委托，第 5 行 38/40/42 是活动，别占
# requires-count: 前置章节做完几个就解锁这一章（不写 = 要整章做完）。章节奖励还是整章做完才发
"""


class Dumper(yaml.SafeDumper):
    pass


text = yaml.dump({"chapters": chapters}, Dumper=Dumper, allow_unicode=True, sort_keys=False,
                 default_flow_style=False, width=4096)
text = HEADER + text
with open(OUT, "w", encoding="utf-8", newline="\r\n") as fo:
    fo.write(text)
print("wrote", OUT)
