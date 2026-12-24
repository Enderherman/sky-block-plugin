"""7F 潜影贝怪「裂隙炮台」换成「裂隙铁傀儡」：只改线上配置，不碰方块。
用法：python -X utf8 apply_golem.py <surv1 目录> <tower_redo_1222 包目录> <备份目录> [--apply]
内部名 SG_T7_XingZhe_N/_S、血量、掉落、刷怪点都不变；不带 --apply 只报告。需要 PyYAML。"""
import os, re, shutil, sys
import yaml

BASE, PKG, BAK = os.path.join(sys.argv[1], "plugins"), os.path.join(sys.argv[2], "plugins"), sys.argv[3]
OLD, NEW = "裂隙炮台", "裂隙铁傀儡"
out, crlf = {}, {}


def read(rel, base=BASE):
    t = open(os.path.join(base, rel), "rb").read().decode("utf-8")
    if base == BASE:
        crlf[rel] = "\r\n" in t
    return t.replace("\r\n", "\n")


def block(t, k):
    m = re.search(rf"(?m)^{k}:\n(?:[ \t].*\n)+", t if t.endswith("\n") else t + "\n")
    if not m:
        sys.exit(f"停：找不到 {k}（什么都没写）")
    return m.group(0)


mm = "MythicMobs/"
rel = mm + "Mobs/shengguang_ta.yml"
t, p = read(rel), read(rel, PKG)
before = yaml.safe_load(t)
for k in ("SG_T7_XingZhe_N", "SG_T7_XingZhe_S"):
    a, b = block(t, k), block(p, k)
    b = re.sub(r"(?m)^  Health: .*$", f"  Health: {before[k]['Health']}", b)
    b = b.replace("  Options:\n", "  Options:\n    Despawn: false\n", 1)
    t = t.replace(a, b)
after = yaml.safe_load(t)
for k in before:
    if "SG_T7_XingZhe" not in k:
        assert before[k] == after[k], k
    else:
        assert before[k]["Drops"] == after[k]["Drops"] and before[k]["Health"] == after[k]["Health"], k
assert set(before) == set(after)
out[rel] = t

sdir = next(d for d in os.listdir(os.path.join(BASE, mm)) if d.lower() == "skills")
rel = mm + sdir + "/shengguang_ta.yml"
t = read(rel)
if "SG_T7_ZhenDi:\n" not in t:
    out[rel] = t.rstrip("\n") + "\n\n" + block(read(mm + "skills/shengguang_ta.yml", PKG), "SG_T7_ZhenDi")

for rel, n in (("DecentHolograms/holograms/shuaguai_ta7_n.yml", 1), ("DecentHolograms/holograms/shuaguai_ta7_s.yml", 1),
               ("SG-PvE/config.yml", 2), ("SG-RPG/config.yml", 2), ("zMenu/inventories/ta.yml", 1)):
    t = read(rel)
    if t.count(OLD) != n:
        sys.exit(f"停：{rel} 里「{OLD}」有 {t.count(OLD)} 处，应为 {n}（什么都没写）")
    u = t.replace(OLD, NEW)
    if rel.startswith("SG-PvE"):
        u, c = re.subn(r"(SG_T7_XingZhe: \{ name: \"[^\"]*\", hp: \d+, damage: )0,", r"\g<1>14,", u)
        assert c == 1
    out[rel] = u

for rel, t in out.items():
    yaml.safe_load(t)
    old = read(rel).split("\n")
    for l in t.split("\n"):
        if l not in old:
            print(rel, "+", l)
if "--apply" in sys.argv:
    for rel, t in out.items():
        d = os.path.join(BAK, rel); os.makedirs(os.path.dirname(d), exist_ok=True)
        shutil.copy2(os.path.join(BASE, rel), d)
        open(os.path.join(BASE, rel), "wb").write((t.replace("\n", "\r\n") if crlf[rel] else t).encode("utf-8"))
    print("已写", len(out), "个文件，备份在", BAK)
