"""空岛一区第二批：深渊之塔、求购、新刷怪蛋。只合并配置、放 jar，不碰地图。

用法：python -X utf8 apply_second.py <sky1 目录> <备份目录> [--limits] [--apply]
  不带 --apply 只报告，开着服也能跑；--apply 要停服。
  --limits  连上限一起改（动物、村民激活范围 0，实体碰撞 8）。服主同意以后才带。
全部算好、YAML 都能解析、核对都过才写，写之前备份原文件。改过的地方会跳过。需要 PyYAML。
塔里「走出房门才放回」另外跑 deploy/surv1/door_1224/apply_door.py，军需官用同目录的 npc-军需官.txt。
"""
import os
import re
import shutil
import sys

import yaml

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(os.path.dirname(HERE)))
ROOT, BAK = sys.argv[1], sys.argv[2]
APPLY, LIMITS = "--apply" in sys.argv, "--limits" in sys.argv
PLUG = os.path.join(ROOT, "plugins")
# 插件名 → 新 jar。线上已有同名插件就放 update/，没有就直接放 plugins/
JARS = {n: os.path.join(HERE, f"{n}-{v}.jar") for n, v in (("SG-Abyss", "1.0.3"), ("SG-Qiugou", "1.2.0"), ("SG-PvE", "1.2.1"), ("SG-RPG", "1.9.5"))}
out, crlf = {}, {}


def die(msg):
    sys.exit("停：" + msg + "（什么都没写）")


def read(rel):
    if rel in out:
        return out[rel]
    p = os.path.join(ROOT, rel)
    if not os.path.isfile(p):
        die("没有文件 " + rel)
    t = open(p, "rb").read().decode("utf-8")
    crlf[rel] = "\r\n" in t
    return t.replace("\r\n", "\n")


def put(rel, t):
    if rel not in crlf or t != read(rel):
        out[rel] = t


def once(t, pat, new, what):
    r, n = re.subn(pat, lambda _: new, t, flags=re.M)
    if n != 1:
        die(f"{what} 找到 {n} 处，应为 1 处")
    return r


# ---------- 深渊之塔：周榜奖金减半，不发称号（称号全服共用，生存一区已经在交接） ----------
print("[深渊之塔]")
rel = "plugins/SG-Abyss/config.yml"
if os.path.exists(os.path.join(ROOT, rel)):
    print("  已有配置，不动")
else:
    t = open(os.path.join(REPO, "sg-abyss/src/main/resources/config.yml"), encoding="utf-8").read().replace("\r\n", "\n")
    t = once(t, r"^  champion-title: shenyuan$", '  champion-title: ""', "周冠军称号")
    for a, b in ((8000, 4000), (5000, 2500), (3000, 1500)):
        t = once(t, rf"^    (\d): \{{gold: {a}, shards: (120|80|50)\}}$(?=(?:\n    .*)*\n  team:)",
                 {4000: "    1: {gold: 4000, shards: 120}", 2500: "    2: {gold: 2500, shards: 80}", 1500: "    3: {gold: 1500, shards: 50}"}[b], f"单人榜 {a}")
    i = t.index("\n  team:\n")
    head, team = t[:i], t[i:]
    for a, b in ((5000, 2500), (3000, 1500), (2000, 1000)):
        if team.count(f"gold: {a},") != 1:
            die(f"组队榜 {a} 对不上")
        team = team.replace(f"gold: {a},", f"gold: {b},")
    t = head + team
    out[rel] = t
    c = yaml.safe_load(t)
    print("  周榜单人", [v["gold"] for v in c["week"]["solo"].values()], "组队", [v["gold"] for v in c["week"]["team"].values()])
    # 奖励用到的物品本区都得有
    have = set()
    d = os.path.join(PLUG, "MythicMobs")
    for sub in os.listdir(d):
        if sub.lower() == "items":
            for f in os.listdir(os.path.join(d, sub)):
                if f.endswith(".yml"):
                    have |= set(yaml.safe_load(open(os.path.join(d, sub, f), encoding="utf-8").read()) or {})
    miss = set(re.findall(r"\bSG_\w+", t)) - have
    if miss:
        die(f"本区没有这些奖励物品：{sorted(miss)}")

rel = "plugins/SG-RPG/gear.yml"
t = read(rel)
m = re.search(r"(?m)^weapon-ability-worlds: \[(.*)\]$", t)
if not m:
    die("gear.yml 找不到 weapon-ability-worlds")
if "shenyuan" not in m.group(1):
    put(rel, t[:m.start(1)] + "shenyuan, " + t[m.start(1):])
print("  腾空、落雷能用的世界：", yaml.safe_load(read(rel))["weapon-ability-worlds"])

# ---------- 主菜单 ----------
print("[主菜单]")
rel = "plugins/zMenu/inventories/caidan.yml"
t = read(rel)
menu = yaml.safe_load(t)
if "shenyuan" not in menu["items"]:
    used = {s for v in menu["items"].values() for s in (v["slots"] if "slots" in v else [v["slot"]])}
    if 21 in used:
        die("主菜单 21 格已经有东西")
    src = open(os.path.join(REPO, "deploy/surv1/abyss/relayout_caidan.py"), encoding="utf-8").read()
    b = src[src.index("  shenyuan:\n    slot: 21\n"):src.index("  paihang:\n    slot: 47\n")]
    t = once(t, r"^  xuanshang:$", b + "  xuanshang:", "悬赏板按钮")
    t = t.replace("（21 格留给深渊之塔）", "深渊之塔 ", 1)
if "/qg" not in t:
    t = once(t, r'^        - "&f也可以输入 /pm"$', '        - "&f也可以输入 /pm"\n        - "&f想收东西输入 /qg，发布求购等人来卖"', "拍卖行说明")
put(rel, t)
print("  深渊之塔在", yaml.safe_load(t)["items"]["shenyuan"]["slot"], "格")

# ---------- 求购：/pm 归插件管 ----------
print("[求购]")
rel = "commands.yml"
t = read(rel)
a = (yaml.safe_load(t) or {}).get("aliases") or {}
if "pm" in a:
    print("  去掉服务器别名 pm →", a["pm"])
    u = once(t, r"^  pm:[ ]*\n(?:  +- .*\n?)+", "", "commands.yml 的 pm 别名")
    left = (yaml.safe_load(u) or {}).get("aliases")
    if not left:
        u = once(u, r"^aliases:[ ]*$", "aliases: {}", "aliases")
        left = {}
    if left != {k: v for k, v in a.items() if k != "pm"}:
        die("commands.yml 别的别名变了")
    put(rel, u)
else:
    print("  没有 pm 别名")
# 拍卖行自己也占着 /pm（生存一区早就去掉了）；不去掉的话 /pm buy 会被它接走，提示「找不到这个指令」
rel = "plugins/zAuctionHouse/config.yml"
t = read(rel)
al = yaml.safe_load(t)["commands"]["main-command"]["aliases"]
if "pm" in al:
    u = once(t, r"^      - pm\b.*\n", "", "拍卖行的 pm 别名")
    if yaml.safe_load(u)["commands"]["main-command"]["aliases"] != [x for x in al if x != "pm"]:
        die("拍卖行别的别名变了")
    put(rel, u)
print("  拍卖行的别名：", al, "→", yaml.safe_load(read(rel))["commands"]["main-command"]["aliases"])
gate = yaml.safe_load(read("plugins/SG-Shop/config.yml")).get("newbie-gate")
print("  新手限制：", gate)
for d, ds, fs in os.walk(PLUG):
    ds[:] = [x for x in ds if x not in ("logs", "update", "cache", "backups", "CoreProtect")]
    for f in fs:
        p = os.path.join(d, f)
        if f.endswith((".yml", ".yaml")) and os.path.getsize(p) < 3_000_000:
            for i, l in enumerate(open(p, "rb").read().decode("utf-8", "replace").split("\n"), 1):
                if re.match(r"\s*(-\s*)?[\"']?/?(qg|qiugou|求购|收购|shenyuan|syt|abyss)[\"']?:?\s*$", l):
                    print(f"  看看有没有撞指令：{os.path.relpath(p, PLUG)}:{i}: {l.strip()}")

# ---------- 刷怪蛋：照生存一区现在卖的补，已有的价格不动 ----------
print("[刷怪蛋]")
rel = "plugins/SG-Shop/shop.yml"
t = read(rel)
row = re.compile(r"^\s+- \{id: (\w+), group: (egg|shengdian), material: (\w+_SPAWN_EGG), .*?price: (\d+)")
have = set(re.findall(r"material: (\w+_SPAWN_EGG)\b", t))
surv = [(m.group(3), m.group(2), int(m.group(4)), l.strip()) for l in open(os.path.join(REPO, "deploy/surv1/shop/shop.yml"), encoding="utf-8") if (m := row.match(l))]
add = [x for x in surv if x[0] not in have]
if add:
    ls = t.split("\n")
    if "group: shengdian" not in t:
        g = [i for i, l in enumerate(ls) if re.match(r"\s+egg: \{", l)]
        if len(g) != 1:
            die("商店里找不到刷怪蛋分组")
        ind = re.match(r"\s*", ls[g[0]]).group()
        ls[g[0]] = ind + "egg: {name: '友好生物', icon: COW_SPAWN_EGG}"
        ls.insert(g[0] + 1, ind + "shengdian: {name: '生电用', icon: VILLAGER_SPAWN_EGG}")
    at = [i for i, l in enumerate(ls) if row.match(l)]
    ind = re.match(r"\s*", ls[at[-1]]).group()
    ls[at[-1] + 1:at[-1] + 1] = [ind + x[3] for x in add]
    t = "\n".join(ls)
    ids = re.findall(r"- \{id: (\w+),", t)
    if len(ids) != len(set(ids)):
        die("商品 id 重复")
    put(rel, t)
print("  原来就有：", sorted(have))
print("  新加：", {x[0].replace("_SPAWN_EGG", ""): x[2] for x in add})
print("  本区有、生存一区不卖的（没动）：", sorted(have - {x[0] for x in surv}))
drops = """TURTLE_SCUTE ARMADILLO_SCUTE NAUTILUS_SHELL INK_SAC GLOW_INK_SAC IRON_INGOT GOLD_INGOT GOLD_NUGGET PORKCHOP LEATHER COD SALMON
TROPICAL_FISH PUFFERFISH SNOWBALL SNOW_BLOCK COPPER_INGOT TORCHFLOWER_SEEDS TORCHFLOWER PITCHER_POD SLIME_BALL MAGMA_CREAM STRING BONE ROTTEN_FLESH
RABBIT_FOOT RABBIT_HIDE FEATHER EGG HONEYCOMB HONEY_BOTTLE QUARTZ OBSIDIAN CRYING_OBSIDIAN ENDER_PEARL BLACKSTONE SOUL_SAND SHULKER_SHELL
OCHRE_FROGLIGHT GOAT_HORN AMETHYST_SHARD EMERALD NETHER_BRICK GRAVEL FIRE_CHARGE SPECTRAL_ARROW IRON_NUGGET POPPY""".split()
price = {}
for g in yaml.safe_load(read("plugins/SG-Shop/recycle.yml"))["groups"].values():
    for k, v in (g.get("materials") or {}).items():
        n, x = (v.get("count", 1), v.get("price-mult", 1)) if isinstance(v, dict) else (v, 1)
        price[k] = round(g["price"] * n * x, 3)
print("  这些怪的产物本区回收价：", {k: price.get(k, "不收") for k in drops})

# ---------- 世界中文名、小贴士 ----------
print("[小改动]")
rel = "plugins/TAB/config.yml"
t = read(rel)
if "shenyuan:" in t:
    print("  TAB 已有 shenyuan")
elif len(m := re.findall(r"(?m)^ +shuaguai: .*$", t)) == 1:
    ind = re.match(r" +", m[0]).group()
    put(rel, t.replace(m[0], m[0] + f"\n{ind}shenyuan: 深渊之塔"))
    print("  TAB 加 深渊之塔")
else:
    print("  TAB 里 shuaguai 有", len(m), "处，没动，要人看")
rel = "plugins/SG-Hub/config.yml"
if os.path.exists(os.path.join(ROOT, rel)):
    t = read(rel)
    tip = [l for l in t.split("\n") if "小贴士" in l and l.lstrip().startswith("- ")]
    new = [x for x in ("输入 &a/shenyuan &f爬深渊之塔，每周按最高层数发奖", "输入 &a/qg &f发布求购，等别人把东西卖给你",
                       "输入 &a/ta &f去杀戮尖塔，战利品用 &a/dh &f换装备") if x.split("&f")[0].strip() not in t]
    if tip and new:
        ind = re.match(r"\s*", tip[-1]).group()
        put(rel, t.replace(tip[-1], "\n".join([tip[-1]] + [f'{ind}- "&e小贴士：&f{x}"' for x in new]), 1))
    print("  小贴士原有", len(tip), "条，加", len(new) if tip else 0, "条")

# ---------- 上限 ----------
pw, sp = "config/paper-world-defaults.yml", "spigot.yml"
a = yaml.safe_load(read(sp))["world-settings"]["default"]["entity-activation-range"]
print("[上限] 现在", a, "碰撞", yaml.safe_load(read(pw)).get("collisions", {}).get("max-entity-collisions"))
if LIMITS:
    t = read(sp)
    i = t.index("    entity-activation-range:\n")
    b = t[i:]
    for k in ("animals", "villagers"):
        b, n = re.subn(rf"(?m)^(      {k}: )\d+$", r"\g<1>0", b, count=1)
        if n != 1:
            die("spigot.yml 找不到 " + k)
    put(sp, t[:i] + b)
    put(pw, once(read(pw), r"^  max-entity-collisions: \d+$", "  max-entity-collisions: 8", "实体碰撞"))
    print("  改成", yaml.safe_load(out[sp])["world-settings"]["default"]["entity-activation-range"], "碰撞 8")

for r, t in out.items():
    if not isinstance(yaml.safe_load(t), dict):
        die(r + " 解析不了")

# ---------- jar ----------
upd = os.path.join(PLUG, "update")
target, live_jar = {}, []
for k, src in JARS.items():
    if not os.path.isfile(src):
        die("缺 " + src)
    have = [f for f in os.listdir(PLUG) if re.match(k + r"-[\w.]+\.jar$", f)]
    if len(have) > 1:
        die(f"{k} 有好几个 jar：{have}")
    live_jar += ["plugins/" + f for f in have]   # 开过服后会被 update 里的新版顶掉，回退要用
    target[k] = "plugins/update/" + have[0] if have else "plugins/" + os.path.basename(src)
print("[jar]", target, "；update 里现在有", os.listdir(upd) if os.path.isdir(upd) else [])
print("[要写]", *out, sep="\n  ")
if not APPLY:
    sys.exit("只是报告，没有写")
if os.path.exists(BAK):
    die("备份目录已存在 " + BAK)
for r in [*out, *target.values(), *live_jar]:
    p = os.path.join(ROOT, r)
    if os.path.exists(p):
        q = os.path.join(BAK, r)
        os.makedirs(os.path.dirname(q), exist_ok=True)
        shutil.copy2(p, q)
os.makedirs(BAK, exist_ok=True)
with open(os.path.join(BAK, "新增的文件.txt"), "w", encoding="utf-8") as w:   # 回退时要删掉的
    w.write("\n".join(r for r in [*out, *target.values()] if not os.path.exists(os.path.join(ROOT, r))))
for r, t in out.items():
    p = os.path.join(ROOT, r)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, "wb") as w:
        w.write((t.replace("\n", "\r\n") if crlf.get(r) else t).encode("utf-8"))
os.makedirs(upd, exist_ok=True)
for k, r in target.items():
    shutil.copy2(JARS[k], os.path.join(ROOT, r))
print("已写", len(out), "个文件、", len(target), "个 jar；备份在", BAK)
