#!/usr/bin/env python3
"""给 SG-Title 的配置加一个空岛公会周冠军称号 yunduan。各服都要加，称号才能跨服显示。

    python -X utf8 -I title.py <服目录> [<服目录> ...] [--check]

只在 titles 里加一段，改过的跳过；写之前备份成 config.yml.bak_20261223_guild_daily。
"""
import shutil
import sys
from pathlib import Path

ENTRY = """  yunduan:
    display: "&b&l[云端之盟]"
    how: "空岛一区公会对抗周上周第一名的公会成员（每周交接）"
"""
ANCHOR = "  tuohuang:\n"


def main():
    check = "--check" in sys.argv
    for d in (Path(a) for a in sys.argv[1:] if not a.startswith("--")):
        f = d / "plugins/SG-Title/config.yml"
        raw = f.read_bytes().decode("utf-8")
        s = raw.replace("\r\n", "\n")
        if "\n  yunduan:\n" in s:
            print("没变", f)
            continue
        if s.count(ANCHOR) != 1:
            sys.exit(f"找不到插入位置：{f}")
        s = s.replace(ANCHOR, ENTRY + ANCHOR)
        print("要改" if check else "改好", f)
        if not check:
            bak = f.with_name(f.name + ".bak_20261223_guild_daily")
            if not bak.exists():
                shutil.copy2(f, bak)
            f.write_bytes((s.replace("\n", "\r\n") if "\r\n" in raw else s).encode("utf-8"))


main()
