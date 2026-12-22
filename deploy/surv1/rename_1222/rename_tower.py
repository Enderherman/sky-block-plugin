"""生存一区：分层刷怪塔 → 杀戮尖塔，主菜单按钮 → 神器商店-道具兑换（2026-12-22 用户定）。

用法：python -X utf8 rename_tower.py <surv1 目录> <备份目录> [--apply]
不带 --apply 只报告。只换显示文字；注释行、/ta 指令别名、内部 id 不动。先全部算好、YAML 都能解析、除名字外完全一样才写。
"""
import os
import re
import shutil
import sys

import yaml

FILES = [
    "zMenu/inventories/caidan.yml", "zMenu/inventories/ta.yml",
    "DecentHolograms/holograms/dk_shuaguai.yml",
    "SG-Quest/quests.yml", "SG-Quest/daily.yml",
    "SG-PvE/config.yml", "SG-RPG/config.yml",
    "MythicMobs/Mobs/shengguang_ta.yml", "MythicMobs/skills/shengguang_ta.yml",
]
ALIAS = "zMenu/commands/commands.yml"


def rn(s):
    return s.replace("分层刷怪塔", "杀戮尖塔").replace("刷怪塔", "杀戮尖塔")


def deep(o):
    if isinstance(o, dict):
        return {k: deep(v) for k, v in o.items()}
    if isinstance(o, list):
        return [deep(v) for v in o]
    return rn(o) if isinstance(o, str) else o


base, bak = os.path.join(sys.argv[1], "plugins"), sys.argv[2]
apply = "--apply" in sys.argv
out = {}
for f in FILES + [ALIAS]:
    raw = open(os.path.join(base, f), "rb").read()
    text = raw.decode("utf-8")
    old = yaml.safe_load(text)
    if f == ALIAS:
        m = re.findall(r"(?m)^( *)- 刷怪塔(\r?)$", text)
        if "- 杀戮尖塔" in text:
            continue
        if len(m) != 1:
            sys.exit(f"{f}：/ta 别名对不上")
        new = re.sub(r"(?m)^( *)- 刷怪塔(\r?)$", r"\1- 刷怪塔\2\n\1- 杀戮尖塔\2", text)
        old["commands"]["ta"]["aliases"].insert(old["commands"]["ta"]["aliases"].index("刷怪塔") + 1, "杀戮尖塔")
        ok = yaml.safe_load(new) == old
    else:
        new = "".join(l if l.lstrip().startswith("#") else rn(l) for l in text.splitlines(keepends=True))
        want = deep(old)
        if f.endswith("caidan.yml"):
            if "神器商店-道具兑换" not in new:
                if new.count('&l道具兑换"') != 1:
                    sys.exit("caidan.yml 找不到「道具兑换」按钮")
                new = new.replace('&l道具兑换"', '&l神器商店-道具兑换"')
                want["items"]["duihuan"]["item"]["name"] = "&5&l神器商店-道具兑换"
        ok = yaml.safe_load(new) == want
    if not ok:
        sys.exit(f"{f}：改完和预期不一样，什么都没写")
    n = sum(a != b for a, b in zip(text.splitlines(), new.splitlines())) if f != ALIAS else 1
    print(f"{f}: 改 {n} 行")
    if new != text:
        out[f] = new.encode("utf-8")
if apply:
    for f in out:
        d = os.path.join(bak, f)
        if os.path.exists(d):
            sys.exit(f"备份已存在：{d}，没有写任何文件")
    for f in out:
        d = os.path.join(bak, f)
        os.makedirs(os.path.dirname(d), exist_ok=True)
        shutil.copy2(os.path.join(base, f), d)
    for f, data in out.items():
        with open(os.path.join(base, f), "wb") as w:
            w.write(data)
print("已写入" if apply else "只是报告，没有写")
