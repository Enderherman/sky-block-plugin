# 生成 SG-Quest 的 quests.yml（生存一区任务树）。python3 gen_quests.py <输出文件>
import sys, yaml

def adv(key, text): return {"type": "advancement", "key": "minecraft:" + key, "text": text}
def struct(key, text): return {"type": "structure", "key": "minecraft:" + key, "text": text}
def stat(st, text, mn, mats=None, ents=None, scale=None):
    d = {"type": "stat", "statistic": st, "text": text, "min": mn}
    if mats: d["materials"] = mats
    if ents: d["entities"] = ents
    if scale: d["scale"] = scale
    return d
def item(mats, n, text):
    d = {"type": "item", "amount": n, "take": True, "text": text}
    if isinstance(mats, str): d["material"] = mats
    else: d["materials"] = mats
    return d
def skill(sk, lv, text): return {"type": "placeholder", "placeholder": "%auraskills_" + sk + "%", "min": lv, "text": text}
def q(name, icon, desc, conds, money=0, items=None):
    r = {}
    if money: r["money"] = money
    if items: r["items"] = items
    return {"name": name, "icon": icon, "desc": desc, "conditions": conds, "reward": r}

LOGS = [w + "_LOG" for w in ["OAK", "SPRUCE", "BIRCH", "JUNGLE", "ACACIA", "DARK_OAK", "MANGROVE", "CHERRY", "PALE_OAK"]]
IRON = ["IRON_ORE", "DEEPSLATE_IRON_ORE"]
DIA = ["DIAMOND_ORE", "DEEPSLATE_DIAMOND_ORE"]

ch = {}
ch["anjia"] = {
    "name": "&a&l第一章 · 安家落户", "icon": "OAK_SAPLING", "slot": 19, "ordered": True,
    "desc": ["&f领地皮、安个家、去资源世界挖第一桶金"],
    "reward": {"money": 1000, "items": ["GOLDEN_APPLE 1"]},
    "broadcast": "&a[生存任务] &e{player} &f完成了第一章「安家落户」！",
    "quests": {
        "dipi": q("&e领第一块地皮", "GRASS_BLOCK", ["&f菜单「地皮管理」或 &e/p auto&f，第一块免费"],
                  [{"type": "plots", "min": 1, "text": "拥有地皮"}], 300, ["BREAD 16"]),
        "chuang": q("&e在地皮上安家", "RED_BED", ["&f在建筑世界自己的地皮上放张床睡一觉", "&f以后死了就回这里"],
                    [{"type": "respawn-world", "world": "jianzhu", "text": "床设在建筑世界"}], 300, ["OAK_LOG 32"]),
        "rtp": q("&e出门闯荡", "COMPASS", ["&f用 &e/rtp &f或菜单去资源世界", "&c资源世界两周重置，别在那盖房子"],
                 [{"type": "world", "world": "ziyuan", "text": "去过资源世界"}], 200, ["COOKED_BEEF 16"]),
        "mutou": q("&e伐木工", "IRON_AXE", ["&f砍 128 个原木"], [stat("MINE_BLOCK", "砍原木", 128, LOGS)], 300),
        "tie": q("&e第一桶铁", "IRON_ORE", ["&f挖 64 个铁矿"], [stat("MINE_BLOCK", "挖铁矿", 64, IRON)], 500, ["BUCKET 1"]),
        "lian": q("&e冶炼", "FURNACE", ["&f烧出一块铁锭"], [adv("story/smelt_iron", "烧出铁锭")], 200),
        "tiejia": q("&e穿上铁甲", "IRON_CHESTPLATE", ["&f穿上任意一件铁盔甲"], [adv("story/obtain_armor", "穿上铁盔甲")], 300, ["SHIELD 1"]),
    }}
ch["dixia"] = {
    "name": "&b&l第二章 · 深入地下", "icon": "DIAMOND_PICKAXE", "slot": 20, "ordered": True, "requires": ["anjia"],
    "desc": ["&f钻石、矿井、古城，地底下宝贝多"],
    "reward": {"money": 2000, "items": ["GOLDEN_APPLE 2"]},
    "broadcast": "&b[生存任务] &e{player} &f完成了第二章「深入地下」！",
    "quests": {
        "shen": q("&e深入地底", "DEEPSLATE", ["&f下到 y -50 以下"], [{"type": "depth", "min": -50, "text": "到过 y -50 以下"}], 300, ["TORCH 64"]),
        "kuangjing": q("&e废弃矿井", "RAIL", ["&f找到一座废弃矿井"], [struct("mineshaft", "进入废弃矿井")], 500),
        "zuanshi": q("&e钻石！", "DIAMOND", ["&f挖到第一颗钻石"], [adv("story/mine_diamond", "挖到钻石")], 1000),
        "zuanshi16": q("&e钻石矿工", "DIAMOND_ORE", ["&f一共挖 16 个钻石矿"], [stat("MINE_BLOCK", "挖钻石矿", 16, DIA)], 1000, ["LAPIS_LAZULI 32"]),
        "fumo": q("&e附魔师", "ENCHANTING_TABLE", ["&f附魔一件装备（主城书院有免费附魔台）"], [adv("story/enchant_item", "附魔过物品")], 500, ["EXPERIENCE_BOTTLE 16"]),
        "dengji": q("&e老练", "EXPERIENCE_BOTTLE", ["&f经验等级到 30 级"], [{"type": "level", "min": 30, "text": "经验等级"}], 1000),
        "gucheng": q("&e古代城市", "SCULK_CATALYST", ["&f找到一座古代城市，小心监守者！"], [struct("ancient_city", "进入古代城市")], 3000),
    }}
ch["xiajie"] = {
    "name": "&c&l第三章 · 下界远征", "icon": "NETHERRACK", "slot": 21, "ordered": True, "requires": ["dixia"],
    "desc": ["&f要塞、堡垒、远古残骸"],
    "reward": {"money": 5000, "items": ["GOLDEN_APPLE 4"]},
    "broadcast": "&c[生存任务] &e{player} &f完成了第三章「下界远征」！",
    "quests": {
        "jinru": q("&e进入下界", "OBSIDIAN", ["&f搭传送门去下界"], [adv("story/enter_the_nether", "进入下界")], 500, ["GOLDEN_CARROT 16"]),
        "yaosai": q("&e下界要塞", "NETHER_BRICKS", ["&f找到下界要塞"], [adv("nether/find_fortress", "进入下界要塞")], 1000),
        "huoyan": q("&e烈焰棒", "BLAZE_ROD", ["&f打烈焰人拿到烈焰棒"], [adv("nether/obtain_blaze_rod", "拿到烈焰棒")], 1000),
        "baolei": q("&e堡垒遗迹", "GILDED_BLACKSTONE", ["&f找到堡垒遗迹"], [adv("nether/find_bastion", "进入堡垒遗迹")], 1500),
        "canhai": q("&e远古残骸", "ANCIENT_DEBRIS", ["&f挖到远古残骸"], [adv("nether/obtain_ancient_debris", "拿到远古残骸")], 2000),
        "yaoshui": q("&e炼药师", "BREWING_STAND", ["&f酿一瓶药水"], [adv("nether/brew_potion", "酿造药水")], 800, ["NETHER_WART 16"]),
    }}
ch["modi"] = {
    "name": "&d&l第四章 · 终末之地", "icon": "END_STONE", "slot": 22, "ordered": True, "requires": ["xiajie"],
    "desc": ["&f找到要塞，击败末影龙，飞向末地城"],
    "reward": {"money": 20000},
    "broadcast": "&d[生存任务] &e{player} &f完成了第四章「终末之地」，通关生存主线！",
    "quests": {
        "yaosai": q("&e追随末影之眼", "ENDER_EYE", ["&f扔末影之眼找到要塞"], [adv("story/follow_ender_eye", "进入要塞")], 2000),
        "jinru": q("&e进入末地", "END_PORTAL_FRAME", ["&f激活末地传送门"], [adv("story/enter_the_end", "进入末地")], 2000),
        "long": q("&e屠龙者", "DRAGON_HEAD", ["&f击败末影龙（和朋友一起更稳）"], [adv("end/kill_dragon", "击败末影龙")], 10000),
        "mocheng": q("&e末地城", "PURPUR_BLOCK", ["&f找到末地城"], [adv("end/find_end_city", "进入末地城")], 3000),
        "qiaochi": q("&e展翅", "ELYTRA", ["&f拿到鞘翅"], [adv("end/elytra", "拿到鞘翅")], 3000, ["FIREWORK_ROCKET 64"]),
    }}
ch["tanxian"] = {
    "name": "&6&l自由 · 探险家", "icon": "FILLED_MAP", "slot": 24, "ordered": False,
    "desc": ["&f不分先后，随时做"],
    "quests": {
        "qunxi20": q("&e行万里路", "GRASS_BLOCK", ["&f走过 20 种生物群系"], [{"type": "advancement-criteria", "key": "minecraft:adventure/adventuring_time", "min": 20, "text": "走过的群系"}], 2000),
        "qunxi40": q("&e走遍天下", "MAP", ["&f走过 40 种生物群系"], [{"type": "advancement-criteria", "key": "minecraft:adventure/adventuring_time", "min": 40, "text": "走过的群系"}], 5000),
        "zou": q("&e旅行者", "LEATHER_BOOTS", ["&f步行 100 公里"], [stat("WALK_ONE_CM", "步行（公里）", 10000000, scale=100000)], 1000),
        "fudi": q("&e林地府邸", "DARK_OAK_LOG", ["&f找到林地府邸"], [struct("mansion", "进入林地府邸")], 3000),
        "shamo": q("&e沙漠神殿", "SANDSTONE", ["&f找到沙漠神殿"], [struct("desert_pyramid", "进入沙漠神殿")], 1000),
        "conglin": q("&e丛林神庙", "MOSSY_COBBLESTONE", ["&f找到丛林神庙"], [struct("jungle_pyramid", "进入丛林神庙")], 1000),
        "chenchuan": q("&e沉船", "OAK_BOAT", ["&f找到一艘沉船"], [struct("shipwreck", "进入沉船")], 800),
        "haidi": q("&e海底神殿", "PRISMARINE", ["&f找到海底神殿"], [struct("ocean_monument", "进入海底神殿")], 2000),
        "shilian": q("&e试炼密室", "TRIAL_KEY", ["&f找到试炼密室"], [struct("trial_chambers", "进入试炼密室")], 2000),
        "fanzhi": q("&e牧场主", "WHEAT", ["&f繁殖动物 20 次"], [stat("ANIMALS_BRED", "繁殖次数", 20)], 500),
        "xunfu": q("&e忠实伙伴", "BONE", ["&f驯服一只动物"], [adv("husbandry/tame_an_animal", "驯服动物")], 300),
        "diaoyu": q("&e老渔翁", "FISHING_ROD", ["&f一共钓 100 次鱼"], [stat("FISH_CAUGHT", "钓鱼次数", 100)], 1000),
        "yingxiong": q("&e村庄英雄", "TOTEM_OF_UNDYING", ["&f打赢一场袭击，保卫村庄"], [adv("adventure/hero_of_the_village", "村庄英雄")], 5000),
    }}
sk = {}
for k, zh, icon in [("mining", "挖矿", "IRON_PICKAXE"), ("foraging", "砍伐", "IRON_AXE"), ("farming", "耕种", "IRON_HOE"),
                    ("fishing", "钓鱼", "FISHING_ROD"), ("fighting", "战斗", "IRON_SWORD"), ("excavation", "挖掘", "IRON_SHOVEL")]:
    sk[k + "10"] = q("&e" + zh + " 10 级", icon, ["&fAuraSkills " + zh + "技能到 10 级（/skills）"], [skill(k, 10, zh + "等级")], 1000)
    sk[k + "25"] = q("&e" + zh + " 25 级", icon, ["&fAuraSkills " + zh + "技能到 25 级（/skills）"], [skill(k, 25, zh + "等级")], 3000)
ch["jineng"] = {"name": "&e&l自由 · 技能", "icon": "ENCHANTED_BOOK", "slot": 25, "ordered": False,
                "desc": ["&f技能练到 10 级 / 25 级拿奖励", "&f生存一区技能经验 4 倍"], "quests": sk}
# 每日委托：交矿石、木头、怪物掉落，奖励 ≈ 回收价 × 3（2026-12-08 用户定）
def daily(mat, n, price, text, icon, desc):
    return q("&e交 %d 个%s" % (n, text), icon, [desc, "&7回收价约 %d，委托给 %d" % (round(n * price), round(n * price * 3))],
             [item(mat, n, text)], int(round(n * price * 3)))
ch["meiri"] = {
    "name": "&2&l每日委托", "icon": "CLOCK", "slot": 31, "ordered": False, "cooldown-hours": 20,
    "desc": ["&f交矿石、木头、怪物掉落换金币（约回收价的 3 倍）", "&f每个委托 20 小时可以做一次", "&7只收没改名、没附魔的普通物品"],
    "quests": {
        "yuanshi": daily(["COBBLESTONE", "COBBLED_DEEPSLATE"], 256, 0.5, "圆石", "COBBLESTONE", "&f给村里修路（深板岩圆石也算）"),
        "mei": daily("COAL", 64, 2, "煤炭", "COAL", "&f铁匠铺要烧炉子"),
        "tieding": daily("IRON_INGOT", 32, 1.5, "铁锭", "IRON_INGOT", "&f铁匠铺缺料"),
        "jinding": daily("GOLD_INGOT", 16, 2, "金锭", "GOLD_INGOT", "&f给祠堂打金器"),
        "zuanshi": daily("DIAMOND", 4, 15, "钻石", "DIAMOND", "&f村长要打一把好剑"),
        "yuanmu": daily(LOGS, 64, 1, "原木", "OAK_LOG", "&f给村里盖房（哪种原木都行）"),
        "furou": daily("ROTTEN_FLESH", 64, 0.5, "腐肉", "ROTTEN_FLESH", "&f怪物越来越多了"),
        "gutou": daily("BONE", 64, 0.5, "骨头", "BONE", "&f给田里做骨粉"),
        "huoyao": daily("GUNPOWDER", 32, 1, "火药", "GUNPOWDER", "&f过年要放烟花"),
        "zhusi": daily("STRING", 32, 0.5, "线", "STRING", "&f织布要用"),
        "zhenzhu": daily("ENDER_PEARL", 8, 2, "末影珍珠", "ENDER_PEARL", "&f书院先生要做研究"),
    }}

head = """# 生存一区任务树（SG-Quest）。由 deploy/surv1/quest/gen_quests.py 生成，改完 /sgquest reload
# 条件 type：stat advancement advancement-criteria placeholder plots respawn-world world structure depth level item
# 章节 ordered: true 要按顺序做；requires: 前置章节；cooldown-hours: 可重复（每日委托）
"""
out = sys.argv[1]
open(out, "w", encoding="utf-8").write(head + yaml.safe_dump({"chapters": ch}, allow_unicode=True, sort_keys=False, width=200))
n = sum(len(c["quests"]) for c in ch.values())
print("ok", len(ch), "章", n, "个任务")
