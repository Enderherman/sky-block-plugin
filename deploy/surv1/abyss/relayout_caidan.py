"""圣光菜单（生存一区）新排布，2026-12-22 用户同意的版本。

用法：python -X utf8 relayout_caidan.py <线上 caidan.yml> <输出目录>
只读原文件，在输出目录写 caidan.yml 和 paihang.yml。按钮内容原样搬，只改格子和下面写明的几处文字；对不上就报错退出，不写文件。
"""
import os
import re
import sys

import yaml

SLOT = {
    "qiandao": 0, "info": 4, "lobby": 8,
    "dipi_home": 11, "lingdi": 12, "spawn": 13, "ziyuan": 14, "fumo": 15,
    "shuaguai": 20, "xuanshang": 22, "tujian": 23, "yanwu": 24,
    "sd": 29, "huishou": 30, "shangdian": 31, "auction": 32, "duihuan": 33,
    "skills": 38, "dipi": 39, "lingdiguanli": 40, "gonghui": 41, "gonggaolan": 42,
    "renwu": 49, "jingji": 51, "close": 53,
}
LABEL = {"background": "[1,2,3,5,6,7,45,46,48,50,52]", "label_chuansong": "[9,17]",
         "label_jiaoyi": "[27,35]", "label_gongneng": "[36,44]"}
TOPS = {"baltop": 10, "ranktop": 12, "skilltop": 14, "guildtop": 16}
DROP = {"label_paihang"}

HEAD = """# 生存一区总菜单（2026-12-22 按服主同意的演示重排，relayout_caidan.py 生成）。Shift+F、右键时钟或 /caidan（/cd）打开
# 第一行 签到 · 个人信息 · 回大厅
# 第二行「传送」：我的地皮 领地世界 圣光主城 资源世界 免费附魔
# 第三行「战斗」：杀戮尖塔 深渊之塔 悬赏板 怪物图鉴 PVP 试炼场
# 第四行「交易」：系统商店 系统回收 花园市集 拍卖行 神器商店-道具兑换
# 第五行「功能」：我的技能 地皮管理 领地管理 我的公会 公告栏
# 最后一行：排行榜（paihang.yml）· 生存任务 · 经济指南 · 关闭。每日委托、藏宝图在生存任务里，不放主菜单。改完 /zm reload
"""
NEW = """  label_zhandou:
    slots: [18,26]
    item:
      material: RED_STAINED_GLASS_PANE
      name: "&c&l战斗"
      lore:
        - "&f刷怪、爬塔、PVP"
  shenyuan:
    slot: 21
    item:
      material: ENDER_EYE
      name: "&5&l深渊之塔"
      lore:
        - "&f每层随机场景，打完三选一祝福，看你能爬多高"
        - "&f每 5 层一个首领，倒下就结束，按层数发奖"
        - ""
        - "&a死亡不掉落 &f· 也可以输入 &e/shenyuan"
        - "&e点击打开"
    actions:
      - type: close
      - type: player-command
        commands:
          - "shenyuan"
  paihang:
    slot: 47
    item:
      material: GOLD_BLOCK
      name: "&6&l排行榜"
      lore:
        - "&f金币 · 军衔 · 技能 · 公会"
        - ""
        - "&e点击打开"
    actions:
      - type: inventory
        inventory: "paihang"
"""
PH_HEAD = """# 排行榜（2026-12-22 从总菜单第五行搬出来）。改完 /zm reload
name: "&8圣光之城 · 排行榜"
size: 27
items:
  background:
    slots: [0,1,2,3,4,5,6,7,8,9,11,13,15,17,19,20,21,22,23,24,25]
    item:
      material: GRAY_STAINED_GLASS_PANE
      name: "&r"
  back:
    slot: 18
    item:
      material: ARROW
      name: "&f&l返回总菜单"
    actions:
      - type: inventory
        inventory: "caidan"
  close:
    slot: 26
    item:
      material: BARRIER
      name: "&c&l关闭"
    actions:
      - type: close
"""


def swap(block, old, new):
    if block.count(old) != 1:
        sys.exit(f"原文对不上，没有改：{old!r} 出现 {block.count(old)} 次")
    return block.replace(old, new)


def reslot(block, value):
    out, n = re.subn(r"(?m)^    slots?: .*$", f"    {'slots' if str(value).startswith('[') else 'slot'}: {value}", block, count=1)
    if n != 1:
        sys.exit("有按钮找不到 slot 行")
    return out


def slots(doc):
    used = []
    for k, v in doc["items"].items():
        used += [(s, k) for s in (v["slots"] if "slots" in v else [v["slot"]])]
    if len({s for s, _ in used}) != len(used):
        sys.exit("格子重复")
    return dict(used)


src, outdir = sys.argv[1:3]
text = open(src, encoding="utf-8").read()
old = yaml.safe_load(text)
head, body = text.split("\nitems:\n", 1)
top = "\n".join(l for l in head.split("\n") if not l.startswith("#"))
parts = re.split(r"(?m)^  (\w+):[ \t]*\n", body)
blocks = {parts[i]: parts[i + 1].rstrip() + "\n" for i in range(1, len(parts), 2)}
want = set(SLOT) | set(LABEL) | set(TOPS) | DROP
if parts[0].strip() or set(blocks) != want or set(old["items"]) != want:
    sys.exit(f"按钮和预期不一样，没有改：多 {set(blocks) - want}，少 {want - set(blocks)}")

blocks["duihuan"] = swap(blocks["duihuan"], "神器商店", "神器商店-道具兑换")
blocks["jingji"] = swap(blocks["jingji"], "在别处用 /hs 收 5%", "在别处用 /hs 收 6%")
blocks["label_jiaoyi"] = swap(blocks["label_jiaoyi"], "买、卖、兑换、拍卖、悬赏", "买、卖、兑换、拍卖")

cd = HEAD + top.strip("\n") + "\nitems:\n"
for k in LABEL:
    cd += f"  {k}:\n" + reslot(blocks[k], LABEL[k])
cd += NEW
for k in SLOT:
    cd += f"  {k}:\n" + reslot(blocks[k], SLOT[k])
ph = PH_HEAD
for k in TOPS:
    ph += f"  {k}:\n" + reslot(blocks[k], TOPS[k])

new, tops = yaml.safe_load(cd), yaml.safe_load(ph)
touched = {"duihuan", "jingji", "label_jiaoyi"}
for k in want - DROP:
    a = dict(old["items"][k])
    b = dict((tops if k in TOPS else new)["items"][k])
    for d in (a, b):
        d.pop("slot", None)
        d.pop("slots", None)
    if k not in touched and a != b:
        sys.exit(f"按钮 {k} 内容变了，没有写文件")
if new["name"] != old["name"] or new["size"] != 54:
    sys.exit("标题或大小变了")
grid = slots(new)
slots(tops)
empty = [s for s in range(54) if s not in grid]
if empty != [10, 16, 19, 25, 28, 34, 37, 43]:
    sys.exit(f"空格子不对：{empty}")
os.makedirs(outdir, exist_ok=True)
for name, data in (("caidan.yml", cd), ("paihang.yml", ph)):
    with open(os.path.join(outdir, name), "w", encoding="utf-8", newline="\n") as f:
        f.write(data)
for r in range(6):
    print(" | ".join(f"{grid.get(r * 9 + c, '-'):>15}" for c in range(9)))
print("排行榜：", sorted(slots(tops).items()))
