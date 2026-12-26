# 空岛、酸岛系统回收加食物（2026-12-26 用户要求，按两区自己的物价）：熟的比生的每个贵 0.2，干海带比海带贵 0.1；其余不高于原料回收价。
# 新开「熟食与料理」分类；烤马铃薯、干海带从马铃薯组、海带组里挪过来单独定价。生存一区的在 deploy/surv1/food_1226。
# 用法：python -X utf8 apply.py <sky1|acid1> <recycle.yml>                 只检查
#       python -X utf8 apply.py <sky1|acid1> <recycle.yml> --write <备份文件>  先备份再写；之后 sgshop reload
# 线上原料价和预期不一样就中止，不写。
import os, shutil, sys
import yaml

CATEGORY = ("food", "&e熟食与料理", "COOKED_BEEF")
ZONE = sys.argv[1]
KELP = {"sky1": 0.8, "acid1": 0.5}[ZONE]
# 两区开着「回收异常自动暂停」，额度写小了新组第二天就会被停收；不递减，额度不影响价格
QUOTA = 100000
# 原料现价（每个），用来核对
RAW = {"BEEF": 2, "PORKCHOP": 2, "MUTTON": 2, "CHICKEN": 0.5, "RABBIT": 2, "COD": 2.5, "SALMON": 2.5, "POTATO": 0.5, "KELP": KELP,
       "WHEAT": 1, "CARROT": 0.5, "BEETROOT": 1, "SUGAR": 1, "PUMPKIN": 1, "COCOA_BEANS": 1, "EGG": 0.25, "RED_MUSHROOM": 1}
# 组名、中文名、每个的价格、收什么
FOODS = [
    ("cooked_beef", "牛排", 2.2, {"COOKED_BEEF": 1}),
    ("cooked_porkchop", "熟猪排", 2.2, {"COOKED_PORKCHOP": 1}),
    ("cooked_mutton", "熟羊肉", 2.2, {"COOKED_MUTTON": 1}),
    ("cooked_rabbit", "熟兔肉", 2.2, {"COOKED_RABBIT": 1}),
    ("cooked_chicken", "熟鸡肉", 0.7, {"COOKED_CHICKEN": 1}),
    ("cooked_cod", "熟鳕鱼", 2.7, {"COOKED_COD": 1}),
    ("cooked_salmon", "熟鲑鱼", 2.7, {"COOKED_SALMON": 1}),
    ("baked_potato", "烤马铃薯", 0.7, {"BAKED_POTATO": 1}),
    ("dried_kelp", "干海带", round(KELP + 0.1, 1), {"DRIED_KELP": 1, "DRIED_KELP_BLOCK": 9}),
    # 农民 1 绿宝石换 6 个面包，所以比小麦价（3）低
    ("bread", "面包", 2, {"BREAD": 1}),
    ("cookie", "曲奇", 0.3, {"COOKIE": 1}),
    ("pumpkin_pie", "南瓜派", 2, {"PUMPKIN_PIE": 1}),
    ("cake", "蛋糕", 5.2, {"CAKE": 1}),
    ("golden_carrot", "金胡萝卜", 2, {"GOLDEN_CARROT": 1}),
    ("beetroot_soup", "甜菜汤", 5.8, {"BEETROOT_SOUP": 1}),
    ("rabbit_stew", "兔肉煲", 3.4, {"RABBIT_STEW": 1}),
    # 拿碗点哞菇就有，不能按蘑菇的价算
    ("mushroom_stew", "蘑菇煲/谜之炖菜", 0.3, {"MUSHROOM_STEW": 1, "SUSPICIOUS_STEW": 1}),
]
MOVED = {"BAKED_POTATO": "potato", "DRIED_KELP": "kelp", "DRIED_KELP_BLOCK": "kelp"}


def child(node, key):
    hit = [(k, v) for k, v in node.value if k.value == key]
    if len(hit) != 1:
        raise SystemExit("找不到或重复：" + key)
    return hit[0]


path = sys.argv[2]
with open(path, encoding="utf-8", newline="") as f:
    raw = f.read()
bom = raw.startswith("\ufeff")
text = raw.lstrip("\ufeff")
nl = "\r\n" if "\r\n" in text else "\n"
want = yaml.safe_load(text)
groups = want["groups"]

where = {}
for gid, g in groups.items():
    for m in g.get("materials") or {}:
        if m in where:
            raise SystemExit(f"{m} 同时在 {where[m]} 和 {gid}，先弄清楚")
        where[m] = gid


def price(m):
    g = groups[where[m]]
    e = g["materials"][m]
    count, mult = (e.get("count", 1), e.get("price-mult", 1)) if isinstance(e, dict) else (e, 1)
    return g["price"] / g.get("unit", 1) * count * mult


bad = [f"{m}：线上 {price(m) if m in where else '不收'}，预期 {v}" for m, v in RAW.items() if m not in where or abs(price(m) - v) > 1e-6]
bad += [f"{m} 不在 {g} 组" for m, g in MOVED.items() if where.get(m) != g]
bad += [f"{m} 已经在 {where[m]} 组" for f in FOODS for m in f[3] if m in where and m not in MOVED]
bad += [f"组名 {f[0]} 已存在" for f in FOODS if f[0] in groups]
if CATEGORY[0] in want["categories"]:
    bad.append("分类 food 已存在")
if bad:
    raise SystemExit("和预期不一样，中止：\n" + "\n".join(bad))

root = yaml.compose(text)
lines = text.splitlines(keepends=True)
if not lines[-1].endswith("\n"):
    lines[-1] += nl
gnode = child(root, "groups")[1]
cnode = child(root, "categories")[1]
gind = " " * gnode.value[0][0].start_mark.column
cind = " " * cnode.value[0][0].start_mark.column


def after(node):
    """一段内容结束后的行号（不算后面的空行和注释）。块状内容的结尾标在下一项开头，单个值和行内写法标在本行。"""
    block = isinstance(node, yaml.CollectionNode) and not node.flow_style
    end = node.end_mark.line + (0 if block else 1)
    while end > 0 and (not lines[end - 1].strip() or lines[end - 1].lstrip().startswith("#")):
        end -= 1
    return end


edits = []  # (起始行, 结束行, 新内容)
for m, gid in MOVED.items():
    k, v = child(child(child(gnode, gid)[1], "materials")[1], m)
    edits.append((k.start_mark.line, max(after(v), k.start_mark.line + 1), []))
cid, cname, cicon = CATEGORY
animal = child(cnode, "animal")[1]
edits.append((after(animal), after(animal), [f"{cind}{cid}:", f"{cind}  name: '{cname}'", f"{cind}  icon: {cicon}"]))
block = []
for gid, name, p, mats in FOODS:
    block += [f"{gind}{gid}:", f"{gind}  name: {name}", f"{gind}  category: {cid}", f"{gind}  unit: 1", f"{gind}  price: {p}",
              f"{gind}  quota: {QUOTA}", f"{gind}  decay: false", f"{gind}  icon: {next(iter(mats))}", f"{gind}  materials:"]
    block += [f"{gind}    {m}: {n}" for m, n in mats.items()]
last = gnode.value[-1][1]
edits.append((after(last), after(last), block))
for a, b, new in sorted(edits, key=lambda e: -e[0]):
    lines[a:b] = [x + nl for x in new]
text = "".join(lines).replace("# 不收：面包、熟肉（村民用绿宝石卖得很便宜）、", "# 2026-12-26 用户定：开始收熟肉、面包等熟食（food 分类）。不收：")

for m, gid in MOVED.items():
    del groups[gid]["materials"][m]
want["categories"][cid] = {"name": cname, "icon": cicon}
for gid, name, p, mats in FOODS:
    groups[gid] = {"name": name, "category": cid, "unit": 1, "price": p, "quota": QUOTA, "decay": False, "icon": next(iter(mats)), "materials": mats}
if yaml.safe_load(text) != want:
    raise SystemExit("改后核对不一致，中止")
for gid, name, p, mats in FOODS:
    print(f"{name}：{p}（{'、'.join(mats)}）")
if "--write" in sys.argv:
    bak = sys.argv[sys.argv.index("--write") + 1]
    if os.path.exists(bak):
        raise SystemExit("备份已存在，换个名字：" + bak)
    os.makedirs(os.path.dirname(os.path.abspath(bak)), exist_ok=True)
    shutil.copy2(path, bak)
    with open(path, "w", encoding="utf-8", newline="") as f:
        f.write(("\ufeff" if bom else "") + text)
    print("已写入，备份：" + bak)
else:
    print("只检查，没有写入")
