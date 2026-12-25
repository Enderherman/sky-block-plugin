# 生存一区冰类回收价（2026-12-24 用户定）：冰 0.2、浮冰 2、蓝冰 10。只改 ice 组，其余不动。
# 用法：python -X utf8 ice.py <recycle.yml>                 只检查
#       python -X utf8 ice.py <recycle.yml> --write <备份文件>   先备份再写；之后 sgshop reload
import os, shutil, sys
import yaml

NEW = {"price": 0.2, "PACKED_ICE": 10, "BLUE_ICE": 50}   # 浮冰 = 10 份 = 2 金币，蓝冰 = 50 份 = 10 金币

def child(node, key):
    hit = [v for k, v in node.value if k.value == key]
    if len(hit) != 1:
        raise SystemExit("找不到或重复：" + key)
    return hit[0]

path = sys.argv[1]
with open(path, encoding="utf-8", newline="") as f:
    raw = f.read()
bom = raw.startswith("\ufeff")
text = raw.lstrip("\ufeff")
want = yaml.safe_load(text)
g = want["groups"]["ice"]
m = g["materials"]
if set(m) != {"ICE", "PACKED_ICE", "BLUE_ICE"} or not all(isinstance(v, (int, float)) for v in m.values()) or m["ICE"] != 1:
    raise SystemExit(f"ice 组和预期不一样，中止：{g}")
print("改前：冰 %g、浮冰 %g、蓝冰 %g" % tuple(g["price"] * m[k] for k in ("ICE", "PACKED_ICE", "BLUE_ICE")))
node = child(child(yaml.compose(text), "groups"), "ice")
mats = child(node, "materials")
spots = [(child(node, "price"), NEW["price"])] + [(child(mats, k), NEW[k]) for k in ("PACKED_ICE", "BLUE_ICE")]
for n, v in sorted(spots, key=lambda s: -s[0].start_mark.index):
    text = text[:n.start_mark.index] + str(v) + text[n.end_mark.index:]
g["price"] = NEW["price"]
m["PACKED_ICE"], m["BLUE_ICE"] = NEW["PACKED_ICE"], NEW["BLUE_ICE"]
if yaml.safe_load(text) != want:
    raise SystemExit("改后核对不一致，中止")
print("改后：冰 %g、浮冰 %g、蓝冰 %g" % tuple(g["price"] * m[k] for k in ("ICE", "PACKED_ICE", "BLUE_ICE")))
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
