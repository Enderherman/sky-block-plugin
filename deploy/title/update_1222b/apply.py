#!/usr/bin/env python3
"""称号效果 + 章节称号 + 远征补记 + 商店下架（只改配置，不动 jar）。

    python -X utf8 -I apply.py <服务器目录> [--dry-run]

五个服都要跑：SG-Title/config.yml 换成新的称号表（数据库段和其它设置保持原样）。
目录里有 SG-Quest/quests.yml 且有章节 anjia 的（生存一区）另外改任务、远征和系统商店。
已有文件先备份成 .bak_20261222_v9；重复跑不会重复改。
"""
import re
import shutil
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
SUFFIX = ".bak_20261222_v9"

# 章节 → (称号 id, 奖励里显示的字)
CHAPTERS = {
    "anjia": ("tuohuang", "&a称号 [拓荒先锋]&f：多摔 3 格不掉血"),
    "dixia": ("shenkuang", "&b称号 [深渊矿工]&f：挖掘速度 +10%"),
    "xiajie": ("lieyan", "&c称号 [烈焰远征]&f：着火时间减半"),
    "modi": ("tulong", "&d称号 [屠龙勇士]&f：攻击力 +1"),
    "shouhu": ("shouhu", "&6称号 [圣光守护者]&f：生命上限 +2 颗心"),
    "tanxian": ("tanxian", "&e称号 [大探险家]&f：一格高的台阶直接走上去"),
    "tianyuan": ("tianyuan", "&2称号 [田园牧歌]&f：钓鱼运气 +1"),
    "lieren": ("liemo", "&4称号 [猎魔人]&f：护甲 +2"),
    "jineng": ("jueji", "&e称号 [身怀绝技]&f：攻击速度 +5%"),
    "mingshi": ("mingshi", "&3称号 [城中名士]&f：放方块、挖方块远 1 格"),
}
SHOP_DROP = ["BEACON", "SHULKER_BOX", "SHULKER_SHELL", "HEAVY_CORE", "TORCHFLOWER_SEEDS", "PITCHER_POD"]


def titles(t):
    new = (HERE / "titles.yml").read_text(encoding="utf-8")
    head, body = re.split(r"(?m)^titles:[ \t]*\n", t, maxsplit=1)
    have, known = set(re.findall(r"(?m)^  (\w+):", body)), set(re.findall(r"(?m)^  (\w+):", new.split("\ntitles:\n")[1]))
    if have - known:
        sys.exit(f"线上有新称号表里没有的称号，先别覆盖：{have - known}")
    # 去掉 titles 前面紧挨着的注释和旧的效果设置，其余（数据库、前缀……）原样保留
    lines = head.rstrip("\n").split("\n")
    while lines and (not lines[-1].strip() or lines[-1].startswith(("#", "effect-disabled-"))):
        lines.pop()
    return "\n".join(lines) + "\n\n" + new


def quests(t):
    parts = re.split(r"(?m)^(?=  \w+:\n)", t)
    seen = set()
    for i, p in enumerate(parts):
        cid = p.split(":", 1)[0].strip()
        if cid not in CHAPTERS or not re.match(r"  \w+:\n", p):
            continue
        seen.add(cid)
        if "\n    title: " in p:
            continue
        tid, text = CHAPTERS[cid]
        head, rest = p.split("\n    quests:\n", 1)
        head, n = re.subn(r"\n      - material: \w+\n(?:        .*\n)+?        trophy: true(?=\n|$)", "", head)
        assert n == 1, (cid, n)
        head = re.sub(r"\n      items:(?=\n      \w|\n    \w)", "", head)   # 只有纪念品的，items 整段去掉
        line = f"\n      - '{text}'"
        if "\n      text:" in head:
            head = head.replace("\n      text:", "\n      text:" + line, 1)
        else:
            head = re.sub(r"(\n    reward:(?:\n      .*)+)", lambda m: m.group(1) + "\n      text:" + line, head, count=1)
        parts[i] = head + f"\n    title: {tid}\n    quests:\n" + rest
    assert seen == set(CHAPTERS), set(CHAPTERS) - seen
    return "".join(parts)


def bounty(t):
    if "\n  makeup:" in t:
        return t
    # 第 0 期海底神殿的判定名写错，12-22 晚上才修好，之前去过的人都没记上
    return re.sub(r"(?m)^bounty:[ \t]*\n", lambda m: m.group(0) + "  # 某一期某个目标判定出错没记上时，给去过的人进服时补这么多钱（一人一次，不占名次）\n"
                  "  makeup: {period: 0, haidi: 5000}\n", t, count=1)


def shop(t):
    return "".join(l for l in t.splitlines(True) if not re.search(rf"^\s+- \{{.*material: ({'|'.join(SHOP_DROP)}),", l))


def main():
    root = Path(sys.argv[1]) / "plugins"
    dry = "--dry-run" in sys.argv
    jobs = [("SG-Title/config.yml", titles)]
    q = root / "SG-Quest/quests.yml"
    if q.exists() and re.search(r"(?m)^  anjia:", q.read_text(encoding="utf-8")):
        jobs += [("SG-Quest/quests.yml", quests), ("SG-Quest/config.yml", bounty), ("SG-Shop/shop.yml", shop)]
    out = []
    for rel, fn in jobs:   # 全部算好再写
        f = root / rel
        raw = f.read_bytes().decode("utf-8")
        old = raw.replace("\r\n", "\n")
        out.append((f, old, fn(old), "\r\n" in raw))
    for f, old, new, crlf in out:
        if old == new:
            print("不用改", f)
            continue
        print("会改" if dry else "改", f, f"{len(old.splitlines())} → {len(new.splitlines())} 行")
        if not dry:
            b = f.with_name(f.name + SUFFIX)
            if not b.exists():
                shutil.copy2(f, b)
            f.write_bytes((new.replace("\n", "\r\n") if crlf else new).encode("utf-8"))


main()
