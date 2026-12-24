#!/usr/bin/env python3
"""生存一区 12-22 六项更新的配置改动（不动 jar、不动世界）。

    python -X utf8 -I apply.py <surv1 目录> [--dry-run]

改 SG-Shop/shop.yml、SG-RPG/gear.yml、SG-Quest/config.yml、SG-Carry/config.yml。
每个文件先备份成 .bak_20261222_v6，写之前用 YAML 解析检查；重复跑不会重复加。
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
SUFFIX = ".bak_20261222_v6"

FRIENDLY = [  # id 前缀, 名字, 价格
    ("mule", "骡", 4000), ("trader_llama", "行商羊驼", 5000), ("ocelot", "豹猫", 4000), ("polar_bear", "北极熊", 5000),
    ("bat", "蝙蝠", 1500), ("strider", "炽足兽", 4000), ("skeleton_horse", "骷髅马", 10000), ("zombie_horse", "僵尸马", 10000),
    ("happy_ghast", "快乐恶魂", 20000), ("cod", "鳕鱼", 1500), ("salmon", "鲑鱼", 1500), ("tropical_fish", "热带鱼", 2000),
    ("pufferfish", "河豚", 2000), ("tadpole", "蝌蚪", 2000), ("squid", "鱿鱼", 2000), ("glow_squid", "发光鱿鱼", 3000),
    ("dolphin", "海豚", 5000), ("nautilus", "鹦鹉螺", 6000),
]
FARM = [
    ("villager", "村民", 15000, "刷铁塔、交易所、自动农田"), ("zombie_villager", "僵尸村民", 12000, "治好就是打折村民"),
    ("zombie", "僵尸", 6000, "刷铁塔里吓唬村民用"), ("iron_golem", "铁傀儡", 5000, "看家"),
    ("snow_golem", "雪傀儡", 3000, "雪球机、引怪"), ("copper_golem", "铜傀儡", 5000, "自动分拣箱子"),
    ("piglin", "猪灵", 5000, "以物易物机，放在下界才不会僵尸化"), ("hoglin", "疣猪兽", 4000, "猪肉机，放在下界才不会僵尸化"),
    ("slime", "史莱姆", 8000, "粘液球、展示"), ("magma_cube", "岩浆怪", 8000, "蛙明灯机"),
    ("endermite", "末影螨", 3000, "引末影人"), ("skeleton", "骷髅", 4000, "唱片机"), ("creeper", "苦力怕", 5000, "唱片机、猫防苦力怕"),
]


def shop(t):
    if "group: shengdian" in t:
        return t
    lines = t.split("\n")
    g = next(i for i, l in enumerate(lines) if re.match(r"\s+egg: \{name:", l))
    ind = re.match(r"\s*", lines[g]).group()
    lines[g] = f"{ind}egg: {{name: '友好生物', icon: COW_SPAWN_EGG}}"
    lines.insert(g + 1, f"{ind}shengdian: {{name: '生电用', icon: VILLAGER_SPAWN_EGG}}")
    last = max(i for i, l in enumerate(lines) if "group: egg," in l)
    ind = re.match(r"\s*", lines[last]).group()
    have = set(re.findall(r"material: (\w+)", t))
    new = []
    for key, name, price in FRIENDLY:
        m = key.upper() + "_SPAWN_EGG"
        if m not in have:
            new.append(f"{ind}- {{id: {key}_egg, group: egg, material: {m}, amount: 1, price: {price}, bulk: false, name: '&f{name}刷怪蛋'}}")
    for key, name, price, use in FARM:
        m = key.upper() + "_SPAWN_EGG"
        if m not in have:
            new.append(f"{ind}- {{id: {key}_egg, group: shengdian, material: {m}, amount: 1, price: {price}, bulk: false, "
                       f"name: '&f{name}刷怪蛋', lore: ['&7{use}']}}")
    lines[last + 1:last + 1] = new
    return "\n".join(lines).replace("desc: ['刷怪蛋、刷怪笼', '刷怪笼开服第 30 天开放']", "desc: ['友好生物、生电用的刷怪蛋']")


def gear(t):
    i = t.index("famu_fu:")
    j = t.index("kaishan_gao:", i)
    b = t[i:j]
    if "min-leaves" in b:
        return t
    b, n = re.subn(r"max-logs: \d+, radius: \d+, height: \d+, blocks-per-tick: \d+, cooldown-ms: \d+, replant: true",
                   "max-logs: 1024, radius: 16, height: 48, min-leaves: 5, blocks-per-tick: 128, cooldown-ms: 500, replant: true, "
                   "fast-leaves: true, leaf-start-ticks: 5, leaf-step-ticks: 2", b)
    assert n == 1, "伐木斧的参数和预想的不一样，手动看一下"
    b, n = re.subn(r"description: \[.*?\]", 'description: ["&e砍一下倒整棵树，自动补种", "&7只砍自然生成的树（要连着自然树叶）", '
                   '"&7树叶几秒内掉光；潜行时只砍一块"]', b, flags=re.S)
    assert n == 1
    return t[:i] + b + t[j:]


def quest(t):
    if "prompt-gap-minutes" in t:
        return t
    new = (HERE / "build-contest.yml").read_text(encoding="utf-8")
    i = re.search(r"^build-contest:", t, re.M).start()
    m = re.compile(r"^(#.*\n)*[\w-]+:", re.M).search(t, i + len("build-contest:"))
    return t[:i] + new + (t[m.start():] if m else "")


def carry(_):
    return (HERE.parent / "carry" / "config.yml").read_text(encoding="utf-8")


JOBS = [("SG-Shop/shop.yml", shop), ("SG-RPG/gear.yml", gear), ("SG-Quest/config.yml", quest), ("SG-Carry/config.yml", carry)]


def main():
    root = Path(sys.argv[1]) / "plugins"
    dry = "--dry-run" in sys.argv
    out = []
    for rel, fn in JOBS:   # 全部算好、检查过再写，任何一个不对就都不写
        f = root / rel
        raw = f.read_bytes().decode("utf-8")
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
            if not b.exists():
                shutil.copy2(f, b)
            f.write_bytes((new.replace("\n", "\r\n") if crlf else new).encode("utf-8"))


main()
