"""岛屿区（空岛 sky1、酸岛 acid1）第一批：杀戮尖塔 1F~8F 重做 + 新武器 + 神器 + 技能券。只改配置，不碰方块。

用法：python -X utf8 apply_first.py <sky1|acid1> <服务器目录> <备份目录> [--apply]
不带 --apply 只报告。先全部算好、每个 YAML 都能解析、核对都过才写；写之前备份原文件。可以在服务器开着时跑报告，--apply 要停服。

规矩：掉落表、刷怪点、1F~3F 的怪、线上改过的血量、旧装备的金币和材料都不动。没有 9F，原来的世界 BOSS 一行不改。
需要 PyYAML。尖塔内容取自 deploy/surv1/tower_redo_1222，SG-PvE 取自 worldboss_raid_1223。
"""
import os
import re
import shutil
import sys

import yaml

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(os.path.dirname(HERE)))
TOWER = os.path.join(REPO, "deploy/surv1/tower_redo_1222")
ZONE, BAK = sys.argv[1], sys.argv[3]
BASE = os.path.join(sys.argv[2], "plugins")
APPLY = "--apply" in sys.argv
MM = "MythicMobs/"

# 每个区的世界名和价格
ISLANDS = {"sky1": ["daoyu", "daoyu_nether", "daoyu_the_end"],
           "acid1": ["acidisland_world", "acidisland_world_nether", "acidisland_world_the_end"]}
if ZONE not in ISLANDS:
    sys.exit(f"还没有 {ZONE} 的世界名，先填 ISLANDS")
ISLAND = ISLANDS[ZONE]
GUILD = ["gonghui"] if ZONE == "sky1" else []
GOLD = {"yemingzhu": 30000, "baibao_dai": 50000, "cishi_hufu": 80000, "ronglu_gao": 120000, "shuangmo_gao": 80000, "famu_fu": 200000}
NOT_SOLD = ["kaishan_gao"]
ABILITY_WORLDS = ["shuaguai"] + ISLAND + GUILD       # 重锤腾空、三叉戟落雷：主城和 PVP 不行
SHENQI_OFF = ["zhucheng", "shuaguai", "pvp"]
JARS = {"SG-RPG": os.path.join(REPO, "deploy/sky1/second_1224/SG-RPG-1.9.5.jar"),
        "SG-PvE": os.path.join(REPO, "deploy/surv1/worldboss_raid_1223/SG-PvE-1.2.0.jar")}

NAMES = {"暗影剑士": "苍白窥伺者", "瘟疫巫师": "腐沼弓手", "深渊影卫": "深渊矛兵", "深渊术士": "焦骸射手",
         "深渊守望者": "深渊骑兵长", "虚空行者": "裂隙铁傀儡", "裂隙炮台": "裂隙铁傀儡", "裂隙巨兽": "风暴之眼", "王座卫士": "王座斧卫",
         "虚空法师": "王庭弩手", "王座近卫长": "王座骑士长"}
CODEX_DAMAGE = {"SG_T5_AnYing": 12, "SG_T5_JY": 0, "SG_T7_XingZhe": 14, "SG_T7_LieXi": 0, "SG_T7_JY": 0, "SG_T8_FaShi": 0,
                "SG_T6_JY": 20, "SG_T8_JY": 32, "SG_T6_Boss_ShenYuan": 22, "SG_T8_Boss_WangZuo": 40}
out, crlf = {}, {}


def die(msg):
    sys.exit("停：" + msg + "（什么都没写）")


def read(rel):
    if rel in out:
        return out[rel]
    t = open(os.path.join(BASE, rel), "rb").read().decode("utf-8")
    crlf[rel] = "\r\n" in t
    return t.replace("\r\n", "\n")


def pkg(rel):
    return open(os.path.join(TOWER, "plugins", rel), encoding="utf-8").read()


def blocks(text):
    """顶层键 → 整段文字（不含后面的注释）；另返回分段列表便于拼回。"""
    parts = re.split(r"(?m)^(?=[A-Za-z_][\w-]*:)", text)
    return parts[0], [(p.split(":", 1)[0], p) for p in parts[1:]]


def trim(b):
    """去掉块末尾的空行和顶格注释。"""
    ls = b.rstrip("\n").split("\n")
    while ls and (not ls[-1].strip() or ls[-1].startswith("#")):
        ls.pop()
    return "\n".join(ls) + "\n"


def swap(rel, new, replace):
    """live 文件里 replace 为真的块换成 new 里的，缺的追加到末尾。"""
    head, live = blocks(read(rel))
    if len(live) != len({k for k, _ in live}):
        die(rel + " 有重名")
    res, done = [head], set()
    for k, b in live:
        if k in new and replace(k):
            res.append(new[k] + b[len(trim(b)):])
            print("  换", k)
        else:
            res.append(b)
        done.add(k)
    add = [k for k in new if k not in done]
    if add:
        res.append("\n# ---- 2026-12-22 杀戮尖塔重做新增 ----\n" + "\n".join(new[k] for k in add))
        print("  加", " ".join(add))
    out[rel] = "".join(res)


def is_new(k):
    return bool(re.match(r"SG_T[5-8]_", k)) or k.startswith("SG_T4_Boss_") and "Summoner" not in k


# ---------- MythicMobs ----------
print("[怪物]")
rel = MM + "Mobs/shengguang_ta.yml"
live = yaml.safe_load(read(rel))
live_b = {k: trim(b) for k, b in blocks(read(rel))[1]}
new = {k: trim(b) for k, b in blocks(pkg(rel))[1]}
for k in new:
    b = new[k]
    for a, c in (("分层刷怪塔", "杀戮尖塔"), ("刷怪塔", "杀戮尖塔")):
        b = b.replace(a, c)
    if k in live and is_new(k):
        # 掉落照线上；血量照线上（6F 精英拆成骑手+坐骑、火灵按护盾阶段定，用新的）
        d = re.search(r"(?ms)^  Drops:\n.*?(?=^  [A-Za-z]|\Z)", live_b[k])
        if d:
            b = re.sub(r"(?ms)^  Drops:\n.*?(?=^  [A-Z]|\Z)", lambda _: d.group(0), b)
        if not re.match(r"SG_T6_JY_[NSWE]$|SG_T4_Boss_HuoLing$", k) and "Health" in live[k]:
            b = re.sub(r"(?m)^  Health: .*$", f"  Health: {live[k]['Health']}", b)
    if re.match(r"SG_T[5-8]_", k) and "Summoner" not in k and "Despawn:" not in b and "  Options:\n" in b and "_YJ_" not in k:
        b = b.replace("  Options:\n", "  Options:\n    Despawn: false\n", 1)
    new[k] = b
swap(rel, new, is_new)
merged = yaml.safe_load(out[rel])
for k in live:
    if live[k].get("Drops") != merged[k].get("Drops"):
        die(f"{k} 掉落变了")
    if not is_new(k) and live[k] != merged[k]:
        die(f"{k} 不该变")

print("[技能]")
# 用磁盘上真正的大小写：Windows 不分大小写，写错会把同一个文件当成两个，新技能被旧内容盖掉
sdir = next(f for f in os.listdir(os.path.join(BASE, MM)) if f.lower() == "skills") + "/"
rel = MM + sdir + "shengguang_ta.yml"
new = {k: trim(b).replace("分层刷怪塔", "杀戮尖塔").replace("刷怪塔", "杀戮尖塔") for k, b in blocks(pkg(MM + "skills/shengguang_ta.yml"))[1]}
swap(rel, new, lambda k: "_HF_" not in k and is_new(k))
print("[物品]")
new = {k: trim(b) for k, b in blocks(pkg(MM + "Items/shengguang_ta.yml"))[1]}
swap(MM + "Items/shengguang_ta.yml", new, lambda k: False)

# 用到的技能、物品、掉落、坐骑都得有定义
defs = {"s": set(), "m": set(), "d": set(), "i": set()}
used = set()
for sub, key in ((sdir, "s"), ("Mobs/", "m"), ("DropTables/", "d"), ("Items/", "i")):
    names = {MM + sub + f for f in os.listdir(os.path.join(BASE, MM + sub)) if f.endswith(".yml")} | {r for r in out if r.startswith(MM + sub)}
    for r in sorted(names):
        t = read(r) if r not in out else out[r]
        ks = list(yaml.safe_load(t) or {})
        dup = defs[key] & set(ks)
        if dup:
            die(f"{r} 和别的文件重名：{dup}")
        defs[key] |= set(ks)
        used |= {(r, w) for l in t.split("\n") if not l.lstrip().startswith("#") for w in re.findall(r"\bSG_\w+", l)}
known = set().union(*defs.values())
miss = sorted({w for _, w in used} - known)
print("  找不到定义的名字：", miss or "无")
if miss:
    die("有引用找不到定义")

# 刷怪点里用到的怪都得有定义
mobs = set(merged) | defs["m"]
spawners = os.path.join(BASE, MM + "Spawners")
if not os.path.isdir(spawners):
    spawners = os.path.join(BASE, MM + "spawners")
bad, n, every = set(), 0, {}
for d, _, fs in os.walk(spawners):
    for f in fs:
        t = open(os.path.join(d, f), encoding="utf-8").read()
        for sp in (yaml.safe_load(t) or {}).values() if f.endswith(".yml") else ():
            if isinstance(sp, dict) and "_Boss_" in str(sp.get("MobName")):
                every[sp["MobName"]] = int(sp.get("Cooldown", 0)) // 60
        for w in re.findall(r"(?m)^\s*MobName:\s*(\S+)", t):
            n += 1
            if w.startswith("SG_") and w not in mobs:
                bad.add(w)
print(f"[刷怪点] {n} 个，找不到的怪：{sorted(bad) or '无'}")
if bad:
    die("刷怪点用到了没有的怪")
print("  首领多少分钟一只（本区刷怪点）：", every)

# ---------- 名字、图鉴 ----------
def rename(t):
    return "\n".join(l if re.match(r"\s*(#|SG_(?!T\d|World))", l) else re.sub("|".join(NAMES), lambda m: NAMES[m.group()], l) for l in t.split("\n"))


def show(rel, a, b):
    a, b = a.split("\n"), b.split("\n")
    if len(a) != len(b):
        die(rel + " 行数变了")
    print(f"[{rel}] 改 {sum(x != y for x, y in zip(a, b))} 行")
    for x, y in zip(a, b):
        if x != y and not re.search(r"rank-exp: \d+, fighting-xp", x):
            print("   -", x.strip()[:150], "\n   +", y.strip()[:150])


def tower_name(t):
    """分层刷怪塔 → 杀戮尖塔；注释不动。"""
    return "\n".join(l if l.lstrip().startswith("#") else l.replace("分层刷怪塔", "杀戮尖塔").replace("刷怪塔", "杀戮尖塔") for l in t.split("\n"))


rel = "SG-RPG/config.yml"
a = read(rel)
b = tower_name(rename(a))
show(rel, a, b)
out[rel] = b

rel = "SG-PvE/config.yml"
a = read(rel)


def codex(m):
    k = m.group(2)
    mob = merged.get(k) or merged.get(k + "_N") or merged.get(k + "_W")
    hp = mob["Health"] if mob and is_new(k) else m.group(4)
    return f"{m.group(1)}{k}: {{ name: {m.group(3)}, hp: {hp}, damage: {CODEX_DAMAGE.get(k, m.group(5))}, drops:"


b = re.sub(r'(?m)^(\s+)(SG_\w+): \{ name: ("[^"]*"), hp: (\d+), damage: (\d+), drops:', codex, tower_name(rename(a)))
show(rel, a, b)
out[rel] = b

rel = "zMenu/inventories/ta.yml"
a = read(rel)
b = tower_name(rename(a)).replace("material: WITHER_SKELETON_SKULL\n      name: \"&8&l5F", "material: PALE_OAK_SAPLING\n      name: \"&8&l5F")
for k, name in (("SG_T6_Boss_ShenYuan", "深渊领主"), ("SG_T8_Boss_WangZuo", "王座之主")):   # 写本区实际的间隔
    if every.get(k):
        b = re.sub(rf"(首领 {name}（)\d+( 分钟）)", rf"\g<1>{every[k]}\2", b)
show(rel, a, b)
out[rel] = b

hd = "DecentHolograms/holograms/"
for f in sorted(os.listdir(os.path.join(BASE, hd))):
    if not re.match(r"(shuaguai_ta\w*|dk_shuaguai)\.yml$", f):
        continue
    a = read(hd + f)
    b = tower_name(rename(a)).replace("深渊骑兵长 &7380 血", "深渊骑兵长 &7250 血")
    if a != b:
        show(hd + f, a, b)
        out[hd + f] = b

rel = "zMenu/commands/commands.yml"
a = read(rel)
if "- 杀戮尖塔" not in a:
    b, k = re.subn(r"(?m)^( *)- 刷怪塔$", r"\1- 刷怪塔\n\1- 杀戮尖塔", a)
    if k != 1:
        die("commands.yml 里 /刷怪塔 别名对不上")
    out[rel] = b
    print(f"[{rel}] 加 /杀戮尖塔")

# 首领机制：去掉世界首领那一段
t = open(os.path.join(REPO, "deploy/surv1/worldboss_raid_1223/bosses.yml"), encoding="utf-8").read().replace("\r\n", "\n")
i = t.index("\n  SG_World_DuoLuo:")
if re.search(r"(?m)^  SG_(?!World_DuoLuo)\w+:", t[i:]):
    die("bosses.yml 里世界首领不是最后一段")
t = re.sub(r"(\n  #[^\n]*)+\Z", "", t[:i].rstrip("\n")) + "\n"
crlf["SG-PvE/bosses.yml"] = False
out["SG-PvE/bosses.yml"] = t
print("[bosses.yml]", " ".join(yaml.safe_load(t)["bosses"]))
miss = [k for k in yaml.safe_load(t)["bosses"] if k not in merged]
if miss:
    die(f"bosses.yml 里的首领没有怪：{miss}")

# ---------- 兑换装备 gear.yml：以新模板为底，本区已有的值全部保留 ----------
print("[gear.yml]")
rel = "SG-RPG/gear.yml"
live = yaml.safe_load(read(rel))
g = open(os.path.join(REPO, "sg-rpg/src/main/resources/gear.yml"), encoding="utf-8").read().replace("\r\n", "\n")


def piece(k):
    m = re.search(rf"(?m)^  {k}:\s+\{{.*\n(?:   .*\n)*", g)
    if not m:
        die("模板里找不到装备 " + k)
    return m


for k in NOT_SOLD:
    m = piece(k)
    g = g[:m.start()] + g[m.end():]
for k in list(yaml.safe_load(g)["pieces"]):
    gold = live["pieces"][k]["gold"] if k in live["pieces"] else GOLD.get(k)
    if gold is not None:
        m = piece(k)
        s, c = re.subn(r"gold: \d+", f"gold: {gold}", m.group(0))
        if c != 1:
            die(k + " 的 gold 对不上")
        if k in live["pieces"] and live["pieces"][k].get("cost") != yaml.safe_load(g)["pieces"][k]["cost"]:
            cost = ", ".join(f'"{x}": {y}' if ":" in x else f"{x}: {y}" for x, y in live["pieces"][k]["cost"].items())
            s, c = re.subn(r"cost: \{[^}]*\}", "cost: { " + cost + " }", s)
            if c != 1:
                die(k + " 的 cost 对不上")
        g = g[:m.start()] + s + g[m.end():]


def sub(pat, rep):
    global g
    g, c = re.subn(pat, lambda _: rep, g)
    if c != 1:
        die("模板对不上：" + pat)


ls = "[" + ", ".join(ISLAND) + "]"
sub(r"params: \{ worlds: \[ziyuan, ziyuan_nether, ziyuan_the_end\] \}", "params: { worlds: " + ls + " }")
sub(r"worlds: \[ziyuan, ziyuan_nether, ziyuan_the_end, jianzhu\], own-plot-worlds: \[jianzhu\]", f"worlds: {ls}, own-island-worlds: {ls}")
sub(r"资源世界自动夜视", "在岛上自动夜视")
sub(r"资源世界都吸；地皮世界只在自己的地皮里吸", "只在自己的岛上吸（队友的岛也算）")
sub(r"、3×3 挖掘", "")
sub(r"(?m)^weapon-ability-worlds: .*$", "weapon-ability-worlds: [" + ", ".join(ABILITY_WORLDS) + "]")
sub(r"(?m)^shenqi-disabled-worlds: .*$", "shenqi-disabled-worlds: [" + ", ".join(SHENQI_OFF) + "]")
new = yaml.safe_load(g)
diff = []


def compare(o, n, path):
    if isinstance(o, dict) and isinstance(n, dict):
        for k in o:
            if k not in n:
                diff.append(f"{path}{k}：本区有，新的没有（{o[k]}）")
            else:
                compare(o[k], n[k], f"{path}{k}.")
    elif o != n:
        diff.append(f"{path[:-1]}：{o} → {n}")


compare(live, new, "")
print("  新增装备：", {k: v["gold"] for k, v in new["pieces"].items() if k not in live["pieces"]})
print("  本区原有、合并后会变的（要人看）：", *(diff or ["无"]), sep="\n   ")
bad = [d for d in diff if re.match(r"pieces\.\w+\.(gold|cost|upgrade-from|enchants)", d) or "新的没有" in d]
if bad:
    die(f"旧装备的价格或内容会变：{bad}")
out[rel] = g

# ---------- SG-Shop 1.3.6 新增的「不在主城买东西收 6%」：空岛一直不收，写明 0 ----------
rel = "SG-Shop/config.yml"
a = read(rel)
if "remote-fee" not in (yaml.safe_load(a).get("shop") or {}):
    b, k = re.subn(r"(?m)^shop:[ ]*(#.*)?$", lambda m: m.group(0) + "\n  # 不在主城购买的手续费，0 = 不收\n  remote-fee: 0", a)
    if k != 1:
        die("SG-Shop/config.yml 找不到 shop 段")
    out[rel] = b
    print(f"[{rel}] 加 shop.remote-fee: 0")

# ---------- 其它文件：怪物播报、全息字、NPC 里的旧塔名一起改；别的只报告 ----------
RENAME_IN = ("MythicMobs/", "DecentHolograms/", "Citizens/", "FancyNpcs/", "ZNPCsPlus/")
for r in [x for x in out if x.startswith(RENAME_IN)]:
    out[r] = tower_name(out[r])
print("[其它文件里的旧怪名 / 旧塔名，没动]")
for d, ds, fs in os.walk(BASE):
    ds[:] = [x for x in ds if x not in ("logs", "update", "cache", "backups", "CoreProtect", "PlaceholderAPI")]
    for f in fs:
        p = os.path.join(d, f)
        r = os.path.relpath(p, BASE).replace("\\", "/")
        if not f.endswith((".yml", ".yaml", ".json")) or r in out or os.path.getsize(p) > 3_000_000:
            continue
        if r.startswith(RENAME_IN):
            a = read(r)
            b = tower_name(a)
            if a != b:
                show(r, a, b)
                out[r] = b
                continue
        for i, l in enumerate(open(p, "rb").read().decode("utf-8", "replace").split("\n"), 1):
            if re.search("|".join(NAMES) + "|刷怪塔", l) and not l.lstrip().startswith("#"):
                print(f"   {r}:{i}: {l.strip()[:140]}")

for r, t in out.items():
    if not isinstance(yaml.safe_load(t), dict):
        die(r + " 解析不了")

# ---------- jar ----------
upd = os.path.join(BASE, "update")
pend = os.listdir(upd) if os.path.isdir(upd) else []
target = {}
for k in JARS:
    have = [f for f in os.listdir(BASE) if re.match(k + r"-[\d.]+\.jar$", f)]
    if len(have) != 1 or not os.path.isfile(JARS[k]):
        die(f"{k} 的 jar 对不上：{have}")
    target[k] = have[0]
print("[jar] 线上", target, "；update 里", pend)

if not APPLY:
    print("只是报告，没有写")
    sys.exit()
if os.path.exists(BAK):
    die("备份目录已存在 " + BAK)
for r in [*out, *target.values(), *("update/" + f for f in target.values())]:
    p = os.path.join(BASE, r)
    if os.path.exists(p):
        q = os.path.join(BAK, "plugins", r)
        os.makedirs(os.path.dirname(q), exist_ok=True)
        shutil.copy2(p, q)
for r, t in out.items():
    p = os.path.join(BASE, r)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, "wb") as w:
        w.write((t.replace("\n", "\r\n") if crlf.get(r) else t).encode("utf-8"))
os.makedirs(upd, exist_ok=True)
for k, f in target.items():
    shutil.copy2(JARS[k], os.path.join(upd, f))
print("已写入", len(out), "个文件；jar 放到 update/；备份在", BAK)
