"""6F 深渊骆驼速度改回原版 0.09（没写时 MythicMobs 会填 0.2，骑兵长冲刺快一倍多）。改完 mm reload。
用法：python -X utf8 apply_camel.py <子服目录> <备份目录> [--apply]"""
import os, re, shutil, sys
import yaml

rel = "MythicMobs/Mobs/shengguang_ta.yml"
f, bak = os.path.join(sys.argv[1], "plugins", rel), os.path.join(sys.argv[2], rel)
raw = open(f, "rb").read().decode("utf-8")
t = raw.replace("\r\n", "\n")
u, n = re.subn(r"(?m)^(SG_T6_JY_LT_[NSWE]:\n(?:  .*\n)*?  Options:\n)(?!(?:    .*\n)*    MovementSpeed:)", r"\1    MovementSpeed: 0.09\n", t)
a, b = yaml.safe_load(t), yaml.safe_load(u)
for k in b:
    if re.fullmatch(r"SG_T6_JY_LT_[NSWE]", k):
        assert b[k]["Options"].pop("MovementSpeed") == 0.09, k
assert a == b and n == 4, f"停：要改 4 处，找到 {n} 处，或还有别的变化"
print("骆驼速度要改", n, "处")
if "--apply" in sys.argv:
    os.makedirs(os.path.dirname(bak), exist_ok=True)
    if os.path.exists(bak):
        sys.exit("停：备份已存在")
    shutil.copy2(f, bak)
    open(f, "wb").write((u.replace("\n", "\r\n") if "\r\n" in raw else u).encode("utf-8"))
    print("已写，备份", bak)
