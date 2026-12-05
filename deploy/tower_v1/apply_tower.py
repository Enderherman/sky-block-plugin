# -*- coding: utf-8 -*-
"""分层刷怪塔 v1 部署（停服状态下运行）。
用法：python -X utf8 -I apply_tower.py <dev目录> <本包目录> [check]
做的事（先备份到 dev/_备份_刷怪塔v1_20261206/）：
 1. MythicMobs：拷入 shengguang_ta.yml（Mobs/skills/DropTables/Items）和 140 个 sg_t*.yml 刷怪点
 2. DecentHolograms：拷入 shuaguai_ta*.yml 全息字
 3. zMenu：拷入电梯菜单 ta.yml；commands.yml 加 /ta（/刷怪塔）；总菜单槽 14「刷怪区」改成「分层刷怪塔」打开电梯
 4. SG-RPG/config.yml：mob-rewards 加塔里的怪，zones 加 2F~8F 门槛
 5. SG-Shop/recycle.yml：暗影残刃、瘟疫药渣、深渊之核 改个人递减（decay: true）
 6. SG-RPG 换 1.4.0（兑换另收金币 + 不可损坏镐）；gear.yml 若没被手改过就换新版，改过则停下提示
check：只检查，不改文件
"""
import os, re, shutil, sys, glob, hashlib
dev, pkg = sys.argv[1], sys.argv[2]
CHECK = len(sys.argv) > 3 and sys.argv[3] == 'check'
sky = os.path.join(dev, 'sky1'); pl = os.path.join(sky, 'plugins')
bak = os.path.join(dev, '_备份_刷怪塔v1_20261206')
out = os.path.join(pkg, 'out')
def rd(p): return open(p, encoding='utf-8').read()
def wr(p, t):
    if CHECK: return
    open(p, 'w', encoding='utf-8', newline='\n').write(t)
def norm(t): return t.replace('\r\n', '\n')
def backup(rel):
    src = os.path.join(sky, rel)
    if not os.path.exists(src): return
    dst = os.path.join(bak, rel); os.makedirs(os.path.dirname(dst), exist_ok=True)
    if os.path.isdir(src):
        if not os.path.exists(dst): shutil.copytree(src, dst)
    elif not os.path.exists(dst): shutil.copy2(src, dst)

# 0. 检查服务器是否已停（日志锁 / session.lock 无法准确判断，看 jar 能否改名）
jars = glob.glob(os.path.join(pl, 'SG-RPG-*.jar'))
print('现有 SG-RPG jar：', [os.path.basename(j) for j in jars])
if not CHECK:
    for rel in ['plugins/MythicMobs/Mobs', 'plugins/MythicMobs/skills', 'plugins/MythicMobs/DropTables', 'plugins/MythicMobs/Items',
                'plugins/MythicMobs/Spawners', 'plugins/DecentHolograms/holograms', 'plugins/zMenu/commands/commands.yml',
                'plugins/zMenu/inventories/caidan.yml', 'plugins/SG-RPG/config.yml', 'plugins/SG-RPG/gear.yml', 'plugins/SG-Shop/recycle.yml']:
        backup(rel)
    for j in jars: backup(os.path.relpath(j, sky))
    print('备份完成：', bak)

# 1-3. 拷文件
n = 0
for root, _, files in os.walk(os.path.join(out, 'plugins')):
    for f in files:
        src = os.path.join(root, f)
        rel = os.path.relpath(src, out)
        dst = os.path.join(sky, rel)
        if not CHECK:
            os.makedirs(os.path.dirname(dst), exist_ok=True); shutil.copy2(src, dst)
        n += 1
print('拷入文件', n, '个')

# 3. zMenu 指令和总菜单
p = os.path.join(pl, 'zMenu', 'commands', 'commands.yml'); t = norm(rd(p))
if '\n  ta:\n' not in t:
    assert 'commands:\n' in t
    t = t.replace('commands:\n', 'commands:\n  # 分层刷怪塔电梯（2026-12-06）\n  ta:\n    command: ta\n    aliases:\n      - 刷怪塔\n      - shuaguaita\n    inventory: ta\n', 1)
    wr(p, t); print('commands.yml 加了 /ta')
else: print('commands.yml 已有 /ta')
p = os.path.join(pl, 'zMenu', 'inventories', 'caidan.yml'); t = norm(rd(p))
m = re.search(r'  shuaguai:\n    slot: 14\n.*?(?=\n  jingying:\n)', t, re.S)
assert m, 'caidan.yml 找不到槽 14 刷怪区'
new = '''  shuaguai:
    slot: 14
    item:
      material: IRON_SWORD
      name: "&6&l分层刷怪塔"
      lore:
        - "&f8 层，越往上怪越强、掉落越值钱"
        - "&f战利品卖给系统换金币，或 /dh 兑换装备"
        - "&f还能涨军衔经验和战斗技能"
        - ""
        - "&a死亡不掉落 &f· 也可以输入 &e/ta"
        - "&e点击打开电梯，选择楼层"
    actions:
      - type: inventory
        inventory: "ta"'''
if '分层刷怪塔' not in m.group(0):
    t = t[:m.start()] + new + t[m.end():]; wr(p, t); print('caidan.yml 槽 14 改成分层刷怪塔')
else: print('caidan.yml 槽 14 已是分层刷怪塔')

# 4. SG-RPG config.yml
p = os.path.join(pl, 'SG-RPG', 'config.yml'); t = norm(rd(p))
if 'SG_T1_JiangShi_N' not in t:
    rw = norm(rd(os.path.join(out, 'sgrpg_mob_rewards.yml')))
    anchor = '\n# ---------- 区域门槛'
    assert anchor in t, 'config.yml 找不到 区域门槛 段'
    t = t.replace(anchor, '\n' + rw.rstrip('\n') + '\n' + anchor, 1)
    zn = norm(rd(os.path.join(out, 'sgrpg_zones.yml')))
    anchor2 = '\n# ---------- 世界 BOSS'
    assert anchor2 in t, 'config.yml 找不到 世界 BOSS 段'
    t = t.replace(anchor2, '\n' + zn.rstrip('\n') + '\n' + anchor2, 1)
    wr(p, t); print('SG-RPG config.yml 加了塔的奖励和门槛')
else: print('SG-RPG config.yml 已有塔')

# 5. recycle.yml 递减
p = os.path.join(pl, 'SG-Shop', 'recycle.yml'); t = norm(rd(p))
for gid in ['loot_canren', 'loot_yaozha', 'loot_shenyuanhe']:
    m = re.search(r'(\n  ' + gid + r':\n(?:    .*\n|    -.*\n|      .*\n)*?    decay: )(false|true)', t)
    assert m, gid
    t = t[:m.start(2)] + 'true' + t[m.end(2):]
    print(gid, 'decay', m.group(2), '→ true')
wr(p, t)

# 6. SG-RPG 1.4.0
newjar = os.path.join(pkg, 'sgrpg-1.4.0', 'SG-RPG-1.4.0.jar')
gear_live = os.path.join(pl, 'SG-RPG', 'gear.yml')
gear_def = norm(rd(os.path.join(pkg, 'sgrpg-1.4.0', 'gear-1.3.0-默认.yml')))
gear_new = os.path.join(pkg, 'sgrpg-1.4.0', 'gear.yml')
same = norm(rd(gear_live)) == gear_def
print('线上 gear.yml 与 1.3.0 默认', '一致' if same else '不一致（有人手改过）')
if 'gold:' in rd(gear_live):
    print('线上 gear.yml 已是带金币的新版，不动')
elif same:
    if not CHECK: shutil.copy2(gear_new, gear_live)
    print('gear.yml 换成 1.4.0 版')
else:
    print('!! gear.yml 被手改过，没换：请把改动合并进新版后再换（jar 照换，1.4.0 读旧 gear.yml 也能跑，只是没有金币价和镐）')
if not CHECK:
    for j in jars:
        if os.path.basename(j) != 'SG-RPG-1.4.0.jar':
            shutil.move(j, os.path.join(bak, os.path.basename(j) + '.old'))  # 设备上不让删文件，挪进备份目录
    shutil.copy2(newjar, os.path.join(pl, 'SG-RPG-1.4.0.jar'))
print('jar 换成 SG-RPG-1.4.0.jar', hashlib.sha256(open(newjar, 'rb').read()).hexdigest())
print('完成' if not CHECK else '检查完成（没改文件）')
