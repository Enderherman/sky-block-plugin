#!/usr/bin/env python3
"""补齐第三方插件里还是英文、玩家看得到的提示。只换列出来的键，其余一个字不动。

用法：python hanhua.py <dev 目录> [--check]
  dev 目录下面是各服文件夹（lobby、sky1、acid1、surv1、mini1）。只用标准库。
  先备份成 原名.bak_hanhua1224；再跑一遍不会重复改。
"""
import re
import shutil
import sys
from pathlib import Path

SERVERS = ["lobby", "sky1", "acid1", "surv1", "mini1"]

# zMenu/messages.yml：顶层键 -> 新值（写成 yml 单引号字符串）
ZMENU = {
    "and": "和",
    "vinventory-error": "&c菜单打不开，内部出错了，请告诉管理员。&8（&7菜单：%id%&8）",
    "time-hour": "%02d %hour% %02d 分钟 %02d %second%",
    "format-second": "秒", "format-seconds": "秒",
    "format-minute": "分钟", "format-minutes": "分钟",
    "format-hour": "小时", "format-hours": "小时",
    "format-day": "天", "format-days": "天",
    "format-month": "个月", "format-months": "个月",
    "format-year": "年", "format-years": "年",
    "command-syntax-error": "&c用法不对，应该这样输入&7：&a%syntax%",
    "command-no-permission": "&c你没有权限用这个指令。",
    "command-no-console": "&c这个指令只有玩家能用。",
    "command-no-arg": "&c没有这样的指令参数。",
    "command-player-not-found": "&c找不到玩家 &f%player%&c。",
    "inventory-not-found": "&c找不到菜单 &f%toName%&c（在 &f%name%&c 里）。",
    "inventory-open-other": "&a已给 &3%player%&a 打开菜单 &f%name%&a。",
    "inventory-open-success": "&a已打开菜单 &f%name%&a。",
    "inventory-open-error-inventory": "&c找不到菜单 &f%name%&c。",
    "inventory-open-error-command": "&c找不到指令 &f%name%&c。",
    "inventory-open-error-player": "&c找不到玩家，请写上玩家名。",
    "inventory-open-error-console": "&c只有玩家能打开菜单。",
    "dialog-not-supported": "&c你的游戏版本不支持这个菜单，至少要 &f%version%&c。",
    "give-item-success-self": "&a你收到了物品 &f%itemId%&a。",
    "placeholder-never": "从不",
    "list-empty": "&c没有可用的菜单。",
    "currency-not-enough": "&c你的钱不够。",
    "currency-error": "&c交易没有完成，没有扣你任何东西。",
    "command-argument-integer": "&c参数 &f%argument%&c 要填整数。",
    "command-argument-string": "&c参数 &f%argument%&c 要填文字。",
    "command-argument-boolean": "&c参数 &f%argument%&c 要填 true 或 false。",
    "command-argument-double": "&c参数 &f%argument%&c 要填数字。",
    "command-argument-online-player": "&c参数 &f%argument%&c 要填在线玩家的名字。",
    "command-argument-player": "&c参数 &f%argument%&c 要填玩家名。",
    "command-argument-entity": "&c参数 &f%argument%&c 要填生物。",
    "command-argument-location": "&c参数 &f%argument%&c 要填坐标。",
    "command-argument-material": "&c参数 &f%argument%&c 要填物品类型。",
    "command-argument-block": "&c参数 &f%argument%&c 要填方块。",
    "command-argument-world": "&c参数 &f%argument%&c 要填世界名。",
}
# 其余文件：整行里的原文 -> 新文，原文必须正好出现一次
ZMENU_LINES = [("  message: '&cPlease wait a little between two clicks.'", "  message: '&c点得太快了，稍等一下再点。'")]
AUCTION_LINES = [
    ('      DATE_DESC: "Newest First"', '      DATE_DESC: "最新在前"'),
    ('      DATE_ASC: "Oldest First"', '      DATE_ASC: "最早在前"'),
    ('      PRICE_DESC: "Highest Price"', '      PRICE_DESC: "价格从高到低"'),
    ('      PRICE_ASC: "Lowest Price"', '      PRICE_ASC: "价格从低到高"'),
    ('      BUYER_ASC: "Buyer A-Z"', '      BUYER_ASC: "买家名 A 到 Z"'),
    ('      BUYER_DESC: "Buyer Z-A"', '      BUYER_DESC: "买家名 Z 到 A"'),
]
MARRY_LINES = [('          - " __Marry Commands__"', '          - "&d&l 婚姻指令"')]


def top_keys(lines, table, notes):
    """替换顶层键。值折行时，后面缩进的续行一起换掉。"""
    out, i, seen = [], 0, set()
    while i < len(lines):
        m = re.match(r"([A-Za-z0-9-]+):(?: |$)", lines[i])
        if not m or m.group(1) not in table:
            out.append(lines[i])
            i += 1
            continue
        key = m.group(1)
        seen.add(key)
        out.append("%s: '%s'" % (key, table[key].replace("'", "''")))
        i += 1
        while i < len(lines) and lines[i].startswith(" "):
            i += 1
    notes += ["没有这个键：" + k for k in table if k not in seen]
    return out


def replace_lines(lines, pairs, notes):
    out = list(lines)
    for old, new in pairs:
        n = out.count(old)
        if n == 1:
            out[out.index(old)] = new
        elif new not in out:
            notes.append("原文出现 %d 次，没改：%s" % (n, old.strip()))
    return out


def handle(f, table, pairs, check):
    if not f.exists():
        return
    raw = f.read_bytes().decode("utf-8")
    nl = "\r\n" if "\r\n" in raw else "\n"
    lines = raw.split(nl)
    notes = []
    new = replace_lines(top_keys(lines, table, notes) if table else lines, pairs, notes)
    text = nl.join(new)
    print(f, "不用改" if text == raw else ("要改" if check else "已改"))
    for n in notes:
        print("   注意：" + n)
    if text != raw and not check:
        bak = f.with_name(f.name + ".bak_hanhua1224")
        if not bak.exists():
            shutil.copy2(f, bak)
        tmp = f.with_name(f.name + ".tmp_hanhua")
        tmp.write_bytes(text.encode("utf-8"))
        tmp.replace(f)


def main():
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    if len(args) != 1 or not Path(args[0]).is_dir():
        sys.exit(__doc__)
    check = "--check" in sys.argv
    for s in SERVERS:
        p = Path(args[0]) / s / "plugins"
        handle(p / "zMenu/messages.yml", ZMENU, ZMENU_LINES, check)
        handle(p / "zAuctionHouse/inventories/history.yml", {}, AUCTION_LINES, check)
        handle(p / "MarriageMaster/lang/cn.yml", {}, MARRY_LINES, check)


if __name__ == "__main__":
    main()
