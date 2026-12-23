# 生存一区经济调价（2026-12-23 用户同意「甲、乙」两组，见 设计/生存一区-经济总表-讨论稿-1223.md 第 1 节）
# 只改金额，注释和排版不动。旧值对不上就整体中止，不写任何文件。
# 用法：python -X utf8 apply.py <surv1 目录>            只检查，列出会改什么
#       python -X utf8 apply.py <surv1 目录> --write <备份目录>   先备份再写
# 需要 PyYAML。写完再重载：sgshop reload / sgquest reload / sgrpg reload / decentholograms reload
import os, shutil, sys
import yaml

BIG_HARD = ["canhai", "kulougutou", "xiji"]

def edits():
    q = "SG-Quest/config.yml"
    b = ["build-contest"]
    out = [(q, b + ["rewards", str(n), "money"], old, new) for n, old, new in
           [(1, 100000, 30000), (2, 60000, 20000), (3, 40000, 12000), (4, 20000, 8000), (5, 20000, 8000)]
           + [(n, 10000, 4000) for n in range(6, 11)]]
    out += [(q, b + ["participation"], 3000, 1000),
            (q, b + ["theme-reward", "money"], 30000, 10000),
            (q, b + ["rater", "per-plot"], 200, 100),
            (q, b + ["rater", "milestones", "5"], 2000, 500),
            (q, b + ["rater", "milestones", "10"], 5000, 1500),
            (q, b + ["rater", "milestones", "20"], 10000, 3000)]
    out += [(q, ["bounty", "rewards", str(n), "money"], old, new) for n, old, new in
            [(1, 20000, 10000), (2, 10000, 6000), (3, 5000, 3000)]]
    d = "SG-Quest/daily.yml"
    out += [(d, ["levels", k, "reward", "money"], old, new) for k, old, new in
            [("easy", 600, 400), ("normal", 1500, 1000), ("hard", 3500, 2500), ("big", 6000, 4000)]]
    out += [(d, ["weekly-pool", k, "reward", "money"], 9000, 6000) for k in BIG_HARD]
    r = "SG-RPG/config.yml"
    out += [(r, ["world-boss", "top", i, "gold"], old, new) for i, old, new in
            [(0, 30000, 10000), (1, 18000, 6000), (2, 10000, 3000)]]
    out += [(r, ["world-boss", "join", "gold"], 5000, 2000)]
    s = "SG-Shop/recycle.yml"
    out += [(s, ["groups", k, "price"], old, new) for k, old, new in
            [("heart_of_the_sea", 800, 30), ("enchanted_golden_apple", 600, 70), ("elytra", 1000, 400)]]
    return out

DISCS = ["MUSIC_DISC_PIGSTEP", "MUSIC_DISC_OTHERSIDE"]
HOLO = "DecentHolograms/holograms/hd_pingxuan.yml"
HOLO_TEXT = [("奖 10 万", "奖 3 万"), ("奖 6 万", "奖 2 万"), ("奖 4 万", "奖 1.2 万")]

def find(node, path):
    for p in path:
        if isinstance(p, int):
            node = node.value[p]
        else:
            hit = [v for k, v in node.value if k.value == p]
            if len(hit) != 1:
                raise SystemExit(f"找不到或重复：{path}")
            node = hit[0]
    return node

def norm(o):
    if isinstance(o, dict):
        return {str(k): norm(v) for k, v in o.items()}
    return [norm(x) for x in o] if isinstance(o, list) else o

def split_discs(text):
    nl = "\r\n" if "\r\n" in text else "\n"
    root = yaml.compose(text)
    g = find(root, ["groups", "rare_discs"])
    seg = text[g.start_mark.index:g.end_mark.index]
    body = seg.rstrip()
    lines = [l for l in body.split(nl) if not any(l.strip() == f"{d}: 1" for d in DISCS)]
    if len(body.split(nl)) - len(lines) != 2:
        raise SystemExit("rare_discs 里没找到两张唱片")
    lines = [l.replace("icon: MUSIC_DISC_PIGSTEP", "icon: MUSIC_DISC_RELIC") for l in lines]
    new = ["  trader_discs:", "    name: Pigstep/otherside 唱片", "    category: mob", "    unit: 1", "    price: 15",
           "    quota: 640", "    decay: false", "    icon: MUSIC_DISC_PIGSTEP", "    materials:"] + [f"      {d}: 1" for d in DISCS]
    return text[:g.start_mark.index] + nl.join(lines + new) + seg[len(body):] + text[g.end_mark.index:]

def expect_discs(o):
    m = o["groups"]["rare_discs"]["materials"]
    for d in DISCS:
        del m[d]
    if o["groups"]["rare_discs"].get("icon") == "MUSIC_DISC_PIGSTEP":
        o["groups"]["rare_discs"]["icon"] = "MUSIC_DISC_RELIC"
    o["groups"]["trader_discs"] = {"name": "Pigstep/otherside 唱片", "category": "mob", "unit": 1, "price": 15, "quota": 640,
                                  "decay": False, "icon": "MUSIC_DISC_PIGSTEP", "materials": {d: 1 for d in DISCS}}

def main():
    base = os.path.join(sys.argv[1], "plugins")
    write = "--write" in sys.argv
    files = {}
    for f, *_ in edits():
        if f not in files:
            with open(os.path.join(base, f), encoding="utf-8", newline="") as h:
                files[f] = h.read()
    out = {}
    for f, text in files.items():
        bom = text.startswith("\ufeff")
        text = text.lstrip("\ufeff")
        want = norm(yaml.safe_load(text))
        root = yaml.compose(text)
        spots = []
        for ff, path, old, new in edits():
            if ff != f:
                continue
            n = find(root, path)
            if float(n.value) != old:
                raise SystemExit(f"{f} {path}: 线上是 {n.value}，预期 {old}，中止")
            spots.append((n.start_mark.index, n.end_mark.index, str(new)))
            o = want
            for p in path[:-1]:
                o = o[p]
            o[path[-1]] = new
            print(f"{f}  {'.'.join(map(str, path))}: {old} -> {new}")
        for a, b, v in sorted(spots, reverse=True):
            text = text[:a] + v + text[b:]
        if f == "SG-Shop/recycle.yml":
            text = split_discs(text)
            expect_discs(want)
            print(f"{f}  Pigstep/otherside: 150 -> 15（单独一组）")
        if norm(yaml.safe_load(text)) != want:
            raise SystemExit(f"{f} 改后核对不一致，中止")
        out[f] = ("\ufeff" if bom else "") + text
    hp = os.path.join(base, HOLO)
    if os.path.exists(hp):
        with open(hp, encoding="utf-8", newline="") as h:
            t = h.read()
        for a, b in HOLO_TEXT:
            print(f"{HOLO}  {a} -> {b}" if t.count(a) == 1 else f"！{HOLO} 里「{a}」出现 {t.count(a)} 次，没改，请人工看")
            if t.count(a) == 1:
                t = t.replace(a, b)
        yaml.safe_load(t)
        out[HOLO] = t
    else:
        print("！没找到", HOLO)
    if not write:
        print("只检查，没有写入")
        return
    bak = sys.argv[sys.argv.index("--write") + 1]
    if os.path.exists(bak):
        raise SystemExit("备份目录已存在，换一个：" + bak)
    for f in out:
        os.makedirs(os.path.dirname(os.path.join(bak, f)), exist_ok=True)
        shutil.copy2(os.path.join(base, f), os.path.join(bak, f))
    for f, t in out.items():
        with open(os.path.join(base, f), "w", encoding="utf-8", newline="") as h:
            h.write(t)
    print("已写入，备份在", bak)

if __name__ == "__main__":
    main()
