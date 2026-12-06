# -*- coding: utf-8 -*-
"""刷怪塔第二步部署（停服状态下运行）：SG-PvE 1.0.0 + 全息字降 2.5 格/连杀榜 + 宝藏哥布林 + SG-RPG 1.4.1
用法：python -X utf8 -I apply_pve_v2.py <dev目录> <本包目录> [check]
先备份到 dev/_备份_刷怪塔v2_20261206/
"""
import os, shutil, sys, glob, hashlib
dev, pkg = sys.argv[1], sys.argv[2]
CHECK = len(sys.argv) > 3 and sys.argv[3] == 'check'
sky = os.path.join(dev, 'sky1'); pl = os.path.join(sky, 'plugins')
bak = os.path.join(dev, '_备份_刷怪塔v2_20261206')
def sha(p): return hashlib.sha256(open(p, 'rb').read()).hexdigest()
def backup(src):
    dst = os.path.join(bak, os.path.relpath(src, sky))
    if CHECK or os.path.exists(dst) or not os.path.exists(src): return
    os.makedirs(os.path.dirname(dst), exist_ok=True); shutil.copy2(src, dst)
def put(src, dst):
    backup(dst)
    if not CHECK:
        os.makedirs(os.path.dirname(dst), exist_ok=True); shutil.copy2(src, dst)
# 1. MM 怪物（加宝藏哥布林）
put(os.path.join(pkg, 'files', 'Mobs', 'shengguang_ta.yml'), os.path.join(pl, 'MythicMobs', 'Mobs', 'shengguang_ta.yml'))
# 2. 全息字（房门/首领房降 2.5 格 + 连杀榜）
hs = glob.glob(os.path.join(pkg, 'files', 'holograms', 'shuaguai_ta*.yml'))
for h in hs: put(h, os.path.join(pl, 'DecentHolograms', 'holograms', os.path.basename(h)))
print('全息字', len(hs), '个')
# 3. SG-PvE
put(os.path.join(pkg, 'SG-PvE-1.0.0.jar'), os.path.join(pl, 'SG-PvE-1.0.0.jar'))
print('SG-PvE-1.0.0.jar', sha(os.path.join(pkg, 'SG-PvE-1.0.0.jar')))
# 4. SG-RPG 1.4.1 + gear.yml
backup(os.path.join(pl, 'SG-RPG', 'gear.yml'))
jars = glob.glob(os.path.join(pl, 'SG-RPG-*.jar'))
print('现有 SG-RPG jar：', [os.path.basename(j) for j in jars])
if not CHECK:
    os.makedirs(bak, exist_ok=True)
    for j in jars:
        if os.path.basename(j) != 'SG-RPG-1.4.1.jar':
            shutil.move(j, os.path.join(bak, os.path.basename(j) + '.old'))  # 设备上不让删文件
    shutil.copy2(os.path.join(pkg, 'sgrpg-1.4.1', 'SG-RPG-1.4.1.jar'), os.path.join(pl, 'SG-RPG-1.4.1.jar'))
    shutil.copy2(os.path.join(pkg, 'sgrpg-1.4.1', 'gear.yml'), os.path.join(pl, 'SG-RPG', 'gear.yml'))
print('SG-RPG-1.4.1.jar', sha(os.path.join(pkg, 'sgrpg-1.4.1', 'SG-RPG-1.4.1.jar')))

# 5. 菜单线程：SG-Guild 1.0.7 + 主菜单第三版（caidan.yml / gonghui.yml）
mv3 = os.path.join(pkg, 'menu-v3')
gj = glob.glob(os.path.join(pl, 'SG-Guild-*.jar'))
print('现有 SG-Guild jar：', [os.path.basename(j) for j in gj])
if not CHECK:
    for j in gj:
        if os.path.basename(j) != 'SG-Guild-1.0.7.jar':
            shutil.move(j, os.path.join(bak, os.path.basename(j) + '.old'))
    shutil.copy2(os.path.join(mv3, 'SG-Guild-1.0.7.jar'), os.path.join(pl, 'SG-Guild-1.0.7.jar'))
print('SG-Guild-1.0.7.jar', sha(os.path.join(mv3, 'SG-Guild-1.0.7.jar')))
EXPECT = {'caidan.yml': ('6daadbd03605cee79cb564833d7e4e22b3e26e67d05ed18884a22a1b6dc85f01', ''), 'gonghui.yml': ('6f35adce', '9879')}
for f, (a, b) in EXPECT.items():
    live = os.path.join(pl, 'zMenu', 'inventories', f)
    h = sha(live)
    if not (h.startswith(a) and h.endswith(b)):
        print('!!', f, '线上哈希', h, '和菜单线程上次放的不一致，没覆盖')
        continue
    if not CHECK:
        if not os.path.exists(live + '.bak_20261206_menu3'): shutil.copy2(live, live + '.bak_20261206_menu3')
        shutil.copy2(os.path.join(mv3, f), live)
    print(f, '已换成第三版', sha(os.path.join(mv3, f))[:8])
print('全部完成' if not CHECK else '检查完成（没改文件）')
