"""杀戮尖塔重做（生存一区，2026-12-22）：改线上配置。

用法：python -X utf8 apply_redo.py <surv1 目录> <包目录> <备份目录> [--apply]
不带 --apply 只报告。先全部算好、每个 YAML 都能解析才写；写之前备份原文件。

规矩：掉落表、刷怪点、1F~3F 的怪、线上改过的血量都不动。只换 5F~8F 的怪和 4F/6F/8F 首领、世界首领，
以及跟着变的怪名、9F 落点。
"""
import os
import re
import shutil
import sys

import yaml

BASE, PKG, BAK = os.path.join(sys.argv[1], "plugins"), sys.argv[2], sys.argv[3]
APPLY = "--apply" in sys.argv
MM = "MythicMobs/"
NAMES = {"暗影剑士": "苍白窥伺者", "瘟疫巫师": "腐沼弓手", "深渊影卫": "深渊矛兵", "深渊术士": "焦骸射手",
         "深渊守望者": "深渊骑兵长", "虚空行者": "裂隙铁傀儡", "裂隙炮台": "裂隙铁傀儡", "裂隙巨兽": "风暴之眼", "王座卫士": "王座斧卫",
         "虚空法师": "王庭弩手", "王座近卫长": "王座骑士长"}
CODEX_DAMAGE = {"SG_T5_AnYing": 12, "SG_T5_JY": 0, "SG_T7_XingZhe": 14, "SG_T7_LieXi": 0, "SG_T7_JY": 0, "SG_T8_FaShi": 0,
                "SG_T6_JY": 20, "SG_T8_JY": 32, "SG_T6_Boss_ShenYuan": 22, "SG_T8_Boss_WangZuo": 40, "SG_World_DuoLuo": 23}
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
    return open(os.path.join(PKG, "plugins", rel), encoding="utf-8").read()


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
sdir = "Skills/" if os.path.isdir(os.path.join(BASE, MM + "Skills")) else "skills/"
rel = MM + sdir + "shengguang_ta.yml"
new = {k: trim(b).replace("分层刷怪塔", "杀戮尖塔").replace("刷怪塔", "杀戮尖塔") for k, b in blocks(pkg(MM + "skills/shengguang_ta.yml"))[1]}
swap(rel, new, lambda k: "_HF_" not in k and is_new(k))
print("[物品]")
new = {k: trim(b) for k, b in blocks(pkg(MM + "Items/shengguang_ta.yml"))[1]}
swap(MM + "Items/shengguang_ta.yml", new, lambda k: False)

print("[世界首领]")
rel = MM + "Mobs/shengguang_jinjie.yml"
head, bl = blocks(read(rel))
gone = [k for k, _ in bl if k in ("SG_World_DuoLuo", "SG_World_QiShi")]
out[rel] = head + "".join(b[len(trim(b)):] if k in gone else b for k, b in bl)
print("  从 shengguang_jinjie.yml 删", gone)
crlf[MM + "Mobs/sg_world_boss.yml"] = False
out[MM + "Mobs/sg_world_boss.yml"] = pkg(MM + "Mobs/sg_world_boss.yml")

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

# ---------- 名字、图鉴、9F 落点 ----------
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


rel = "SG-RPG/config.yml"
a = read(rel)
b = rename(a)
b, n1 = re.subn(r"(?m)^(  go-location: )\[0\.5, 256, 318\.5, 180\]", r"\1[0.5, 256, 335.5, 180]", b)
b, n2 = re.subn(r"(已经降临！)10000 血", r"\g<1>20000 血", b)
if (n1, n2) != (1, 1) and "335.5" not in b:
    die(f"SG-RPG 世界首领那几行对不上 {n1, n2}")
show(rel, a, b)
out[rel] = b

rel = "SG-PvE/config.yml"
a = read(rel)


def codex(m):
    k = m.group(2)
    mob = merged.get(k) or merged.get(k + "_N") or merged.get(k + "_W")
    hp = 20000 if k == "SG_World_DuoLuo" else mob["Health"] if mob and is_new(k) else m.group(4)
    dmg = CODEX_DAMAGE.get(k, m.group(5))
    return f"{m.group(1)}{k}: {{ name: {m.group(3)}, hp: {hp}, damage: {dmg}, drops:"


b = re.sub(r'(?m)^(\s+)(SG_\w+): \{ name: ("[^"]*"), hp: (\d+), damage: (\d+), drops:', codex, rename(a))
show(rel, a, b)
out[rel] = b

rel = "zMenu/inventories/ta.yml"
a = read(rel)
b = rename(a).replace("%player% 0.5 256 318.5 180 0", "%player% 0.5 256 335.5 180 0")
b = b.replace("material: WITHER_SKELETON_SKULL\n      name: \"&8&l5F", "material: PALE_OAK_SAPLING\n      name: \"&8&l5F")
b = b.replace("首领 深渊领主（30 分钟）", "首领 深渊领主（15 分钟）").replace("首领 王座之主（45 分钟）", "首领 王座之主（30 分钟）")
show(rel, a, b)
out[rel] = b

hd = "DecentHolograms/holograms/"
for f in sorted(os.listdir(os.path.join(BASE, hd))):
    if not re.match(r"shuaguai_ta\w*\.yml$", f):
        continue
    a = read(hd + f)
    b = rename(a).replace("深渊骑兵长 &7380 血", "深渊骑兵长 &7250 血")
    if "_ta9_" in f:
        b = re.sub(r"(?m)^(location: \S+):318\.5$", r"\1:335.5", b)
    if a != b:
        show(hd + f, a, b)
        out[hd + f] = b
crlf["SG-PvE/bosses.yml"] = False
out["SG-PvE/bosses.yml"] = pkg("SG-PvE/bosses.yml")

for r, t in out.items():
    if not isinstance(yaml.safe_load(t), dict):
        die(r + " 解析不了")

# ---------- 只报告，要人看 ----------
print("[其它文件里的旧怪名 / 旧落点，没动]")
for d, ds, fs in os.walk(BASE):
    ds[:] = [x for x in ds if x not in ("logs", "update", "cache", "backups", "CoreProtect", "PlaceholderAPI")]
    for f in fs:
        p = os.path.join(d, f)
        r = os.path.relpath(p, BASE).replace("\\", "/")
        if not f.endswith((".yml", ".yaml", ".json")) or r in out or os.path.getsize(p) > 3_000_000:
            continue
        t = open(p, "rb").read().decode("utf-8", "replace")
        for i, l in enumerate(t.split("\n"), 1):
            if re.search("|".join(NAMES) + r"|256(\.0)?[ ,:]+318\.5", l) and not l.lstrip().startswith("#"):
                print(f"   {r}:{i}: {l.strip()[:140]}")

# ---------- jar ----------
jars = [f for f in os.listdir(BASE) if re.match(r"SG-PvE.*\.jar$", f)]
upd = os.path.join(BASE, "update")
pend = [f for f in (os.listdir(upd) if os.path.isdir(upd) else [])]
print("[jar] 线上", jars, "；update 里", pend)
if len(jars) != 1:
    die("SG-PvE 的 jar 不是正好一个")

if not APPLY:
    print("只是报告，没有写")
    sys.exit()
if os.path.exists(BAK):
    die("备份目录已存在 " + BAK)
for r in out:
    p = os.path.join(BASE, r)
    if os.path.exists(p):
        q = os.path.join(BAK, "plugins", r)
        os.makedirs(os.path.dirname(q), exist_ok=True)
        shutil.copy2(p, q)
shutil.copy2(os.path.join(BASE, jars[0]), os.path.join(BAK, "plugins", jars[0]))
if jars[0] in pend:
    shutil.copy2(os.path.join(upd, jars[0]), os.path.join(BAK, "plugins", "update-" + jars[0]))
for r, t in out.items():
    p = os.path.join(BASE, r)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, "wb") as w:
        w.write((t.replace("\n", "\r\n") if crlf.get(r) else t).encode("utf-8"))
os.makedirs(upd, exist_ok=True)
shutil.copy2(os.path.join(PKG, "SG-PvE-1.1.0.jar"), os.path.join(upd, jars[0]))
print("已写入", len(out), "个文件；jar 放到 update/" + jars[0], "；备份在", BAK)
