# -*- coding: utf-8 -*-
"""经济 v5（原石锚定、不递减）热改脚本。用法：
python -X utf8 -I apply_econ_v5.py <dev目录> <绿宝石回收价> [--dry]
只改 SG-Shop config/recycle/shop.yml 和 SG-RPG gear.yml 里的数字，先备份到 dev\\_备份_经济v5_20261206。
改完需要 RCON：sgshop reload、sgrpg reload（脚本不发 RCON）。"""
import os, re, shutil, sys

dev, emerald = sys.argv[1], float(sys.argv[2])
dry = "--dry" in sys.argv
def num(x): return str(int(x)) if float(x).is_integer() else str(x)

RECYCLE = dict(
 wheat=1, carrot=0.5, potato=0.5, poisonous_potato=25, beetroot=1, sugar_cane=1, cactus=0.25, bamboo=0.25,
 kelp=0.5, pumpkin=1, melon=1, cocoa=1, sweet_berries=0.5, glow_berries=0.5, mushroom=1, nether_wart=1,
 chorus_fruit=1, apple=1, log=2, honey_bottle=8, honeycomb=4, shroomlight=2,
 beef=2, porkchop=2, mutton=2, rabbit=2, leather=3, chicken=0.5, feather=0.5, egg=0.25, wool=0.5,
 rabbit_hide=5, rabbit_foot=20, armadillo_scute=10, cod=0.5, salmon=0.5, pufferfish=3, tropical_fish=3,
 nautilus_shell=20, ink_sac=1, glow_ink_sac=2, turtle_scute=50,
 coal=2, iron=1.5, gold=2, copper=1, redstone=1, lapis=1, emerald=emerald, quartz=3, glowstone=3, obsidian=5,
 cobblestone=0.8, stone=1.1, smooth_stone=1.5, cobbled_deepslate=0.8, basalt=0.8, end_stone=1, netherrack=0.5,
 rotten_flesh=0.5, bone=0.5, string=0.5, spider_eye=2, gunpowder=1, slime_ball=1, ender_pearl=2,
 blaze_rod=3, ghast_tear=10, magma_cream=1.5, phantom_membrane=5, prismarine_shard=5, prismarine_crystals=5,
 shulker_shell=50, totem=15,
 loot_yachi=14, loot_xiannang=14, loot_gupian=20, loot_huoyaohe=15, loot_huiji=80, loot_wangguan=100,
 loot_canren=45, loot_yujin=45, loot_yaozha=55, loot_huizhang=50, loot_huiji_jj=180, loot_shenyuanhe=350)
SHOP = dict(coal=10, copper_ingot=5, iron_ingot=10, gold_ingot=15, lapis_lazuli=5, redstone=5, diamond=150,
 quartz=15, glowstone_dust=15, leather=15, rabbit_hide=25, rabbit_foot=100, feather=5, string=5, bone=5, arrow=5,
 ink_sac=5, pufferfish=15, gunpowder=10, spider_eye=10, ender_pearl=15, blaze_rod=50, slime_ball=10,
 phantom_membrane=30, prismarine_crystals=25, turtle_scute=250, armadillo_scute=50, honey_bottle=40,
 honeycomb=20, paper=5, sugar=5, book=40, haste=1500)
GEAR = dict(wz_pickaxe=500000, shenjian=300000)

SG = os.path.join(dev, "sky1", "plugins", "SG-Shop"); RPG = os.path.join(dev, "sky1", "plugins", "SG-RPG")
BK = os.path.join(dev, "_备份_经济v5_20261206")
files = {k: os.path.join(SG, k) for k in ("config.yml", "recycle.yml", "shop.yml")}
files["gear.yml"] = os.path.join(RPG, "gear.yml")
if not dry:
    os.makedirs(BK, exist_ok=True)
    for k, p in files.items():
        dst = os.path.join(BK, ("SG-RPG_" if k == "gear.yml" else "SG-Shop_") + k)
        if not os.path.exists(dst): shutil.copy2(p, dst)
rd = lambda p: open(p, encoding="utf-8").read().split("\n")
report = []

# recycle.yml：两格缩进的组名下第一行 "    price:"
L = rd(files["recycle.yml"]); seen = set(); cur = None
for i, line in enumerate(L):
    m = re.match(r"^  ([A-Za-z0-9_]+):\s*$", line)
    if m: cur = m.group(1); continue
    if cur in RECYCLE and cur not in seen:
        m = re.match(r"^(    price:\s*)([0-9.]+)(.*)$", line)
        if m:
            report.append(f"recycle {cur}: {m.group(2)} -> {num(RECYCLE[cur])}")
            L[i] = m.group(1) + num(RECYCLE[cur]) + m.group(3); seen.add(cur)
miss = sorted(set(RECYCLE) - seen)
# 不再回收的组：整段删掉（箭：制箭师 1 绿宝石卖 16 支，会被套利）
REMOVE = {"arrow"}
out, skip = [], False
for line in L:
    m = re.match(r"^  ([A-Za-z0-9_]+):\s*$", line)
    if m: skip = m.group(1) in REMOVE; 
    if m and skip: report.append(f"recycle {m.group(1)}: 删除")
    if re.match(r"^\S", line): skip = False
    if not skip: out.append(line)
L = out
recycle_txt = "\n".join(L)

# shop.yml：行内 {id: xxx, ... price: N ...}
L = rd(files["shop.yml"]); seen = set()
for i, line in enumerate(L):
    m = re.search(r"\{id: ([a-z0-9_]+),", line)
    if m and m.group(1) in SHOP:
        new = re.sub(r"price: [0-9.]+", "price: " + num(SHOP[m.group(1)]), line, count=1)
        report.append(f"shop {m.group(1)}: {re.search(r'price: ([0-9.]+)', line).group(1)} -> {num(SHOP[m.group(1)])}")
        L[i] = new; seen.add(m.group(1))
miss += ["shop:" + x for x in sorted(set(SHOP) - seen)]
shop_txt = "\n".join(L)

# config.yml：decay-tiers 只留一档、dynamic.enabled false
L = rd(files["config.yml"]); out = []; i = 0; done = []
while i < len(L):
    line = L[i]
    m = re.match(r"^(\s*)decay-tiers:\s*$", line)
    if m:
        ind = m.group(1); out.append(line); out.append(ind + "  - {up-to: inf, factor: 1.0}")
        i += 1
        while i < len(L) and re.match(r"^" + ind + r"\s+- ", L[i]): i += 1
        done.append("decay-tiers"); continue
    m = re.match(r"^(\s*)dynamic:\s*$", line)
    if m:
        out.append(line); i += 1
        while i < len(L) and (L[i].startswith(m.group(1) + " ") or not L[i].strip()):
            if re.match(r"^\s*enabled:\s*true", L[i]): L[i] = L[i].replace("true", "false"); done.append("dynamic")
            out.append(L[i]); i += 1
        continue
    out.append(line); i += 1
config_txt = "\n".join(out)

# gear.yml：只改指定条目同一行的 gold
L = rd(files["gear.yml"])
for i, line in enumerate(L):
    m = re.match(r"^\s*([a-z_]+):\s*\{.*gold: ([0-9]+)", line)
    if m and m.group(1) in GEAR:
        L[i] = re.sub(r"gold: [0-9]+", f"gold: {GEAR[m.group(1)]}", line, count=1)
        report.append(f"gear {m.group(1)}: {m.group(2)} -> {GEAR[m.group(1)]}"); done.append(m.group(1))
gear_txt = "\n".join(L)

print("\n".join(report)); print("config:", done); print("没找到:", miss or "无")
if not dry:
    for k, t in (("recycle.yml", recycle_txt), ("shop.yml", shop_txt), ("config.yml", config_txt), ("gear.yml", gear_txt)):
        open(files[k], "w", encoding="utf-8", newline="").write(t)
    print("已写入，备份在", BK)
