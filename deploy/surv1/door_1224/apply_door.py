"""塔里的怪改成走出房门才放回（SG-PvE 1.2.1 负责），去掉 MythicMobs 里按离中心距离拉回的技能。
用法：python -X utf8 apply_door.py <子服目录> <备份目录> [--apply]    生存一区和空岛都能用
只改三个文件：MythicMobs 的 Mobs、skills 两份 shengguang_ta.yml，和 SG-PvE/config.yml 加一行 door-heal。
其它内容一个字不动；不带 --apply 只报告。需要 PyYAML。"""
import os, re, shutil, sys
import yaml

BASE, BAK = os.path.join(sys.argv[1], "plugins"), sys.argv[2]
out, crlf = {}, {}


def read(rel):
    t = open(os.path.join(BASE, rel), "rb").read().decode("utf-8")
    crlf[rel] = "\r\n" in t
    return t.replace("\r\n", "\n")


def strip_mobs(d):
    return {k: {**v, "Skills": [s for s in v["Skills"] if "_HF_" not in s]} if v.get("Skills") else v for k, v in d.items()}


rel = "MythicMobs/Mobs/shengguang_ta.yml"
t = read(rel)
u, n1 = re.subn(r"(?m)^  - skill\{s=SG_T\d_HF_[NSWEB]\} @self ~onTimer:20\n", "", t)
u = re.sub(r"(?m)^  Skills:\n(?!  - )", "", u)
a, b = strip_mobs(yaml.safe_load(t)), yaml.safe_load(u)
assert {k: {x: y for x, y in v.items() if y != []} for k, v in a.items()} == b, "怪物配置除了拉回还有别的变化"
assert "_HF_" not in u, "还有没认出来的拉回写法"
out[rel] = u

sdir = next(d for d in os.listdir(os.path.join(BASE, "MythicMobs")) if d.lower() == "skills")
rel = f"MythicMobs/{sdir}/shengguang_ta.yml"
t = read(rel)
u, n2 = re.subn(r"(?m)^SG_T\d_HF_[NSWEB]:\n(?:[ \t].*\n)+", "", t)
u = re.sub(r"(?m)^# 拉回：.*$", "# 拉回：由 SG-PvE 负责，走出房门才放回（tower-contain）。", u)
a, b = yaml.safe_load(t), yaml.safe_load(u)
assert {k: v for k, v in a.items() if "_HF_" not in k} == b and "_HF_" not in u, "技能配置除了拉回还有别的变化"
out[rel] = u

rel = "SG-PvE/config.yml"
t = read(rel)
a = yaml.safe_load(t)
if "tower-contain" not in a:
    t = t.rstrip("\n") + "\n\ntower-contain:\n  enabled: true\n"
if "door-heal" not in (a.get("tower-contain") or {}):
    u, n = re.subn(r"(?m)^tower-contain:\n", "tower-contain:\n  # 走出房门被放回时，回复已损失血量的比例（0 = 不回血）\n  door-heal: 0.5\n", t)
    assert n == 1
    out[rel] = u
    b = yaml.safe_load(u)
    assert b["tower-contain"].pop("door-heal") == 0.5 and b["tower-contain"] == (a.get("tower-contain") or {"enabled": True})

print(f"去掉拉回：怪物里 {n1} 行，技能 {n2} 个；要改 {len(out)} 个文件")
if "--apply" in sys.argv and (n1 or n2 or len(out) == 3):
    for rel, t in out.items():
        d = os.path.join(BAK, rel); os.makedirs(os.path.dirname(d), exist_ok=True)
        if os.path.exists(d):
            sys.exit(f"停：备份已存在 {d}")
        shutil.copy2(os.path.join(BASE, rel), d)
    for rel, t in out.items():
        open(os.path.join(BASE, rel), "wb").write((t.replace("\n", "\r\n") if crlf[rel] else t).encode("utf-8"))
    print("已写，备份在", BAK)
