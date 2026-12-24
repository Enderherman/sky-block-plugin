#!/usr/bin/env python3
"""生存一区 12-22 晚第二批：任务和商店的配置改动（不动 jar、不动世界）。

    python -X utf8 -I apply.py <surv1 目录> [--dry-run]

改 SG-Shop/shop.yml（敌对刷怪蛋精简、建筑方块补全）、SG-Quest/quests.yml 和 config.yml（结构名），
放 SG-Quest/daily.yml。已有文件先备份成 .bak_20261222_v7；重复跑不会重复改。
"""
import re
import shutil
import sys
from pathlib import Path

try:
    import yaml
except ImportError:
    yaml = None

HERE = Path(__file__).resolve().parent
SUFFIX = ".bak_20261222_v7"

# 敌对生物的蛋只留生电真用得到的：僵尸（刷铁塔）、僵尸村民（治疗打折）、猪灵（以物易物）、疣猪兽（猪肉机）、末影螨（末影人塔）
DROP_EGGS = ["SKELETON", "CREEPER", "SLIME", "MAGMA_CUBE", "ZOMBIE_HORSE"]

COLORS = [("WHITE", "白色"), ("ORANGE", "橙色"), ("MAGENTA", "品红色"), ("LIGHT_BLUE", "淡蓝色"), ("YELLOW", "黄色"), ("LIME", "黄绿色"),
          ("PINK", "粉红色"), ("GRAY", "灰色"), ("LIGHT_GRAY", "淡灰色"), ("CYAN", "青色"), ("PURPLE", "紫色"), ("BLUE", "蓝色"),
          ("BROWN", "棕色"), ("GREEN", "绿色"), ("RED", "红色"), ("BLACK", "黑色")]
WOODS = [("OAK", "橡木"), ("SPRUCE", "云杉"), ("BIRCH", "白桦"), ("JUNGLE", "丛林"), ("ACACIA", "金合欢"), ("DARK_OAK", "深色橡木"),
         ("MANGROVE", "红树"), ("CHERRY", "樱花"), ("PALE_OAK", "苍白橡木"), ("CRIMSON", "绯红"), ("WARPED", "诡异")]


def log_of(w):
    return w + ("_STEM" if w in ("CRIMSON", "WARPED") else "_LOG")


# 分类 → 小类 → (小类名, 图标, [(材料, 名字, 价格)])。小类已经有就往里加，没有就新建
ADD = {
    "build": {
        "light": ("照明方块", "OCHRE_FROGLIGHT", [
            ("OCHRE_FROGLIGHT", "赭黄蛙明灯", 100), ("VERDANT_FROGLIGHT", "青翠蛙明灯", 100), ("PEARLESCENT_FROGLIGHT", "珠光蛙明灯", 100),
            ("REDSTONE_LAMP", "红石灯", 60), ("END_ROD", "末地烛", 20), ("JACK_O_LANTERN", "南瓜灯", 5),
            ("TORCH", "火把", 2), ("SOUL_TORCH", "灵魂火把", 3), ("COPPER_TORCH", "铜火把", 3), ("COPPER_LANTERN", "铜灯笼", 10),
            ("COPPER_BULB", "铜灯", 60), ("EXPOSED_COPPER_BULB", "斑驳的铜灯", 60), ("WEATHERED_COPPER_BULB", "锈蚀的铜灯", 60),
            ("OXIDIZED_COPPER_BULB", "氧化的铜灯", 60), ("CAMPFIRE", "营火", 15), ("SOUL_CAMPFIRE", "灵魂营火", 15),
            ("GLOW_LICHEN", "发光地衣", 10), ("SEA_PICKLE", "海泡菜", 200), ("CANDLE", "蜡烛", 10)]
            + [(c + "_CANDLE", n + "蜡烛", 10) for c, n in COLORS]),
        "metal": ("铜与金属", "CUT_COPPER", [
            ("CHISELED_COPPER", "雕纹铜块", 45), ("COPPER_GRATE", "铜格栅", 45),
            ("EXPOSED_COPPER", "斑驳的铜块", 45), ("EXPOSED_CUT_COPPER", "斑驳的切制铜块", 45), ("EXPOSED_CHISELED_COPPER", "斑驳的雕纹铜块", 45), ("EXPOSED_COPPER_GRATE", "斑驳的铜格栅", 45),
            ("WEATHERED_COPPER", "锈蚀的铜块", 45), ("WEATHERED_CUT_COPPER", "锈蚀的切制铜块", 45), ("WEATHERED_CHISELED_COPPER", "锈蚀的雕纹铜块", 45), ("WEATHERED_COPPER_GRATE", "锈蚀的铜格栅", 45),
            ("OXIDIZED_COPPER", "氧化的铜块", 45), ("OXIDIZED_CUT_COPPER", "氧化的切制铜块", 45), ("OXIDIZED_CHISELED_COPPER", "氧化的雕纹铜块", 45), ("OXIDIZED_COPPER_GRATE", "氧化的铜格栅", 45),
            ("IRON_BARS", "铁栏杆", 5), ("IRON_CHAIN", "铁锁链", 8), ("COPPER_BARS", "铜栏杆", 5), ("COPPER_CHAIN", "铜锁链", 8),
            ("LIGHTNING_ROD", "避雷针", 20), ("HONEYCOMB_BLOCK", "蜜脾块", 80), ("SLIME_BLOCK", "黏液块", 180)]),
        "stone": ("石头与石砖", "STONE_BRICKS", [
            ("CALCITE", "方解石", 5), ("DRIPSTONE_BLOCK", "滴水石块", 5), ("TUFF", "凝灰岩", 5),
            ("RESIN_BLOCK", "树脂块", 30), ("RESIN_BRICKS", "树脂砖", 12), ("CHISELED_RESIN_BRICKS", "雕纹树脂砖", 12),
            ("SULFUR", "硫磺块", 5), ("POLISHED_SULFUR", "磨制硫磺", 5), ("SULFUR_BRICKS", "硫磺砖", 5), ("CHISELED_SULFUR", "雕纹硫磺", 5),
            ("CINNABAR", "朱砂", 5), ("POLISHED_CINNABAR", "磨制朱砂", 5), ("CINNABAR_BRICKS", "朱砂砖", 5), ("CHISELED_CINNABAR", "雕纹朱砂", 5)]),
        "deep": ("深层石材", "DEEPSLATE_BRICKS", [
            ("CRACKED_DEEPSLATE_BRICKS", "裂纹深板岩砖", 3), ("CRACKED_DEEPSLATE_TILES", "裂纹深板岩瓦", 3),
            ("CHISELED_TUFF", "雕纹凝灰岩", 5), ("CHISELED_TUFF_BRICKS", "雕纹凝灰岩砖", 5)]),
        "nether": ("下界与末地", "POLISHED_BLACKSTONE_BRICKS", [
            ("CRACKED_NETHER_BRICKS", "裂纹下界砖块", 10), ("CHISELED_NETHER_BRICKS", "雕纹下界砖块", 10), ("CRACKED_POLISHED_BLACKSTONE_BRICKS", "裂纹磨制黑石砖", 3),
            ("BLACKSTONE", "黑石", 3), ("GILDED_BLACKSTONE", "镶金黑石", 60), ("BASALT", "玄武岩", 3), ("END_STONE", "末地石", 5), ("OBSIDIAN", "黑曜石", 200)]),
    },
    "blocks": {
        "soil": ("泥土与沙", "GRASS_BLOCK", [
            ("COARSE_DIRT", "砂土", 5), ("ROOTED_DIRT", "缠根泥土", 5), ("RED_SAND", "红沙", 5), ("PALE_MOSS_BLOCK", "苍白苔藓块", 20),
            ("TINTED_GLASS", "遮光玻璃", 60), ("GLASS_PANE", "玻璃板", 2), ("HAY_BLOCK", "干草捆", 20), ("DRIED_KELP_BLOCK", "干海带块", 15)]),
        "nether": ("下界与末地", "SOUL_SOIL", [
            ("NETHER_WART_BLOCK", "下界疣块", 10), ("WARPED_WART_BLOCK", "诡异疣块", 10), ("BONE_BLOCK", "骨块", 50), ("SCULK", "幽匿块", 60)]),
        "leaves": ("树叶", "OAK_LEAVES", [("PALE_OAK_LEAVES", "苍白橡树树叶", 3), ("FLOWERING_AZALEA_LEAVES", "盛开的杜鹃树叶", 5)]),
        "plant": ("花草点缀", "PINK_PETALS", [
            ("PINK_PETALS", "粉红色花簇", 10), ("WILDFLOWERS", "野花簇", 10), ("LEAF_LITTER", "枯叶", 5), ("SHORT_GRASS", "矮草丛", 3), ("FERN", "蕨", 3),
            ("TALL_GRASS", "高草丛", 5), ("LARGE_FERN", "大型蕨", 5), ("BUSH", "灌木丛", 5), ("FIREFLY_BUSH", "萤火虫灌木丛", 20), ("DEAD_BUSH", "枯萎的灌木", 5),
            ("VINE", "藤蔓", 10), ("WEEPING_VINES", "垂泪藤", 15), ("TWISTING_VINES", "缠怨藤", 15), ("HANGING_ROOTS", "垂根", 5), ("PALE_HANGING_MOSS", "苍白垂须", 10),
            ("MOSS_CARPET", "苔藓地毯", 5), ("PALE_MOSS_CARPET", "苍白覆地苔藓", 5), ("LILY_PAD", "睡莲", 10), ("SPORE_BLOSSOM", "孢子花", 100),
            ("BIG_DRIPLEAF", "大型垂滴叶", 30), ("SMALL_DRIPLEAF", "小型垂滴叶", 30), ("CRIMSON_ROOTS", "绯红菌索", 5), ("WARPED_ROOTS", "诡异菌索", 5),
            ("SUNFLOWER", "向日葵", 20), ("LILAC", "丁香", 20), ("ROSE_BUSH", "玫瑰丛", 20), ("PEONY", "牡丹", 20)]),
        "coral": ("珊瑚", "FIRE_CORAL_BLOCK", [(k + s, n + t, p) for s, t, p in (("_CORAL_BLOCK", "珊瑚块", 30), ("_CORAL", "珊瑚", 20), ("_CORAL_FAN", "珊瑚扇", 20))
                                             for k, n in (("TUBE", "管"), ("BRAIN", "脑纹"), ("BUBBLE", "气泡"), ("FIRE", "火"), ("HORN", "鹿角"))]),
    },
}
# 新分类：木材与家具
WOOD_GROUPS = {
    "planks": ("木板", "OAK_PLANKS", [(w + "_PLANKS", n + "木板", 3) for w, n in WOODS] + [("BAMBOO_PLANKS", "竹板", 3), ("BAMBOO_MOSAIC", "竹马赛克", 3)]),
    "stripped": ("去皮原木", "STRIPPED_OAK_LOG", [("STRIPPED_" + log_of(w), "去皮" + n + ("菌柄" if w in ("CRIMSON", "WARPED") else "原木"), 10) for w, n in WOODS]
                 + [("STRIPPED_BAMBOO_BLOCK", "去皮竹块", 10)]),
    "furniture": ("家具摆设", "BOOKSHELF", [
        ("BOOKSHELF", "书架", 100), ("CHISELED_BOOKSHELF", "雕纹书架", 30), ("LECTERN", "讲台", 100), ("LADDER", "梯子", 3), ("SCAFFOLDING", "脚手架", 5),
        ("BARREL", "木桶", 20), ("CHEST", "箱子", 20), ("COMPOSTER", "堆肥桶", 15), ("LOOM", "织布机", 15), ("CARTOGRAPHY_TABLE", "制图台", 15),
        ("FLETCHING_TABLE", "制箭台", 15), ("SMITHING_TABLE", "锻造台", 20), ("STONECUTTER", "切石机", 20), ("GRINDSTONE", "砂轮", 15), ("BELL", "钟", 500),
        ("FLOWER_POT", "花盆", 5), ("DECORATED_POT", "饰纹陶罐", 20), ("PAINTING", "画", 10), ("ITEM_FRAME", "物品展示框", 20), ("GLOW_ITEM_FRAME", "荧光物品展示框", 40),
        ("ARMOR_STAND", "盔甲架", 30), ("NOTE_BLOCK", "音符盒", 20), ("TARGET", "标靶", 30), ("CAULDRON", "炼药锅", 40)]
        + [(w + "_SHELF", n + ("" if n.endswith("木") else "木") + "展示架", 20) for w, n in WOODS] + [("BAMBOO_SHELF", "竹展示架", 20)]),
}


def cat_range(lines, cat):
    """一个分类在文件里的行范围。"""
    i = next(k for k, l in enumerate(lines) if re.match(rf"  {cat}:\s*$", l))
    j = next((k for k in range(i + 1, len(lines)) if re.match(r"  \w+:\s*$", lines[k]) or re.match(r"\S", lines[k]) and not lines[k].startswith("#")), len(lines))
    return i, j


def used_ids(t):
    return set(re.findall(r"\{id: (\w+),", t))


def item(group, m, name, price, ids):
    k = m.lower()
    if k in ids:
        k += "_" + group
    assert k not in ids, k
    ids.add(k)
    return f"      - {{id: {k}, group: {group}, material: {m}, amount: 1, price: {price}, name: '&f{name}'}}"


def shop(t):
    if "group: metal" in t:
        return t
    drop = [m + "_SPAWN_EGG" for m in DROP_EGGS]
    lines = [l for l in t.split("\n") if not any(f"material: {m}," in l for m in drop)]
    # 铜、蜂蜜块、紫水晶原来和灯放在一起，挪到「铜与金属」
    for k, l in enumerate(lines):
        if "group: light," in l and re.search(r"material: (COPPER_BLOCK|CUT_COPPER|HONEY_BLOCK|AMETHYST_BLOCK),", l):
            lines[k] = l.replace("group: light,", "group: metal,")
    ids = used_ids(t)
    for cat, groups in ADD.items():
        for g, (title, icon, goods) in groups.items():
            i, j = cat_range(lines, cat)
            block = lines[i:j]
            sold = {m.group(1) for l in block for m in [re.search(r"material: (\w+),", l)] if m}
            head = next((k for k in range(i, j) if re.match(rf"      {g}: \{{", lines[k])), None)
            if head is None:
                last = next(k for k in range(i, j) if lines[k].startswith("    items:"))
                lines.insert(last, f"      {g}: {{name: '{title}', icon: {icon}}}")
            elif g == "light":
                lines[head] = f"      {g}: {{name: '{title}', icon: {icon}}}"
            i, j = cat_range(lines, cat)
            rows = [k for k in range(i, j) if re.match(r"\s+- \{", lines[k])]
            mine = [k for k in rows if f"group: {g}," in lines[k]]
            at = (mine or rows)[-1] + 1
            lines[at:at] = [item(g, m, n, p, ids) for m, n, p in goods if m not in sold]
    _, j = cat_range(lines, "build")
    wood = ["  wood:", "    name: '&2&l木材家具'", "    icon: OAK_PLANKS", "    color: GREEN", "    desc: ['木板、去皮原木', '书架、展示框、工作台这类摆设']", "    groups:"]
    wood += [f"      {g}: {{name: '{title}', icon: {icon}}}" for g, (title, icon, _) in WOOD_GROUPS.items()]
    wood += ["    items:"] + [item(g, m, n, p, ids) for g, (_, _, goods) in WOOD_GROUPS.items() for m, n, p in goods]
    lines[j:j] = wood
    return "\n".join(lines).replace("desc: ['石砖、深板岩、砂岩、石英', '加工好的石材，省得自己烧']", "desc: ['石砖、深板岩、砂岩、石英、铜', '蛙明灯、红石灯这类照明方块也在这']")


def quests(t):
    t = t.replace("minecraft:ocean_monument", "minecraft:monument")
    return t.replace("key: minecraft:village_plains", "key: minecraft:village").replace("平原村庄", "村庄")


def quest_config(t):
    return t.replace("key: ocean_monument", "key: monument")


def daily(_):
    return (HERE / "daily.yml").read_text(encoding="utf-8")


JOBS = [("SG-Shop/shop.yml", shop), ("SG-Quest/quests.yml", quests), ("SG-Quest/config.yml", quest_config), ("SG-Quest/daily.yml", daily)]


def main():
    root = Path(sys.argv[1]) / "plugins"
    dry = "--dry-run" in sys.argv
    out = []
    for rel, fn in JOBS:   # 全部算好、检查过再写
        f = root / rel
        raw = f.read_bytes().decode("utf-8") if f.exists() else ""
        crlf = "\r\n" in raw
        old = raw.replace("\r\n", "\n")
        new = fn(old)
        if yaml:
            yaml.safe_load(new)
        out.append((f, old, new, crlf))
    for f, old, new, crlf in out:
        if old == new:
            print("不用改", f)
            continue
        print("改" if not dry else "会改", f, f"{len(old.splitlines())} → {len(new.splitlines())} 行")
        if not dry:
            b = f.with_name(f.name + SUFFIX)
            if f.exists() and not b.exists():
                shutil.copy2(f, b)
            f.write_bytes((new.replace("\n", "\r\n") if crlf else new).encode("utf-8"))


main()
