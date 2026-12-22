#!/usr/bin/env python3
"""技能树 v2（2026-12-22）：改 AuraSkills 的 skills.yml / mana_abilities.yml / stats.yml / rewards。

用法：python -X utf8 -I apply_skills_v2.py <服务器目录> [--dry-run]
- 只改能力列表、钓鱼法力技能、幸运属性和每级奖励，别的行原样保留。
- 需要 SG-RPG 1.7.0（新能力在它里面注册），停服改或改完紧接着重启。
- 先把要改的文件备份成 *.bak_20261222_skills；已有备份就不覆盖。
"""
import pathlib
import re
import shutil
import sys

SUFFIX = ".bak_20261222_skills"

# 技能 → 能力列表（没有效果、已关掉的全部去掉，升级提示和界面就不会再写）
ABILITIES = {
    "farming": ["auraskills/farmer", "auraskills/repairing", "auraskills/geneticist", "sgrpg/farm_range"],
    "foraging": ["auraskills/forager", "sgrpg/axe_speed", "sgrpg/axe_save", "sgrpg/timber_fever"],
    "mining": ["auraskills/miner", "sgrpg/pick_speed", "sgrpg/pick_save", "sgrpg/ore_fever", "auraskills/hardened_armor"],
    "fishing": ["auraskills/fisher", "auraskills/recovery", "sgrpg/quick_hook", "sgrpg/tower_catch", "sgrpg/breath"],
    "excavation": ["auraskills/excavator", "sgrpg/shovel_speed", "sgrpg/shovel_save", "sgrpg/dig_sprint", "auraskills/anti_hunger"],
    "fighting": ["auraskills/parry", "auraskills/fighter", "auraskills/sword_master", "sgrpg/tower_hunter", "auraskills/bleed"],
}
NO_MANA = {"fishing"}   # 锋利鱼钩 = 鱼竿加攻击力，去掉

# 幸运的五种效果都关着，给「幸运」等于没给，换成有效果的属性：(属性, 数值, 每几级)
REWARDS = {
    "fishing": [("wisdom", 1, 1), ("health", 1, 5)],
    "mining": [("toughness", 1, 1), ("regeneration", 1, 2)],
    "enchanting": [("wisdom", 1, 1), ("regeneration", 1, 2)],
}


def block(lines, head, start=0, end=None):
    """返回 key 行 head 所在的段 (起, 止)；止 = 下一个缩进不更深的行。"""
    end = len(lines) if end is None else end
    for i in range(start, end):
        if re.match(rf"^\s*['\"]?{re.escape(head)}['\"]?:\s*(#.*)?$", lines[i]):
            ind = len(lines[i]) - len(lines[i].lstrip())
            j = i + 1
            while j < end:
                t = lines[j]
                cur = len(t) - len(t.lstrip())
                if t.strip() and (cur < ind or cur == ind and not t.lstrip().startswith("- ")):
                    break
                j += 1
            return i, j
    raise SystemExit(f"找不到 {head}，没有改动任何文件")


def patch_skills(text):
    lines = text.splitlines()
    for skill, abilities in ABILITIES.items():
        a, b = block(lines, f"auraskills/{skill}")
        i, j = block(lines, "abilities", a, b)
        ind = " " * (len(lines[i]) - len(lines[i].lstrip()))
        lines[i:j] = [lines[i]] + [f"{ind}  - {x}" for x in abilities]
        if skill in NO_MANA:
            a, b = block(lines, f"auraskills/{skill}")
            lines[a:b] = [t for t in lines[a:b] if not re.match(r"^\s*mana_ability:", t)]
    return "\n".join(lines) + "\n"


def set_enabled(text, head, value):
    lines = text.splitlines()
    a, b = block(lines, head)
    for i in range(a, b):
        if re.match(r"^\s*enabled:", lines[i]):
            lines[i] = re.sub(r"enabled:.*", f"enabled: {value}", lines[i])
            return "\n".join(lines) + "\n"
    raise SystemExit(f"{head} 里没有 enabled，没有改动任何文件")


def rewards(text, items):
    lines = text.splitlines()
    a, b = block(lines, "patterns")
    out = ["patterns:"]
    for stat, value, every in items:
        out += ["  - type: stat", f"    stat: {stat}", f"    value: {value}", "    pattern:", f"      interval: {every}"]
    lines[a:b] = out
    return "\n".join(lines) + "\n"


def main():
    if len(sys.argv) < 2:
        raise SystemExit(__doc__)
    base = pathlib.Path(sys.argv[1]) / "plugins" / "AuraSkills"
    new = {}
    p = base / "skills.yml"
    new[p] = patch_skills(p.read_text(encoding="utf-8"))
    p = base / "mana_abilities.yml"
    new[p] = set_enabled(p.read_text(encoding="utf-8"), "auraskills/sharp_hook", "false")
    p = base / "stats.yml"
    new[p] = set_enabled(p.read_text(encoding="utf-8"), "auraskills/luck", "false")
    for skill, items in REWARDS.items():
        p = base / "rewards" / f"{skill}.yml"
        new[p] = rewards(p.read_text(encoding="utf-8"), items)
    for p, text in new.items():
        if p.read_text(encoding="utf-8") == text:
            print("没变化", p)
            continue
        if "--dry-run" not in sys.argv:
            bak = p.with_name(p.name + SUFFIX)
            if not bak.exists():
                shutil.copy2(p, bak)
            p.write_text(text, encoding="utf-8", newline="\n")
        print("已改" if "--dry-run" not in sys.argv else "要改", p)


main()
