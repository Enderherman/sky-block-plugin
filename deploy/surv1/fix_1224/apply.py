#!/usr/bin/env python3
"""生存一区 12-24：木锄选区清不掉、磁石护符在领地世界不吸、菜单「功能」行重排。只在线上文件上合并。

    python -X utf8 -I apply.py <surv1 目录> <备份目录> [--dry-run]

每处先认原文再改：改过的跳过，认不出的报「没找到」并且整个不写。要写的文件先备份。
"""
import re
import shutil
import sys
from pathlib import Path

SELECT = """
# 木锄圈地：潜行点一下清空选区；另一个角在别的世界，或离得超过 max-side 格（圈不了），自动从新点的地方重新选
select:
  tool: WOODEN_HOE
  max-side: 200
"""
LINGDI = "lingdi, lingdi_nether, lingdi_the_end"


def once(s, a, b, what, bad):
    if b in s:
        return s
    if s.count(a) != 1:
        bad.append(f"没找到（{s.count(a)} 处）{what} | {a.strip()[:60]}")
        return s
    return s.replace(a, b)


def residence(s, bad):
    return once(s, "    SmartSelect: true\n", "    SmartSelect: false\n", "Residence/config.yml", bad)


def chinese(s, bad):
    f = "Residence/Language/Chinese.yml"
    s = once(s, "    TotalSize: '&e选区总大小: &6%1'\n", "    TotalSize: '&e两个角都选好了'\n", f, bad)
    return once(s, "&7两个角都选好后输入 &6/res create 名字'", "&7两个角都选好后输入 &6/res create 名字&7。点错了直接重新点，潜行点一下清空'", f, bad)


def gear(s, bad):
    """只动磁石那一段里的世界名单和说明，价格、半径不碰。"""
    m = re.search(r"\n  cishi_hufu:.*?(?=\n  \w+:|\n\S|\Z)", s, re.S)
    if not m:
        bad.append("没找到 SG-RPG/gear.yml 的 cishi_hufu")
        return s
    old = new = m.group(0)
    if "own-res-worlds" not in new:
        new, a = re.subn(r"([{ ]worlds: \[[^\]]*jianzhu)\]", rf"\1, {LINGDI}]", new, count=1)
        new, b = re.subn(r"(own-plot-worlds: \[jianzhu\])", rf"\1, own-res-worlds: [{LINGDI}]", new, count=1)
        new, c = re.subn(r"地皮世界只在自己的地皮里吸", "领地世界不吸别人领地里的；地皮世界只在自己的地皮里吸", new, count=1)
        if (a, b, c) != (1, 1, 1):
            bad.append(f"SG-RPG/gear.yml 磁石那段和预想的不一样 {a, b, c}")
            return s
    return s.replace(old, new)


def hologram(s, bad):
    return once(s, "&f1.框选范围：使用&e木锄&f左键点一个角、右键点对角", "&f1.框选范围：&e木锄&f左键点一个角、右键点对角，潜行点一下清空",
                "DecentHolograms/holograms/lingdi_help.yml", bad)


def lingdi(s, bad):
    return s if "\nselect:" in s else s.rstrip("\n") + "\n" + SELECT


def caidan(s, bad):
    """「功能」行按服主给的顺序排，只改格子。这一行必须正好是这五个按钮，不然不动。"""
    want = ["dipi", "lingdiguanli", "skills", "gonghui", "gonggaolan"]
    row = dict(re.findall(r"\n  (\w+):\n    slot: (3[7-9]|4[0-3])\n", s))
    if set(row) != set(want) or sorted(row.values()) != ["38", "39", "40", "41", "42"]:
        bad.append(f"caidan.yml 功能行和预想的不一样：{row}")
        return s
    for i, k in enumerate(want):
        s = s.replace(f"\n  {k}:\n    slot: {row[k]}\n", f"\n  {k}:\n    slot: {38 + i}\n")
    return s.replace("「功能」：我的技能 地皮管理 领地管理 我的公会 公告栏", "「功能」：地皮管理 领地管理 我的技能 我的公会 公告栏")


EDITS = {"zMenu/inventories/caidan.yml": caidan, "Residence/config.yml": residence, "Residence/Language/Chinese.yml": chinese, "SG-RPG/gear.yml": gear,
         "DecentHolograms/holograms/lingdi_help.yml": hologram, "SG-Lingdi/config.yml": lingdi}


def main():
    root, bak, dry = Path(sys.argv[1]) / "plugins", Path(sys.argv[2]), "--dry-run" in sys.argv
    out, bad = {}, []
    for rel, edit in EDITS.items():
        raw = (root / rel).read_bytes().decode("utf-8")
        s = raw.replace("\r\n", "\n")
        new = edit(s, bad)
        if new != s:
            out[rel] = new.replace("\n", "\r\n") if "\r\n" in raw else new
        else:
            print("不用改", rel)
    if bad:
        print("\n".join(bad))
        sys.exit("有认不出的地方，什么都没写")
    try:
        import yaml
        for s in out.values():
            yaml.safe_load(s)
        print("YAML 都能读")
    except ImportError:
        print("没有 PyYAML，跳过语法检查")
    for rel, s in out.items():
        print("改", rel)
        if not dry:
            to = bak / "plugins" / rel
            if not to.exists():
                to.parent.mkdir(parents=True, exist_ok=True)
                shutil.copy2(root / rel, to)
            (root / rel).write_bytes(s.encode("utf-8"))
    print("预演，没写" if dry else "写好了", len(out), "个文件")


main()
