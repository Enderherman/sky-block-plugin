# -*- coding: utf-8 -*-
"""按 设计/系统商店商品清单-v4.1.md 生成 SG-Shop 的 shop.yml 和 recycle.yml。
用法: python3 gen_shop_yml.py <线上 recycle.yml> <zh_cn.json> <Material 列表 txt> <输出目录>
recycle.yml 以线上文件为底（刷怪区战利品等原样保留），只改 v4.1 动过的项。
"""
import sys, os, re, copy
import yaml

SRC_RECYCLE, ITEMS_CN, MATS, OUT = sys.argv[1:5]
os.makedirs(OUT, exist_ok=True)
MATERIALS = set(open(MATS).read().split())
import json
LANG = json.load(open(ITEMS_CN, encoding="utf-8"))   # 原版 zh_cn.json（26.1.2 资源）
CN = {}
for k, v in LANG.items():
    m = re.match(r"(?:block|item)\.minecraft\.([a-z0-9_]+)$", k)
    if m and m.group(1).upper() not in CN: CN[m.group(1).upper()] = v
COLORS = [("WHITE", "白色"), ("ORANGE", "橙色"), ("MAGENTA", "品红色"), ("LIGHT_BLUE", "淡蓝色"), ("YELLOW", "黄色"),
          ("LIME", "黄绿色"), ("PINK", "粉红色"), ("GRAY", "灰色"), ("LIGHT_GRAY", "淡灰色"), ("CYAN", "青色"),
          ("PURPLE", "紫色"), ("BLUE", "蓝色"), ("BROWN", "棕色"), ("GREEN", "绿色"), ("RED", "红色"), ("BLACK", "黑色")]
missing = []
def cn(mat):
    if mat not in MATERIALS: missing.append(mat)
    return CN.get(mat) or mat.lower()

# ======================================================================
# shop.yml
# ======================================================================
CATS = []   # (id, name, icon, color, desc, groups[(gid,name,icon)], items[])
def cat(cid, name, icon, color, desc, groups):
    CATS.append({"id": cid, "name": name, "icon": icon, "color": color, "desc": desc, "groups": groups, "items": []})
    return CATS[-1]
def add(c, g, mat, price, name=None, **kw):
    it = {"id": mat.lower(), "group": g, "material": mat, "amount": 1, "price": price, "name": "&f" + (name or cn(mat))}
    it.update(kw)
    c["items"].append(it)

# 1 农业种子
c = cat("farm", "&a&l农业种子", "WHEAT_SEEDS", "LIME", ["种子、作物、树苗、花", "开荒先来这里"],
        [("crop", "种子作物", "WHEAT"), ("sapling", "树苗", "OAK_SAPLING"), ("flower", "花与蘑菇", "POPPY"), ("nether", "下界与末地", "NETHER_WART")])
for m, p in [("WHEAT_SEEDS", 10), ("BEETROOT_SEEDS", 20), ("CARROT", 50), ("POTATO", 100), ("PUMPKIN_SEEDS", 100), ("MELON_SEEDS", 100),
             ("SUGAR_CANE", 100), ("CACTUS", 100), ("BAMBOO", 100), ("KELP", 100), ("COCOA_BEANS", 200), ("SWEET_BERRIES", 200),
             ("GLOW_BERRIES", 500), ("BONE_MEAL", 15)]:
    add(c, "crop", m, p)
for m, p in [("OAK_SAPLING", 50), ("SPRUCE_SAPLING", 50), ("BIRCH_SAPLING", 50), ("JUNGLE_SAPLING", 200), ("ACACIA_SAPLING", 50),
             ("DARK_OAK_SAPLING", 200), ("CHERRY_SAPLING", 200), ("MANGROVE_PROPAGULE", 500), ("PALE_OAK_SAPLING", 300),
             ("AZALEA", 200), ("FLOWERING_AZALEA", 300)]:
    add(c, "sapling", m, p)
for m in ["DANDELION", "POPPY", "BLUE_ORCHID", "ALLIUM", "AZURE_BLUET", "ORANGE_TULIP", "PINK_TULIP", "OXEYE_DAISY", "CORNFLOWER", "LILY_OF_THE_VALLEY"]:
    add(c, "flower", m, 20)
for m, p in [("RED_MUSHROOM", 200), ("BROWN_MUSHROOM", 200), ("SEA_PICKLE", 200), ("TORCHFLOWER_SEEDS", 2000), ("PITCHER_POD", 2000)]:
    add(c, "flower", m, p)
for m, p in [("NETHER_WART", 500), ("CRIMSON_FUNGUS", 300), ("WARPED_FUNGUS", 300), ("CHORUS_FLOWER", 2000)]:
    add(c, "nether", m, p)

# 2 基础方块
c = cat("blocks", "&6&l基础方块", "GRASS_BLOCK", "BROWN", ["泥土、沙子、冰、下界方块", "刷石机要用的灵魂土、蓝冰在这"],
        [("soil", "泥土与沙", "GRASS_BLOCK"), ("ice", "冰与雪", "PACKED_ICE"), ("nether", "下界与末地", "SOUL_SOIL")])
for m, p in [("DIRT", 5), ("GRASS_BLOCK", 10), ("SAND", 10), ("RED_SAND", 10), ("GRAVEL", 10), ("CLAY", 40), ("GLASS", 20),
             ("PODZOL", 500), ("MOSS_BLOCK", 300), ("MYCELIUM", 5000)]:
    add(c, "soil", m, p)
for m, p in [("ICE", 30), ("PACKED_ICE", 300), ("BLUE_ICE", 1500), ("SNOW_BLOCK", 50)]:
    add(c, "ice", m, p)
for m, p in [("SOUL_SAND", 100), ("SOUL_SOIL", 100), ("NETHERRACK", 3), ("CRIMSON_NYLIUM", 500), ("WARPED_NYLIUM", 300),
             ("MAGMA_BLOCK", 100), ("END_STONE", 10)]:
    add(c, "nether", m, p)

# 3 建筑石材
c = cat("build", "&e&l建筑石材", "STONE_BRICKS", "ORANGE", ["石砖、深板岩、砂岩、石英", "空岛挖不到的石材都在这"],
        [("stone", "石头与石砖", "STONE_BRICKS"), ("deep", "深层石材", "DEEPSLATE_BRICKS"), ("sand", "砂岩与砖", "BRICKS"),
         ("nether", "下界与末地", "POLISHED_BLACKSTONE_BRICKS"), ("sea", "海晶与石英", "PRISMARINE_BRICKS"), ("light", "光源与金属", "SEA_LANTERN")])
for m, p in [("COBBLESTONE", 5), ("STONE", 10), ("SMOOTH_STONE", 15), ("STONE_BRICKS", 10), ("MOSSY_STONE_BRICKS", 20),
             ("CRACKED_STONE_BRICKS", 15), ("CHISELED_STONE_BRICKS", 15), ("MOSSY_COBBLESTONE", 15),
             ("ANDESITE", 15), ("POLISHED_ANDESITE", 15), ("DIORITE", 15), ("POLISHED_DIORITE", 15), ("GRANITE", 15), ("POLISHED_GRANITE", 15)]:
    add(c, "stone", m, p)
for m, p in [("DEEPSLATE", 30), ("DEEPSLATE_BRICKS", 30), ("DEEPSLATE_TILES", 30), ("POLISHED_DEEPSLATE", 30), ("CHISELED_DEEPSLATE", 30),
             ("TUFF", 30), ("TUFF_BRICKS", 35), ("POLISHED_TUFF", 35), ("CALCITE", 50), ("DRIPSTONE_BLOCK", 40), ("POINTED_DRIPSTONE", 100)]:
    add(c, "deep", m, p)
for m, p in [("SANDSTONE", 40), ("CUT_SANDSTONE", 40), ("CHISELED_SANDSTONE", 40), ("SMOOTH_SANDSTONE", 40),
             ("RED_SANDSTONE", 40), ("CUT_RED_SANDSTONE", 40), ("CHISELED_RED_SANDSTONE", 40), ("SMOOTH_RED_SANDSTONE", 40),
             ("BRICKS", 50), ("MUD", 20), ("PACKED_MUD", 20), ("MUD_BRICKS", 25)]:
    add(c, "sand", m, p)
for m, p in [("NETHER_BRICKS", 20), ("RED_NETHER_BRICKS", 30), ("BLACKSTONE", 20), ("POLISHED_BLACKSTONE", 25),
             ("POLISHED_BLACKSTONE_BRICKS", 25), ("CHISELED_POLISHED_BLACKSTONE", 25), ("POLISHED_BASALT", 10), ("SMOOTH_BASALT", 10),
             ("CRYING_OBSIDIAN", 300), ("END_STONE_BRICKS", 15), ("PURPUR_BLOCK", 80), ("PURPUR_PILLAR", 80)]:
    add(c, "nether", m, p)
for m, p in [("PRISMARINE", 100), ("PRISMARINE_BRICKS", 150), ("DARK_PRISMARINE", 200), ("QUARTZ_BLOCK", 100), ("QUARTZ_BRICKS", 100),
             ("QUARTZ_PILLAR", 100), ("CHISELED_QUARTZ_BLOCK", 100), ("SMOOTH_QUARTZ", 100)]:
    add(c, "sea", m, p)
for m, p in [("SEA_LANTERN", 300), ("GLOWSTONE", 80), ("SHROOMLIGHT", 40), ("LANTERN", 30), ("SOUL_LANTERN", 30),
             ("COPPER_BLOCK", 150), ("CUT_COPPER", 150), ("HONEY_BLOCK", 100), ("AMETHYST_BLOCK", 200)]:
    add(c, "light", m, p)

# 4 彩色方块
c = cat("color", "&d&l彩色方块", "MAGENTA_GLAZED_TERRACOTTA", "MAGENTA", ["羊毛、陶瓦、混凝土、染色玻璃、染料", "按颜色排好，一页一种"],
        [("wool", "羊毛", "WHITE_WOOL"), ("terracotta", "陶瓦", "ORANGE_TERRACOTTA"), ("glazed", "带釉陶瓦", "LIGHT_BLUE_GLAZED_TERRACOTTA"),
         ("concrete", "混凝土", "LIME_CONCRETE"), ("powder", "混凝土粉末", "PINK_CONCRETE_POWDER"), ("glass", "染色玻璃", "CYAN_STAINED_GLASS"),
         ("dye", "染料", "RED_DYE")])
for k, _ in COLORS: add(c, "wool", k + "_WOOL", 10)
add(c, "terracotta", "TERRACOTTA", 60)
for k, _ in COLORS: add(c, "terracotta", k + "_TERRACOTTA", 80)
for k, _ in COLORS: add(c, "glazed", k + "_GLAZED_TERRACOTTA", 100)
for k, _ in COLORS: add(c, "concrete", k + "_CONCRETE", 25)
for k, _ in COLORS: add(c, "powder", k + "_CONCRETE_POWDER", 20)
for k, _ in COLORS: add(c, "glass", k + "_STAINED_GLASS", 25)
for k, _ in COLORS: add(c, "dye", k + "_DYE", 40)

# 5 木头树叶
c = cat("wood", "&2&l木头树叶", "CHERRY_LOG", "GREEN", ["8 种原木、竹块、菌柄、树叶"],
        [("log", "原木", "OAK_LOG"), ("leaves", "树叶", "OAK_LEAVES")])
WOODS = ["OAK", "SPRUCE", "BIRCH", "JUNGLE", "ACACIA", "DARK_OAK", "CHERRY", "MANGROVE"]
for w in WOODS: add(c, "log", w + "_LOG", 10)
for m, p in [("BAMBOO_BLOCK", 15), ("CRIMSON_STEM", 30), ("WARPED_STEM", 30)]: add(c, "log", m, p)
for w in WOODS: add(c, "leaves", w + "_LEAVES", 10)
add(c, "leaves", "AZALEA_LEAVES", 10)

# 6 稀缺材料
c = cat("material", "&b&l稀缺材料", "LEATHER", "LIGHT_BLUE", ["皮革、线、火药、烈焰棒……", "空岛前期不好弄的材料"],
        [("animal", "动物材料", "LEATHER"), ("mob", "怪物材料", "GUNPOWDER"), ("misc", "合成杂项", "BOOK")])
for m, p in [("LEATHER", 40), ("RABBIT_HIDE", 60), ("RABBIT_FOOT", 250), ("FEATHER", 15), ("INK_SAC", 20), ("PUFFERFISH", 60),
             ("TURTLE_SCUTE", 800), ("ARMADILLO_SCUTE", 150), ("HONEY_BOTTLE", 60), ("HONEYCOMB", 50)]:
    add(c, "animal", m, p)
for m, p in [("STRING", 15), ("ARROW", 15), ("BONE", 15), ("GUNPOWDER", 30), ("SPIDER_EYE", 60), ("ENDER_PEARL", 50),
             ("BLAZE_ROD", 200), ("SLIME_BALL", 40), ("PHANTOM_MEMBRANE", 150), ("PRISMARINE_CRYSTALS", 80), ("SHULKER_SHELL", 2000)]:
    add(c, "mob", m, p)
for m, p in [("QUARTZ", 60), ("GLOWSTONE_DUST", 60), ("PAPER", 20), ("BOOK", 100), ("SUGAR", 15), ("CLAY_BALL", 12),
             ("FLINT", 20), ("COBWEB", 100)]:
    add(c, "misc", m, p)

# 7 矿物
c = cat("minerals", "&3&l矿物", "DIAMOND", "CYAN", ["煤、铁、金、钻石、绿宝石"], [])
for m, p in [("COAL", 20), ("COPPER_INGOT", 15), ("IRON_INGOT", 50), ("GOLD_INGOT", 60), ("LAPIS_LAZULI", 25), ("REDSTONE", 20),
             ("EMERALD", 100), ("DIAMOND", 400)]:
    add(c, None, m, p)

# 8 功能与增益
c = cat("tools", "&9&l功能与增益", "LAVA_BUCKET", "BLUE", ["熔岩桶、命名牌、信标……", "急迫、经验加成、飞行卡"],
        [("tool", "功能物品", "LAVA_BUCKET"), ("perk", "限时增益", "GOLDEN_PICKAXE")])
for m, p, bulk in [("LAVA_BUCKET", 200, False), ("OBSIDIAN", 200, True), ("ENDER_EYE", 4000, True), ("END_PORTAL_FRAME", 20000, False),
                   ("NAME_TAG", 3000, True), ("SADDLE", 5000, False), ("SPONGE", 2000, True), ("EXPERIENCE_BOTTLE", 50, True),
                   ("SHULKER_BOX", 5000, False), ("BEACON", 50000, False), ("OMINOUS_BOTTLE", 1000, True)]:
    if bulk: add(c, "tool", m, p)
    else: add(c, "tool", m, p, bulk=False)
PERKS = [
    {"id": "haste", "group": "perk", "type": "haste", "minutes": 30, "max-minutes": 180, "price": 3000, "name": "&e急迫 II（30 分钟）", "lore": ["&f挖得更快"]},
    {"id": "xpboost", "group": "perk", "type": "xpboost", "minutes": 60, "max-minutes": 300, "price": 2000, "name": "&e经验加成 1.5 倍（1 小时）", "lore": ["&f下线也照样计时"]},
    {"id": "fly_1h", "group": "perk", "type": "fly", "minutes": 60, "max-minutes": 300, "price": 600, "name": "&e岛上飞行卡（1 小时）",
     "lore": ["&f时长内在自己的岛上 /feixing 飞行不扣费", "&f按分钟付费是 10 金币/分钟，价格相同、更省事", "&f现实时间计时，下线也照样计时"]},
]
c["items"] += PERKS

# 9 生物
c = cat("mobs", "&c&l生物", "COW_SPAWN_EGG", "RED", ["刷怪蛋、刷怪笼", "刷怪笼开服第 30 天开放"],
        [("egg", "刷怪蛋", "COW_SPAWN_EGG"), ("spawner", "刷怪笼", "SPAWNER")])
EGGS = [("COW", "牛", 2000), ("PIG", "猪", 2000), ("SHEEP", "羊", 2000), ("CHICKEN", "鸡", 2000), ("RABBIT", "兔子", 1500),
        ("WOLF", "狼", 4000), ("CAT", "猫", 4000), ("BEE", "蜜蜂", 5000), ("HORSE", "马", 4000), ("TURTLE", "海龟", 8000),
        ("VILLAGER", "村民", 20000), ("MOOSHROOM", "哞菇", 8000), ("GOAT", "山羊", 3000), ("PARROT", "鹦鹉", 3000), ("FROG", "青蛙", 3000),
        ("DONKEY", "驴", 4000), ("LLAMA", "羊驼", 4000), ("FOX", "狐狸", 4000), ("AXOLOTL", "美西螈", 4000), ("ARMADILLO", "犰狳", 4000),
        ("PANDA", "熊猫", 5000), ("CAMEL", "骆驼", 6000), ("ALLAY", "悦灵", 10000), ("SNIFFER", "嗅探兽", 30000)]
OLD_EGG_ID = {"COW": "cow_egg", "PIG": "pig_egg", "SHEEP": "sheep_egg", "CHICKEN": "chicken_egg", "RABBIT": "rabbit_egg", "WOLF": "wolf_egg",
              "CAT": "cat_egg", "BEE": "bee_egg", "HORSE": "horse_egg", "TURTLE": "turtle_egg", "VILLAGER": "villager_egg"}
for k, n, p in EGGS:
    add(c, "egg", k + "_SPAWN_EGG", p, name=n + "刷怪蛋", bulk=False)
    c["items"][-1]["id"] = OLD_EGG_ID.get(k, k.lower() + "_egg")
add(c, "egg", "BEE_NEST", 8000, name="蜂巢（空，自己放蜜蜂）", bulk=False)
c["items"][-1]["id"] = "bee_nest"
SP = [("ZOMBIE", "僵尸", 150000), ("SKELETON", "骷髅", 150000), ("SPIDER", "蜘蛛", 150000), ("CAVE_SPIDER", "洞穴蜘蛛", 150000),
      ("CREEPER", "苦力怕", 200000), ("BLAZE", "烈焰人", 250000), ("MAGMA_CUBE", "岩浆怪", 250000), ("WITCH", "女巫", 300000)]
OLD_SP = {"MAGMA_CUBE": "spawner_magma"}
for e, n, p in SP:
    c["items"].append({"id": OLD_SP.get(e, "spawner_" + e.lower()), "group": "spawner", "type": "spawner", "entity": e, "price": p,
                       "open-day": 30, "name": "&e" + n + "刷怪笼", "lore": ["&f每岛最多 10 个刷怪笼"]})

# 检查：id 不重复、材质存在
ids = set()
for c in CATS:
    for it in c["items"]:
        assert it["id"] not in ids, it["id"]; ids.add(it["id"])
        if "material" in it: cn(it["material"])
    for g in c["groups"]: cn(g[2])
    cn(c["icon"])

def dump_shop():
    L = ["# 系统商店（设计/系统商店商品清单-v4.1.md，2026-12-05 用户定），由 deploy/shop-v4/gen_shop_yml.py 生成。改完 /sgshop reload。",
         "# 结构：categories.<分类>.groups 是第 2 行的小类页签，items 里每件商品用 group 指明属于哪个小类。",
         "# 分类最多 9 个（第 1 行），每个分类的小类最多 9 个。color 是这个分类的玻璃板颜色。",
         "# type: item（默认）| spawner（entity 写生物）| haste | xpboost | fly；price 每份价格；open-day 开服第几天开放；bulk: false = 一次只能买 1 个",
         "# 原则：系统也回收的东西，售价 ≥ 回收价 5 倍（防买来卖给系统套利）",
         "categories:"]
    for c in CATS:
        L.append(f"  {c['id']}:")
        L.append(f"    name: '{c['name']}'")
        L.append(f"    icon: {c['icon']}")
        L.append(f"    color: {c['color']}")
        L.append("    desc: [" + ", ".join("'" + d + "'" for d in c["desc"]) + "]")
        if c["groups"]:
            L.append("    groups:")
            for gid, gn, gi in c["groups"]:
                L.append(f"      {gid}: {{name: '{gn}', icon: {gi}}}")
        L.append("    items:")
        for it in c["items"]:
            parts = []
            for k in ("id", "group", "type", "material", "entity", "amount", "minutes", "max-minutes", "price", "open-day", "bulk", "name", "lore"):
                if k not in it or it[k] is None: continue
                v = it[k]
                if k == "name": v = "'" + v.replace("'", "''") + "'"
                elif k == "lore": v = "[" + ", ".join("'" + x + "'" for x in v) + "]"
                elif isinstance(v, bool): v = "true" if v else "false"
                parts.append(f"{k}: {v}")
            L.append("      - {" + ", ".join(parts) + "}")
    open(os.path.join(OUT, "shop.yml"), "w", encoding="utf-8").write("\n".join(L) + "\n")
dump_shop()

# ======================================================================
# recycle.yml（以线上为底）
# ======================================================================
src = yaml.safe_load(open(SRC_RECYCLE, encoding="utf-8"))
G = src["groups"]
def setg(gid, price=None, quota=None, **kw):
    g = G[gid]
    if price is not None: g["price"] = price
    if quota is not None: g["quota"] = quota
    g.update(kw)
def newg(gid, name, cat, price, quota, mats, after=None):
    G[gid] = {"name": name, "category": cat, "unit": 1, "price": price, "quota": quota, "materials": mats}
def uncook(gid, cooked):
    G[gid]["materials"].pop(cooked, None)

# 农作物与植物
setg("wheat", 3, 640); del G["bread"]
setg("carrot", 1, 1280); setg("potato", 1, 1280); setg("beetroot", 4, 640)
setg("sugar_cane", 4, 640); G["sugar_cane"]["materials"]["PAPER"] = 1
setg("cactus", 4, 640); setg("bamboo", 1, 640); setg("kelp", 2, 640); setg("pumpkin", 3, 640); setg("melon", 3, 640)
setg("cocoa", 2, 640); setg("sweet_berries", 2, 640); setg("glow_berries", 2, 320); setg("mushroom", 2, 320)
setg("nether_wart", 3, 640); setg("chorus_fruit", 3, 320); setg("apple", 4, 64); setg("log", 3, 640)
setg("honey_bottle", 12, 256); setg("honeycomb", 8, 256)
newg("shroomlight", "菌光体", "farm", 4, 128, {"SHROOMLIGHT": 1})
# 动物与渔获（熟肉不收）
setg("beef", 4, 192); uncook("beef", "COOKED_BEEF"); setg("leather", 6, 192)
setg("porkchop", 4, 192); uncook("porkchop", "COOKED_PORKCHOP"); setg("mutton", 4, 192); uncook("mutton", "COOKED_MUTTON")
setg("chicken", 2, 192); uncook("chicken", "COOKED_CHICKEN"); setg("feather", 2, 192); setg("egg", 2, 256)
newg("rabbit", "生兔肉", "animal", 4, 64, {"RABBIT": 1})
setg("wool", 2, 320); setg("rabbit_hide", 10, 32); setg("rabbit_foot", 40, 16)
newg("armadillo_scute", "犰狳鳞甲", "animal", 20, 32, {"ARMADILLO_SCUTE": 1})
setg("cod", 4, 256); setg("salmon", 4, 256); setg("pufferfish", 8, 64); setg("tropical_fish", 8, 64)
setg("nautilus_shell", 50, 32); setg("ink_sac", 3, 128); setg("glow_ink_sac", 5, 256); setg("turtle_scute", 100, 8)
# 矿物与锭
setg("coal", 3, 256); setg("iron", 5, 256); setg("gold", 8, 192); setg("copper", 2, 256); setg("redstone", 2, 256)
setg("lapis", 2, 192); setg("emerald", 4, 64); setg("diamond", 20, 32)
setg("quartz", 10, 192); G["quartz"]["materials"].pop("QUARTZ_BLOCK", None)
setg("amethyst", 5, 192); setg("glowstone", 10, 192); G["glowstone"]["materials"].pop("GLOWSTONE", None)
setg("obsidian", 20, 64)
newg("ancient_debris", "远古残骸", "mineral", 400, 8, {"ANCIENT_DEBRIS": 1})
newg("netherite_scrap", "下界合金碎片", "mineral", 420, 8, {"NETHERITE_SCRAP": 1})
setg("netherite", 1800, 2)
# 石材
setg("cobblestone", 1, 1280); setg("stone", 2, 640)
newg("smooth_stone", "平滑石头", "stone", 3, 320, {"SMOOTH_STONE": 1})
setg("cobbled_deepslate", 1, 640); setg("basalt", 1, 640)
newg("netherrack", "下界岩", "stone", 1, 1280, {"NETHERRACK": 1})
setg("end_stone", 2, 320)
# 原版刷怪掉落
setg("rotten_flesh", 1, 640); setg("bone", 2, 640); setg("arrow", 2, 192); setg("string", 2, 320); setg("spider_eye", 10, 64)
setg("gunpowder", 3, 320); setg("ender_pearl", 3, 64); setg("blaze_rod", 10, 64); setg("ghast_tear", 25, 64)
setg("slime_ball", 4, 640); G["slime_ball"]["materials"]["SLIME_BLOCK"] = 9
setg("magma_cream", 5, 64); setg("phantom_membrane", 20, 32); setg("prismarine_shard", 10, 64); setg("prismarine_crystals", 10, 64)
setg("shulker_shell", 100, 64); setg("totem", 60, 64); setg("wither_skull", 500, 64)

# 新组插到所在分类的最后一个组后面，保持价目表顺序
order = list(G.keys())
new_ids = ["shroomlight", "rabbit", "armadillo_scute", "ancient_debris", "netherite_scrap", "smooth_stone", "netherrack"]
base = [k for k in order if k not in new_ids]
for nid in new_ids:
    catg = G[nid]["category"]
    idx = max(i for i, k in enumerate(base) if G[k]["category"] == catg)
    base.insert(idx + 1, nid)
ICONS = {"wheat": "WHEAT", "potato": "POTATO", "sugar_cane": "SUGAR_CANE", "kelp": "KELP", "mushroom": "RED_MUSHROOM",
         "beef": "BEEF", "porkchop": "PORKCHOP", "mutton": "MUTTON", "chicken": "CHICKEN", "egg": "EGG", "coal": "COAL",
         "iron": "IRON_INGOT", "gold": "GOLD_INGOT", "copper": "COPPER_INGOT", "redstone": "REDSTONE", "lapis": "LAPIS_LAZULI",
         "emerald": "EMERALD", "diamond": "DIAMOND", "quartz": "QUARTZ", "glowstone": "GLOWSTONE_DUST", "slime_ball": "SLIME_BALL"}
for gid, ic in ICONS.items():
    if "icon" not in G[gid]:
        # 放在 materials 前面，读起来顺
        g = G[gid]; G[gid] = {k: g[k] for k in ("name", "category", "unit", "price", "quota")}
        G[gid]["icon"] = ic
        G[gid].update({k: v for k, v in g.items() if k not in G[gid]})
for g in G.values():
    for m in g.get("materials", {}): cn(m)

def ydump(v):
    return yaml.safe_dump(v, allow_unicode=True, sort_keys=False, default_flow_style=False, width=1000)
head = """# 回收价目表（设计/系统商店商品清单-v4.1.md，2026-12-05 用户定），由 deploy/shop-v4/gen_shop_yml.py 以线上文件为底生成。改完 /sgshop reload。
# unit：一律 1（按个）；price：每个基础价；quota：每天满价个数，超过按 config.yml 的 decay-tiers 递减
# materials：物品 → 折算成几个基础物品（铁块 = 9 个铁锭，和铁锭共用额度）；写成 {count, price-mult} 可单独加价（烤马铃薯 ×1.4）
# decay: false = 不递减（刷怪区战利品，靠刷怪速度限产）；dynamic: false = 不跟全服行情
# mythic：MythicMobs 物品，只认 MythicMobs 写进物品的内部名（SG-Shop 1.3.0 起不再按名字认，防铁砧改名冒充）
# 不收：面包、熟肉（村民用绿宝石卖得很便宜）、石英块/荧石块折算、改过名/带说明/附魔的普通物品、不在表里的东西
# 下界之星额度 0.143 个/天 ≈ 每周 1 个满价
"""
out = head + ydump({"categories": src["categories"]}) + ydump({"groups": {k: G[k] for k in base}})
open(os.path.join(OUT, "recycle.yml"), "w", encoding="utf-8").write(out)
n_items = sum(len(c["items"]) for c in CATS)
print("shop categories", len(CATS), "items", n_items, "| recycle groups", len(base))
print("missing materials:", sorted(set(missing)))
