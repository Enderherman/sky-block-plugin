# 生存一区降价（2026-12-26 用户定）：犰狳鳞甲回收 10 → 3；藏宝图金币（宝箱和帮手）减半；深渊单层金币上限 400 → 250。
# 用法：python -X utf8 apply.py <surv1 目录>                  只检查
#       python -X utf8 apply.py <surv1 目录> --write <备份目录>  先备份再写
# 写完热重载：sgshop reload、sgquest reload、shenyuan reload。旧值对不上就整体中止，什么都不写。
import os, shutil, sys
import yaml

FILES = {
    "plugins/SG-Shop/recycle.yml": [
        (["groups", "armadillo_scute", "price"], 10, 3),
    ],
    "plugins/SG-Quest/treasure.yml": [
        (["tiers", "common", "money"], [3000, 5000], [1500, 2500]),
        (["tiers", "common", "helper"], 1000, 500),
        (["tiers", "rare", "money"], [10000, 16000], [5000, 8000]),
        (["tiers", "rare", "helper"], 2500, 1250),
        (["tiers", "legend", "money"], [40000, 60000], [20000, 30000]),
        (["tiers", "legend", "helper"], 8000, 4000),
    ],
    "plugins/SG-Abyss/config.yml": [
        (["rewards", "gold-max"], 400, 250),
    ],
}


def find(node, keys):
    for key in keys:
        hit = [v for k, v in node.value if k.value == key]
        if len(hit) != 1:
            raise SystemExit("找不到或重复：" + ".".join(keys))
        node = hit[0]
    return node


def edit(path, changes):
    with open(path, encoding="utf-8", newline="") as f:
        raw = f.read()
    bom = raw.startswith("\ufeff")
    text = raw.lstrip("\ufeff")
    want, root, spots = yaml.safe_load(text), yaml.compose(text), []
    for keys, old, new in changes:
        parent = want
        for key in keys[:-1]:
            parent = parent[key]
        if parent[keys[-1]] != old:
            raise SystemExit(f"旧值对不上，中止：{path} {'.'.join(keys)} = {parent[keys[-1]]}，应为 {old}")
        parent[keys[-1]] = new
        node = find(root, keys)
        pairs = zip(node.value, new) if isinstance(new, list) else [(node, new)]
        spots += [(n.start_mark.index, n.end_mark.index, str(v)) for n, v in pairs]
        print(f"{os.path.basename(path)} {'.'.join(keys)}：{old} → {new}")
    for start, end, value in sorted(spots, reverse=True):
        text = text[:start] + value + text[end:]
    if yaml.safe_load(text) != want:
        raise SystemExit("改后核对不一致，中止：" + path)
    return ("\ufeff" if bom else "") + text


base = sys.argv[1]
done = {rel: edit(os.path.join(base, rel), changes) for rel, changes in FILES.items()}
if "--write" not in sys.argv:
    print("只检查，没有写入")
    raise SystemExit
bak = sys.argv[sys.argv.index("--write") + 1]
if os.path.exists(bak):
    raise SystemExit("备份目录已存在，换个名字：" + bak)
for rel in done:
    os.makedirs(os.path.dirname(os.path.join(bak, rel)), exist_ok=True)
    shutil.copy2(os.path.join(base, rel), os.path.join(bak, rel))
for rel, text in done.items():
    with open(os.path.join(base, rel), "w", encoding="utf-8", newline="") as f:
        f.write(text)
print("已写入，备份：" + bak)
