#!/usr/bin/env python3
"""领地 / 地皮面板和汉化，只给生存一区。不重启、不重载，重启后生效。

    python -X utf8 -I apply.py <surv1 目录> [--dry-run]

改动：SG-Lingdi 1.2.0 放进 plugins/update；Residence 中文提示词；PlotSquared 中文只合并改过的几条
（线上那份另有改动，不整个覆盖）；CMILib 换中文；领地名字允许用中文。
已有文件先备份成 .bak_20261223_lingdi；重复跑不会重复改。
"""
import json
import re
import shutil
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
SUFFIX = ".bak_20261223_lingdi"
DRY = "--dry-run" in sys.argv
PLUGINS = Path(sys.argv[1]) / "plugins"


def write(path, new):
    old = path.read_bytes() if path.exists() else None
    if old == new:
        print("没有变化", path)
        return
    print("更新" if old is not None else "新增", path)
    if DRY:
        return
    backup = path.with_name(path.name + SUFFIX)
    if old is not None and not backup.exists():
        shutil.copy2(path, backup)
    path.write_bytes(new)


def once(path, pattern, repl, done):
    text = path.read_bytes().decode("utf-8")
    if done not in text:
        text, n = re.subn(pattern, lambda _: repl, text, flags=re.M)
        if n != 1:
            sys.exit(f"{path} 里找到 {n} 处 {pattern}，应该正好 1 处，没改")
    write(path, text.encode("utf-8"))


residence, cmilib = PLUGINS / "Residence", PLUGINS / "CMILib"
zh = PLUGINS / "PlotSquared/lang/messages_zh.json"
live = json.loads(zh.read_text(encoding="utf-8"))
patch = json.loads((HERE / "lang/messages_zh_patch.json").read_text(encoding="utf-8"))

once(residence / "config.yml", r"^  ResidenceNameRegex: .*?(?=\r?$)", r"  ResidenceNameRegex: '[^a-zA-Z0-9\-\_\u4e00-\u9fa5]'", r"\u4e00-\u9fa5")
once(cmilib / "config.yml", r"^Language: EN(?=\r?$)", "Language: CN", "Language: CN")
write(cmilib / "Translations/Locale_CN.yml", (HERE / "lang/Locale_CN.yml").read_bytes())
write(residence / "Language/Chinese.yml", (HERE / "lang/Chinese.yml").read_bytes())
write(zh, (json.dumps(live | patch, ensure_ascii=False, indent=2) + "\n").encode("utf-8"))
if not DRY:
    (PLUGINS / "update").mkdir(exist_ok=True)
write(PLUGINS / "update/SG-Lingdi-1.0.0.jar", (HERE / "SG-Lingdi-1.2.0.jar").read_bytes())
