# -*- coding: utf-8 -*-
"""把生存一区 12-24、12-25 的更新做成空岛一区 / 酸岛一区的更新包。只读区服目录，全部写到输出目录。
python -X utf8 build_sync.py <sky1|acid1> <区服目录> <仓库目录> <搬好的塔 region、poi 目录> <新前置 jar 目录> <输出目录>

输出：update/（现用文件名的新 jar）、plugins/（新插件 jar）、move/（SG-PvE 1.4.0 启动时一次换完的配置和区块）。
每处先认原文，次数对不上就停，什么都不写。坐标：y 63~242 减 127（1F~8F），254~301 加 18（空岛的世界 BOSS 场地）。
两区不一样的地方：酸岛没有世界 BOSS 场地，任务插件要关掉新功能；空岛的世界 BOSS 只跟着场地上移，怪、血量、奖金、时间不动。
"""
import copy
import glob
import hashlib
import os
import re
import shutil
import subprocess
import sys
import tempfile
import uuid

import yaml

# ==================== 要调的数都在这里 ====================
# 9F、10F 的怪：血量，普攻（减伤之前；hit 近战/箭/火球，magic 药水，sonic 音波），图鉴里写的伤害（None = 图鉴没有这种怪）
TA = {
    'SG_T9_JuXiong': dict(name='霜鬃巨熊', hp=480, dmg=dict(hit=239), codex=209),
    'SG_T9_NvWu': dict(name='寒潮女巫', hp=540, dmg=dict(hit=239, magic=139), codex=209),
    'SG_T9_JY': dict(name='霜冠射手', hp=1500, dmg=dict(hit=292), codex=267),
    'SG_T10_MoZhu': dict(name='陨铁魔猪', hp=720, dmg=dict(hit=267), codex=209),
    'SG_T10_YouLing': dict(name='星火幽灵', hp=480, dmg=dict(hit=239), codex=209),
    'SG_T10_JY': dict(name='陨星核', hp=1950, dmg=dict(hit=292), codex=267),
    'SG_T10_SuiHe': dict(name='陨星核分裂出的小怪', hp=150, dmg=dict(hit=239), codex=None),
    'SG_T10_Boss_XingYuan': dict(name='星渊监守者', hp=12000, dmg=dict(hit=338, sonic=90), codex=316),
    'SG_T10_Boss_XingWei': dict(name='星渊侍卫', hp=600, dmg=dict(hit=239), codex=None),
}
HUIXUE = 60    # 寒潮女巫给同伴回的血
BINGZHUI = 34  # 寒潮女巫冰锥的伤害
KOU = '小怪扣 10（陨铁魔猪 12）、精英 14、首领 18'  # 写在配置注释里：全套王者 + 保护四的实扣
# 系统商店回收：区 → 材料 → (单价, 额度)。空 = 不收；三个区回收都不递减，额度只是照样写上
SHOU = {'SG_ShuangPo': (45, 100), 'SG_XingHui': (50, 100)}  # 圣光徽记、圣光之心不收
HUISHOU = {'sky1': SHOU, 'acid1': SHOU}
MING = {'SG_ShuangPo': '霜魄', 'SG_XingHui': '星辉碎片', 'SG_ShengHui': '圣光徽记', 'SG_ShengXin': '圣光之心'}

ZONE, ROOT, REPO, REGION, LIBS, OUT = sys.argv[1:7]
if ZONE not in ('sky1', 'acid1'): sys.exit('只认 sky1、acid1')
SKY = ZONE == 'sky1'
BASE = os.path.join(ROOT, 'plugins')
RES = os.path.join(REPO, 'sg-rpg/src/main/resources')
sys.dont_write_bytecode = True
sys.path.insert(0, os.path.join(REPO, 'deploy/tower_v2'))
import looting  # noqa: E402  抢夺子表和文字的算法直接用生存一区那份
out = {}


def die(m): sys.exit('停：' + m + '（什么都没写）')


def exists(rel): return os.path.exists(os.path.join(BASE, rel))


def read(rel):
    if rel in out: return out[rel]
    b = open(os.path.join(BASE, rel), 'rb').read()
    if b'\r\n' in b: die(rel + ' 是 CRLF 换行，和准备时不一样')
    return b.decode('utf-8')


def src(p): return open(p, encoding='utf-8').read().replace('\r\n', '\n')


def one(t, a, b, what, n=1):
    if t.count(a) != n: die(f'{what}：「{a[:60]}」应有 {n} 处，实际 {t.count(a)} 处')
    return t.replace(a, b)


def edit(rel, *pairs):
    t = read(rel)
    for p in pairs: t = one(t, p[0], p[1], rel, p[2] if len(p) > 2 else 1)
    out[rel] = t


def spot(pattern, t, what):
    m = list(re.finditer(pattern, t, re.M))
    if len(m) != 1: die(f'{what}：{pattern} 应有 1 处，实际 {len(m)} 处')
    return m[0]


def my(y):
    y = float(y)
    if 63 <= y < 243: y -= 127
    elif SKY and 254 <= y <= 302: y += 18
    else: die(f'y={y} 不在塔的旧范围，可能已经搬过')
    return '%g' % round(y, 3)


def FY(n): return -63 + 24 * (n - 1)


# ==================== 怪、掉落、技能 ====================
MM = 'MythicMobs/'
sp = [f for f in glob.glob(os.path.join(BASE, MM, 'Spawners/sg_t*.yml'))]
if len(sp) != 140: die(f'塔的刷怪点应有 140 个，实际 {len(sp)}')
for f in sp:
    rel = MM + 'Spawners/' + os.path.basename(f)
    t, k = re.subn(r'(?m)^(  Y: )([\d.-]+)$', lambda m: m[1] + my(m[2]), read(rel))
    if k != 1: die(rel + ' 没找到 Y')
    out[rel] = t
tmp = tempfile.mkdtemp()
subprocess.run([sys.executable, '-X', 'utf8', os.path.join(REPO, 'deploy/tower_v2/gen_mm.py'), tmp], check=True, stdout=subprocess.DEVNULL)
for f in glob.glob(os.path.join(tmp, '**', '*.yml'), recursive=True):
    rel = MM + os.path.relpath(f, tmp).replace(os.sep, '/')
    if exists(rel): die(rel + ' 已经存在')
    out[rel] = src(f)
shutil.rmtree(tmp)
if out[MM + 'Items/shengguang_ta910.yml'].count('Id: GLOWSTONE_DUST') != 1: die('星辉碎片不是萤石粉')
rel = MM + 'Mobs/shengguang_ta910.yml'
t = out[rel]
for m, v in TA.items():
    t, k = re.subn(rf'(?m)^({m}(?:_[NSWE])?:\n(?:  .*\n)*?  Health: )\d+$', lambda q: q[1] + str(v['hp']), t)
    if k != (4 if m.endswith('_JY') else 2 if m in ('SG_T9_JuXiong', 'SG_T9_NvWu', 'SG_T10_MoZhu', 'SG_T10_YouLing') else 1): die(f'{m} 血量改了 {k} 处')
out[rel] = t
# 12-25 09:35 调强：陨铁魔猪跑得更快、更容易顶飞人、会冲撞；寒潮女巫多一招冰锥、回血更多（同 tune_1225.py）
edit(MM + 'Mobs/shengguang_ta910.yml',
     ('    MovementSpeed: 0.3\n', '    MovementSpeed: 0.34\n', 2),
     ('  - throw{velocity=4;velocityY=7} @target ~onAttack 0.35\n',
      '  - throw{velocity=4;velocityY=7} @target ~onAttack 0.5\n  - skill{s=SG_T10_ChongZhuang} @target ~onTimer:120\n', 2),
     ('  - skill{s=SG_T9_BingWu} @target ~onTimer:160\n',
      '  - skill{s=SG_T9_BingWu} @target ~onTimer:160\n  - skill{s=SG_T9_BingZhui} @target ~onTimer:150\n', 2))
edit(MM + 'skills/shengguang_ta910.yml',
     ('  - heal{a=40} @MobsInRadius{r=8;types=SG_T9_NvWu_W,SG_T9_NvWu_E}\n',
      f'  - heal{{a={HUIXUE}}} @MobsInRadius{{r=8;types=SG_T9_NvWu_W,SG_T9_NvWu_E}}\n'),
     ('SG_T9_BingWu:\n', f'''SG_T10_ChongZhuang:
  TargetConditions:
  - distance{{d=>4}} true
  - distance{{d=<14}} true
  Skills:
  - sound{{s=entity.zoglin.angry;v=1.5;p=0.7}} @self
  - particles{{p=flame;amount=20;hS=0.5;vS=0.2;speed=0.03}} @self
  - delay 12
  - leap{{velocity=110}} @target
SG_T9_BingZhui:
  TargetConditions:
  - distance{{d=<16}} true
  Skills:
  - sound{{s=block.amethyst_block.chime;v=1.5;p=0.6}} @self
  - particles{{p=snowflake;amount=20;hS=0.4;vS=0.4;y=2}} @self
  - delay 16
  - sound{{s=entity.snow_golem.shoot;v=1.2;p=0.6}} @self
  - projectile{{onTick=SG_T9_BingZhui_T;onHit=SG_T9_BingZhui_H;velocity=14;interval=1;hR=0.8;vR=1;maxRange=20;startYOffset=1.4;targetYOffset=1;hitPlayers=true;hitNonPlayers=false;stopAtBlock=true;stopAtEntity=true}} @target
SG_T9_BingZhui_T:
  Skills:
  - particles{{p=snowflake;amount=4;hS=0.1;vS=0.1;speed=0}} @origin
SG_T9_BingZhui_H:
  Skills:
  - damage{{a={BINGZHUI}}} @target
SG_T9_BingWu:
'''))
if HUISHOU[ZONE]: edit(MM + 'Items/shengguang_ta910.yml', ('先不能卖给系统。', '霜魄、星辉碎片能卖给系统（SG-Shop/recycle.yml），圣光徽记、圣光之心不收。'))
edit(MM + 'Mobs/shengguang_ta910.yml', ('下一只 45 分钟内出现', '下一只 30 分钟内出现'))
edit(MM + 'Spawners/sg_t10_boss.yml', ('  Cooldown: 2700\n', '  Cooldown: 1800\n'))
for f, tag in (('shengguang_ta.yml', 'A'), ('shengguang_ta910.yml', 'B')):
    t, need = looting.patch(read(MM + 'DropTables/' + f), tag)
    if not need: die(f + ' 没有要改的掉落')
    out[MM + 'DropTables/' + f] = t
rel = MM + 'skills/shengguang_ta.yml'
t, k = re.subn(r'(@Location\{c=[\d.-]+,)([\d.]+)(,)', lambda m: m[1] + my(m[2]) + m[3], read(rel))
if k != 40: die(f'技能固定坐标应有 40 处，实际 {k}')
out[rel] = t
FUSE = '    FuseTicks: 50   # 原版 30 tick + 1 秒（和生存一区一样）\n'
for rel, names in ((MM + 'Mobs/shengguang.yml', ['SG_KuLiPa']), (MM + 'Mobs/shengguang_ta.yml', ['SG_T2_KuLiPa_W', 'SG_T2_KuLiPa_E'])):
    t = read(rel)
    for m in names:
        s = spot(rf'^{m}:\n(?:  .*\n)*?  Options:\n(?:    .*\n)*', t, m)
        if 'FuseTicks' in s[0]: die(m + ' 已经有 FuseTicks')
        t = t[:s.end()] + FUSE + t[s.end():]
    out[rel] = t
s = spot(r'^SG_T_GeBuLin:\n(?:  .*\n)*?    MovementSpeed: 0\.45\n', read(rel), '哥布林速度')
out[rel] = t[:s.end() - 5] + '0.36\n' + t[s.end():]
if SKY:  # 世界 BOSS 和它召的骑士走出场地会被拉回中央，跟着场地上移
    edit(MM + 'skills/shengguang_jinjie.yml', ('x=0;y=257;z=300;d=>26', 'x=0;y=275;z=300;d=>26'), ('location=0.5,257,300.5;world=shuaguai', 'location=0.5,275,300.5;world=shuaguai'))

# ==================== 楼层资料（照生存一区） ====================
FL = {9: dict(name='霜寂圣堂', c='&b', gate='军衔 上校 或 战斗 Lv.40', rank=(11, '上校'), fight=40, mat='BLUE_ICE', slot=3, elite='霜冠射手',
              ns=('&b霜鬃巨熊', TA['SG_T9_JuXiong']['hp']), we=('&3寒潮女巫', TA['SG_T9_NvWu']['hp']), drop='霜魄 50%、圣光徽记 5%', edrop='圣光徽记 2~3、霜魄 3~5'),
      10: dict(name='星陨天台', c='&d', gate='军衔 少将 或 战斗 Lv.45', rank=(13, '少将'), fight=45, mat='AMETHYST_SHARD', slot=5, elite='陨星核',
               ns=('&c陨铁魔猪', TA['SG_T10_MoZhu']['hp']), we=('&d星火幽灵', TA['SG_T10_YouLing']['hp']), drop='星辉碎片 50%、圣光徽记 5%', edrop='圣光徽记 2~3、星辉碎片 3~5')}
POS = {'n': (0.5, 292.4, '▲', '北', 'ns'), 's': (0.5, 308.6, '▼', '南', 'ns'), 'w': (-7.6, 300.5, '◀', '西', 'we'), 'e': (8.6, 300.5, '▶', '东', 'we')}
WARN = '王者全套 + 保护四，差一点都扛不住'

# ==================== 悬浮字 ====================
HD = 'DecentHolograms/holograms/'
hs = glob.glob(os.path.join(BASE, HD, 'shuaguai_ta*.yml'))
if len(hs) != (47 if SKY else 45): die(f'塔的悬浮字数量变了：{len(hs)}')
for f in hs:
    rel = HD + os.path.basename(f)
    t, k = re.subn(r'(?m)^(location: shuaguai:[\d.-]+:)([\d.-]+)(:)', lambda m: m[1] + my(m[2]) + m[3], read(rel))
    if k != 1: die(rel + ' 位置格式不对')
    out[rel] = t


def holo(name, x, y, z, lines):
    rel = HD + name + '.yml'
    if exists(rel): die(rel + ' 已经存在')
    out[rel] = (f'location: shuaguai:{x}:{y:g}:{z}\nenabled: true\ndisplay-range: 32\nupdate-range: 32\nupdate-interval: 20\nfacing: 0.0\ndown-origin: false\npages:\n- lines:\n'
                + ''.join(f"  - content: '{l}'\n" for l in lines))


for n, f in FL.items():
    c, y = f['c'], FY(n)
    L = [f'{c}&l✦ {n}F · {f["name"]} ✦', f'&f推荐装备：&c{WARN}', f'&f进入条件：&e{f["gate"]}', f'&6层精英 {f["elite"]} &f每 4 分钟出现在随机一个房间',
         f'&f精英掉落：&6{f["edrop"]}', '&b右键电梯 NPC 或 /ta 换层']
    if n == 10: L.insert(4, '&4首领 星渊监守者 &f在北房东边的首领房')
    holo(f'shuaguai_ta{n}_zx', 0.5, y + 4.2, 300.5, L)
    for r, (x, z, a, rn, k) in POS.items():
        holo(f'shuaguai_ta{n}_{r}', x, y + 3.9, z, [f'{c}&l{a} {rn}房 {a}', f'{f[k][0]} &7{f[k][1]} 血', f'&7掉落 &f{f["drop"]}'])
holo('shuaguai_ta10_boss', 12.6, FY(10) + 3.9, 270.5, ['&4&l☠ 首领房 ▶', '&d星渊监守者', '&f30 分钟一只 &8· &7掉落 &f圣光之心 ×2', '&7它靠声音找人，听到提示就蹲着别动'])
if SKY:
    edit(HD + 'shuaguai_ta9_rukou.yml', ('✦ 9F · 世界 BOSS ✦', '✦ 塔顶 · 审判庭 ✦'))
    edit(HD + 'shuaguai_world.yml', ('搬到杀戮尖塔 9F 了', '在杀戮尖塔塔顶'), ('点「9F 世界 BOSS」', '点「塔顶 · 审判庭」'))
    edit(HD + 'tp_jingying.yml', ('2F~8F', '2F~10F'))
    edit(HD + 'tp_shuaguai.yml', ('tp {player} 0.5 64 300.5', 'tp {player} 0.5 -63 300.5', 2))
else:  # 酸岛没开世界 BOSS，牌子上不再写时间和奖励
    edit(HD + 'dk_shuaguai.yml', ('8 层 PvE', '10 层 PvE'))
    edit(HD + 'shuaguai_men_w.yml', ("  - content: '&6往里走：世界 BOSS 竞技场'\n", ''))
    edit(HD + 'shuaguai_world.yml', ('&6&l◀ 世界 BOSS 竞技场 ◀', '&6&l◀ 旧竞技场 ◀'), ("  - content: '&e堕落圣骑士 &f每天 10/13/16/20/22 点'\n", "  - content: '&f世界 BOSS 还没开放'\n"),
         ("  - content: '&f前三名需伤害 >3% &7· 伤害 ≥2% 有参与奖'\n", "  - content: '&f打怪去杀戮尖塔：&e/ta'\n"))

# ==================== 菜单 ====================
rel = 'zMenu/inventories/ta.yml'
t, k = re.subn(r'(minecraft:tp %player% 0\.5 )(\d+)( )', lambda m: m[1] + my(m[2]) + m[3], read(rel))
if k != (9 if SKY else 8): die(f'电梯传送应有 {9 if SKY else 8} 处，实际 {k}')
t = one(t, 'slots: [0,1,2,3,4,5,6,7,8,9,11,13,15,17,18,20,22,24,26,28,29,30,32,33,34]', 'slots: [0,1,2,4,6,7,8,9,11,13,15,17,18,20,22,24,26,28,30,%s33,34]' % ('' if SKY else '32,'), '电梯背景')
if SKY:
    t = one(t, '  f9:\n    slot: 31\n', '  shenpan:\n    slot: 31\n', '电梯世界 BOSS')
    t = one(t, '&4&l9F 世界 BOSS', '&4&l塔顶 · 审判庭（世界 BOSS）', '电梯世界 BOSS')
    t = one(t, '在 9F 大厅中央降临', '在塔顶审判庭中央降临', '电梯世界 BOSS')
    t = one(t, '点击前往 9F', '点击前往塔顶', '电梯世界 BOSS')
else:
    t = one(t, '旧刷怪区 · 暗影地窟 · 世界 BOSS', '旧刷怪区 · 暗影地窟', '电梯旧刷怪区')
    t = one(t, '        - "&f世界 BOSS 竞技场也在这里（苦力怕房往西）"\n', '', '电梯旧刷怪区')
new = ''
for n, f in FL.items():
    lore = [f'&f推荐装备：&c{WARN}', f'&f{f["ns"][0][2:]}、{f["we"][0][2:]}：&7{f["drop"]}', f'&6精英 {f["elite"]}：&7{f["edrop"]}']
    if n == 10: lore.append('&4首领 星渊监守者（30 分钟）：&7圣光之心 ×2')
    lore += ['', '&e进入条件（满足一个即可）：', f'&f· 军衔 &e{f["rank"][1]} &f及以上（你现在：&d%sgrank_name%&f）',
             f'&f· 战斗技能 &eLv.{f["fight"]} &f及以上（你现在：&aLv.%auraskills_fighting%&f）', '', '&a死亡不掉落 &f· &e点击前往']
    new += (f'  f{n}:\n    slot: {f["slot"]}\n    item:\n      material: {f["mat"]}\n      name: "{f["c"]}&l{n}F {f["name"]}"\n      lore:\n' + ''.join(f'        - "{x}"\n' for x in lore)
            + f'    actions:\n      - type: close\n      - type: console-command\n        commands:\n          - "minecraft:execute in minecraft:shuaguai run minecraft:tp %player% 0.5 {FY(n)} 300.5 180 0"\n')
t = one(t, '  old:\n', new + '  old:\n', '电梯插入')
t = one(t, '  back:\n    slot: 27\n', '''  duihuan:
    slot: 29
    item:
      material: NETHERITE_CHESTPLATE
      name: "&5&l战利品兑换"
      lore:
        - "&f用塔里掉的战利品换武器、护甲、工具、道具"
        - "&f也可以输入 &e/dh"
        - ""
        - "&e点击打开兑换界面"
    actions:
      - type: close
      - type: player-command
        commands:
          - "dh"
  back:
    slot: 27
''', '电梯返回')
items = yaml.safe_load(t)['items']
used = [i['slot'] for i in items.values() if 'slot' in i] + items['background']['slots']
if len(used) != len(set(used)): die('电梯菜单有两个图标在同一格')
out[rel] = t
edit('zMenu/inventories/caidan.yml', ('&f8 层，越往上', '&f10 层，越往上'))
if not SKY: edit('zMenu/inventories/caidan.yml', ('猎魔 / 暗影 / 王者装备', '猎魔 / 暗影 / 王者 / 圣光装备'))

# ==================== SG-RPG ====================
rel = 'SG-RPG/config.yml'
t = read(rel)
a = t.index('  ta-2f:')
b = spot(r'^# ---------- 世界 BOSS', t, 'SG-RPG 世界 BOSS').start()
z, k = re.subn(r'(min: \[-45, |max: \[55, |push-back: \[0\.5, )(\d+)', lambda m: m[1] + '%d' % (int(m[2]) - 127), t[a:b])
if k != 21: die(f'楼层门槛坐标应有 21 处，实际 {k}')
zs = ''
for n, f in FL.items():
    zs += (f'  ta-{n}f:\n    enabled: true\n    world: shuaguai\n    min: [-45, {FY(n) - 3}, 250]\n    max: [55, {FY(n) + 20}, 345]\n    require:\n      rank: {f["rank"][0]}       # {f["rank"][1]}\n      fighting: {f["fight"]}\n'
           f'    push-back: [0.5, -63, 300.5, 180]\n    message: "<red><bold>[杀戮尖塔 {n}F]</bold> 进入条件不足，传送失败！需要 <yellow>军衔 {f["rank"][1]}</yellow> 或 <yellow>战斗 Lv.{f["fight"]}</yellow>（满足一个即可）。输入 <aqua>/rank</aqua> 看军衔，<aqua>/skills</aqua> 看战斗等级</red>"\n')
t = t[:a] + z.rstrip('\n') + '\n' + zs + '\n' + t[b:]
if SKY:
    t = one(t, '  # 2026-12-23 用户定：搬到杀戮尖塔 9F\n', '  # 杀戮尖塔塔顶 · 审判庭\n', '世界 BOSS')
    t = one(t, 'location: [0.5, 257, 300.5]', 'location: [0.5, 275, 300.5]', '世界 BOSS')
    t = one(t, 'go-location: [0.5, 256, 335.5, 180]', 'go-location: [0.5, 274, 335.5, 180]', '世界 BOSS')
    t = one(t, '降临杀戮尖塔 9F！', '降临杀戮尖塔塔顶！', '世界 BOSS 公告', 2)
    t = one(t, '传送到杀戮尖塔 9F 世界 BOSS', '传送到杀戮尖塔塔顶的世界 BOSS', '世界 BOSS 公告', 2)
rw = ''
for mid, nm, rs, r, x in [('SG_T9_JuXiong', '霜鬃巨熊', 'NS', 8, 32), ('SG_T9_NvWu', '寒潮女巫', 'WE', 8, 32), ('SG_T9_JY', '霜冠射手', 'NSWE', 80, 550),
                          ('SG_T10_MoZhu', '陨铁魔猪', 'NS', 10, 40), ('SG_T10_YouLing', '星火幽灵', 'WE', 10, 40), ('SG_T10_JY', '陨星核', 'NSWE', 100, 700)]:
    rw += ''.join(f'    {mid}_{k}: {{ name: {nm}, rank-exp: {r}, fighting-xp: {x} }}\n' for k in rs)
rw += '    SG_T10_Boss_XingYuan: { name: 星渊监守者, rank-exp: 350, fighting-xp: 1800, broadcast: true }\n'
out[rel] = one(t, '    SG_T2_Boss_ShiWang:', rw + '    SG_T2_Boss_ShiWang:', '击杀奖励')

# gear.yml：只插入，不碰现有价格
rel, new = 'SG-RPG/gear.yml', src(os.path.join(RES, 'gear.yml'))
t = read(rel); before = yaml.safe_load(t); want = yaml.safe_load(new)
if 6 in before['tiers'] or {'sg_sword', 'xuantie_dun', 'wz_crossbow'} & set(before['pieces']): die('gear.yml 已经加过')
if [k for k, v in before['pieces'].items() if v.get('menu-slot') == 40]: die('兑换界面 40 格被占了')
i = new.index('  # 玄铁重盾：')
dun = new[i:new.index('\n\n', i)] + '\n\n'
s = spot(r'^  # ===== 金币神器', t, 'gear 金币神器'); t = t[:s.start()] + dun + t[s.start():]
t, k = re.subn(r'^(  "36": ".*旋风棒)"', r'\1、玄铁重盾"', t, flags=re.M)
if k != 1: die('gear.yml 「其他」标签对不上')
MATS = ('SG_ShuangPo', 'SG_XingHui', 'SG_ShengHui', 'SG_ShengXin')
s = spot(r'^  "minecraft:diamond_pickaxe":', t, 'gear 材料')
t = t[:s.start()] + ''.join(spot(rf'^  {m}: .*\n', new, m)[0] for m in MATS) + t[s.start():]
p = spot(r'^pieces:', t, 'gear pieces').start()
head = t[:p].split('\n'); i = len(head) - 1
while head[i].strip() == '' or head[i].startswith('#'): i -= 1  # 新档位插在 pieces 前面那几行注释之前
tier = new[new.index('  # 档位号 4、5 已经给了'):new.index('\n# 装备。slot')]
t = '\n'.join(head[:i + 1]) + '\n' + tier.rstrip('\n') + '\n' + '\n'.join(head[i + 1:]) + t[p:]
s = spot(r'^  # 不可损坏工具（先只做镐）', t, 'gear 镐')
t = t[:s.start()] + new[new.index('  # ===== 弩（2026-12-24'):new.index('  # 不可损坏工具（先只做镐）')] + t[s.start():]
s = spot(r'^    set-health: 10\b.*$', t, 'gear 套装生命')
t = t[:s.start()] + spot(r'^    set-health-global: 10\b.*$', new, '仓库 套装生命')[0] + t[s.end():]
after = yaml.safe_load(t); same = copy.deepcopy(after)
for m in MATS: del same['materials'][m]
if same['tiers'].pop(6) != want['tiers'][6] or after['tiers'][6].get('armor-look') != 'chainmail': die('圣光档和仓库不一样')
if same['tiers'][1].pop('set-health-global') != 10: die('套装生命没改对')
same['tiers'][1]['set-health'] = 10
added = [k for k in same['pieces'] if k not in before['pieces']]
for k in added:
    if same['pieces'].pop(k) != want['pieces'][k]: die('装备和仓库不一样：' + k)
same['shenqi-labels']['36'] = before['shenqi-labels']['36']
if same != before or len(added) != 14: die(f'gear.yml 别的内容变了，或装备数不对 {added}')
print('新装备', ' '.join(added))
for k in added:  # 圣光档金币 = 本区王者价 ×2
    v = after['pieces'][k]
    if v['tier'] != 6: continue
    o = after['pieces'][v['upgrade-from']]
    print(f'  {v["name"]} {v["gold"]} ← {o["name"]} {o["gold"]}{"" if k == "sg_crossbow" else "（本区原价）"}')
    if v['gold'] != 2 * o['gold']: die(v['name'] + ' 不是王者价的两倍')
out[rel] = t
rel, new = 'SG-RPG/skill-tickets.yml', src(os.path.join(RES, 'skill-tickets.yml'))
t = read(rel); before = yaml.safe_load(t)
if 'da_shengguang' in before['recipes'] or any(r['slot'] == 40 for r in before['recipes'].values()): die('技能券 40 格被占了')
s = spot(r'^  da_shenyuan: .*(?:\n|\Z)', t, '技能券')
t = t[:s.start()] + s[0].rstrip('\n') + '\n' + spot(r'^  da_shengguang: .*$', new, '仓库 技能券')[0] + '\n' + t[s.end():]
same = yaml.safe_load(t)
if same['recipes'].pop('da_shengguang').get('weekly-limit') != 3 or same != before: die('技能券别的内容变了')
out[rel] = t

# ==================== SG-PvE ====================
rel = 'SG-PvE/config.yml'
t, k = re.subn(r'(?m)^(    [1-8]: \{ y: )(\d+)', lambda m: m[1] + my(m[2]), read(rel))
if k != 8: die('SG-PvE 楼层应有 8 行')
t = one(t, 'name: 王者之座, rank: 9, fighting: 30 }\n', 'name: 王者之座, rank: 9, fighting: 30 }\n' + ''.join(
    f'    {n}: {{ y: {FY(n)}, name: {f["name"]}, rank: {f["rank"][0]}, fighting: {f["fight"]} }}\n' for n, f in FL.items()), '楼层')
t = one(t, 'tower:\n  center:', 'tower:\n  # 1F 大厅；在旧位置下线、/back 到旧高度的人送到这里。moved-at 是搬塔的时间（秒），这之前下线的一律送回\n'
        '  hall: [0.5, -63, 300.5]\n  moved-at: 0\n' + ('  arena-y: 274\n' if SKY else '') + '  center:', '塔')
t = one(t, '  timeout-seconds: 8\n', '  timeout-seconds: 60\n', '连杀')
t = one(t, '^SG_T\\\\d_', '^SG_T\\\\d+_', '词缀')
t = one(t, 'SG_HuiJi_JJ, SG_ShenYuanHe]', 'SG_HuiJi_JJ, SG_ShenYuanHe, SG_ShuangPo, SG_XingHui, SG_ShengHui]', '加成材料')
t = one(t, '    8: ["SG_ShenYuanHe 1-2", "SG_HuiJi_JJ 1-2"]\n', '    8: ["SG_ShenYuanHe 1-2", "SG_HuiJi_JJ 1-2"]\n    9: ["SG_ShuangPo 4-8", "SG_ShengHui 1-2"]\n    10: ["SG_XingHui 4-8", "SG_ShengHui 1-2"]\n', '哥布林')
d = [('d9_a', 9, 'SG_T9_JuXiong', '霜鬃巨熊', 16, 5300, 55, 'SG_ShuangPo 3'), ('d9_b', 9, 'SG_T9_NvWu', '寒潮女巫', 16, 5300, 55, 'SG_ShuangPo 3'),
     ('d9_jy', 9, 'SG_T9_JY', '霜冠射手', 3, 7500, 87, 'SG_ShengHui 1'), ('d10_a', 10, 'SG_T10_MoZhu', '陨铁魔猪', 14, 5800, 60, 'SG_XingHui 3'),
     ('d10_b', 10, 'SG_T10_YouLing', '星火幽灵', 14, 5800, 60, 'SG_XingHui 3'), ('d10_jy', 10, 'SG_T10_JY', '陨星核', 3, 8200, 95, 'SG_ShengHui 1')]
s = ''.join(f'    - {{ id: {i}, floor: {n}, type: kill, name: "击杀 {a} 只{nm}（{n}F{" 精英" if i.endswith("jy") else ""}）", mobs: [{m}], amount: {a}, reward: {{ gold: {g}, rank-exp: {r}, items: ["{it}"] }} }}\n'
            for i, n, m, nm, a, g, r, it in d)
t = one(t, '    - { id: d_streak30,', s + '    - { id: d_streak30,', '日常')
w = ''.join(f'    - {{ id: w{n}_jy, floor: {n}, type: kill, name: "击杀 20 只 {n}F 层精英", mobs: [SG_T{n}_JY], amount: 20, reward: {{ gold: {g}, rank-exp: {r}, items: ["SG_ShengHui 3"] }} }}\n' for n, g, r in ((9, 39500, 305), (10, 43000, 330)))
w += '    - { id: w10_boss, floor: 10, type: kill, name: "击败 3 次 10F 首领（星渊监守者）", mobs: [SG_T10_Boss_XingYuan], exclude: [Summoner, Xiao], amount: 3, reward: { gold: 50000, rank-exp: 400, items: ["SG_ShengXin 1"] } }\n'
i = spot(r'^# ---------- F 图鉴', t, '图鉴标题').start()
t = t[:i].rstrip('\n') + '\n' + w + '\n' + t[i:]
cx = ''
for n, f, g, r, es in [(9, FL[9], 18000, 270, [('SG_T9_JuXiong', '&b', '霜魄 50%'), ('SG_T9_NvWu', '&3', '霜魄 50%'), ('SG_T9_JY', '&b&l', '圣光徽记 2~3')]),
                       (10, FL[10], 20000, 300, [('SG_T10_MoZhu', '&c', '星辉碎片 50%'), ('SG_T10_YouLing', '&d', '星辉碎片 50%'), ('SG_T10_JY', '&6&l', '圣光徽记 2~3'),
                                                 ('SG_T10_Boss_XingYuan', '&5&l', '圣光之心 ×2')])]:
    cx += f'    f{n}:\n      name: "{f["c"]}&l{n}F {f["name"]}"\n      reward: {{ gold: {g}, rank-exp: {r}, health: 1 }}\n      entries:\n' + ''.join(
        f'        {m}: {{ name: "{co}{TA[m]["name"]}", hp: {TA[m]["hp"]}, damage: {TA[m]["codex"]}, drops: "{dr}" }}\n' for m, co, dr in es)
t = one(t, '    boss:\n      name: "&4&l首领"', cx + '    boss:\n      name: "&4&l首领"', '图鉴')
if 'mob-damage' in t: die('SG-PvE 已经有 mob-damage')
t = t.rstrip('\n') + f'''

# ---------- 9F、10F 普攻伤害（减伤之前的数） ----------
# 全套王者 + 保护四，{KOU}。hit 近战/箭/火球，magic 药水（不过护甲），sonic 音波
mob-damage:
''' + ''.join(f'  {m}: {{ ' + ', '.join(f'{a}: {b}' for a, b in v['dmg'].items()) + ' }\n' for m, v in TA.items())
out[rel] = t
rel = 'SG-PvE/bosses.yml'
t, k = re.subn(r'(center: \[[\d.]+, )(\d+)(, )', lambda m: m[1] + my(m[2]) + m[3], read(rel))
if k != 6 or 'SG_World' in t or 'SG_T10' in t: die(f'bosses.yml 首领中心应有 6 处，实际 {k}')
t = one(t, '#   summon  召小怪', '#   listen  听声辨位：warn 秒内动静最大的 count 人挨 damage（蹲下不动没动静，noise 是起步线）；全场安静则瘫痪 stun 秒\n#   gravity 引力：前 drag 秒把全场往身边拖，warn 秒时 radius 格内爆开\n#   summon  召小怪', '首领技能说明')
out[rel] = t.rstrip('\n') + '\n\n' + src(os.path.join(REPO, 'deploy/tower_v2/boss10.yml')).rstrip('\n') + '\n'

# 写死的掉落概率改成「最低~最高（看抢夺）」
for rel in ['zMenu/inventories/ta.yml', 'SG-PvE/config.yml'] + sorted(r for r in out if r.startswith(HD + 'shuaguai_ta')):
    out[rel] = looting.patch_text(out[rel])[0]

# ==================== 系统商店回收新材料 ====================
if HUISHOU[ZONE]:
    rel = 'SG-Shop/recycle.yml'
    t = read(rel); before = yaml.safe_load(t)
    top = [k for k in before if isinstance(before[k], dict) and 'loot_shenyuanhe' in before[k]]
    if len(top) != 1 or list(before)[-1] != top[0] or list(before[top[0]])[-1] != 'loot_shenyuanhe': die('recycle.yml 最后一项不是深渊之核')
    mat = yaml.safe_load(out[MM + 'Items/shengguang_ta910.yml'])
    new = ''
    for m, (price, quota) in HUISHOU[ZONE].items():
        k = 'loot_' + m[3:].lower()
        if k in before[top[0]] or m in t: die('recycle.yml 已经有 ' + m)
        new += (f'  {k}:\n    name: {MING[m]}\n    category: loot\n    unit: 1\n    price: {price}\n    quota: {quota}\n    decay: false\n'
                f'    icon: {mat[m]["Id"]}\n    mythic:\n    - id: {m}\n      material: {mat[m]["Id"]}\n      name: {MING[m]}\n')
    t = one(t, '\n  loot_shenyuanhe:\n', '\n' + new + '  loot_shenyuanhe:\n', rel)
    same = yaml.safe_load(t)
    for m in HUISHOU[ZONE]: same[top[0]].pop('loot_' + m[3:].lower())
    if same != before: die('recycle.yml 别的内容变了')
    out[rel] = t

# ==================== 只有一个区有的 ====================
if SKY:
    A = '# 塔里能用的指令（第一个词），其余拦下'
    edit('SG-Abyss/config.yml', (A, '# 每人每局最多用几个不死图腾，用完后手里有也不起作用（不会消耗）；0 = 塔里不能用\ntotem-limit: 5\n\n' + A))
else:
    t = read('SG-Quest/config.yml')
    if re.search(r'(?m)^(daily|treasure|guide):', t) or yaml.safe_load(t)['bounty']['enabled'] or yaml.safe_load(t)['build-contest']['enabled']: die('SG-Quest 配置和准备时不一样')
    t = one(t, 'menu-command: caidan\n', '''menu-command: caidan

# ---------- 酸岛只开新手引导和钓鱼大赛，下面这些都关着 ----------
# 每日委托、藏宝图：没有这两行时新版会自动生成 daily.yml、treasure.yml 并启用
daily: false
treasure: false
# 新人引导按钮（生存一区的地皮、资源世界）；酸岛的新手引导是下面的 newbie
guide: {enabled: false}
''', 'SG-Quest')
    s = spot(r'^  header-lore: \[.*\]\n', t, 'SG-Quest 标题')
    out['SG-Quest/config.yml'] = t[:s.end()] + '''  help-lore: ["&f点开一章，做到要求就能点任务领奖", "&f按顺序做，做完一步解锁下一步"]
  rows:
    2: {pane: YELLOW_STAINED_GLASS_PANE, name: "&b&l新手引导", lore: []}
    4: {pane: ORANGE_STAINED_GLASS_PANE, name: "&6&l活动", lore: ["&f每天 20:00 钓鱼大赛"]}
''' + t[s.end():]

# ==================== NPC：搬 8 层的电梯员、军需官，9F/10F 照 8F 的抄一份 ====================
rel = 'FancyNpcs/npcs.yml'
npc, k, old = [], 0, yaml.safe_load(read(rel))
for b in re.split(r'(?m)^(?=  [0-9a-f]{8}-[0-9a-f-]{27}:\n)', read(rel)):
    nm = re.search(r'(?m)^    name: (sg_ta_\d|sg_dh_sg_\d)$', b)
    if not nm:
        npc.append(b); continue
    if '      world: shuaguai\n' not in b: die(nm[1] + ' 不在刷怪世界')
    b = re.sub(r'(?m)^(      y: )([\d.]+)$', lambda m: m[1] + '%.1f' % float(my(m[2])), b, count=1); k += 1
    npc.append(b)
    if nm[1] in ('sg_ta_8', 'sg_dh_sg_8'):
        for n in (9, 10):
            c = b.replace('name: ' + nm[1], 'name: ' + nm[1][:-1] + str(n), 1).replace('<white>8F</white>', f'<white>{n}F</white>')
            c = c.replace('      y: %.1f' % FY(8), '      y: %.1f' % FY(n), 1)
            npc.append(re.sub(r'^  [0-9a-f-]{36}', '  ' + str(uuid.uuid5(uuid.NAMESPACE_DNS, f'sg-{ZONE}-' + nm[1][:-1] + str(n))), c))
if k != 16: die(f'塔里 NPC 应有 16 个，实际 {k}')
out[rel] = ''.join(npc)
if len(yaml.safe_load(out[rel])['npcs']) != len(old['npcs']) + 4: die('NPC 数量不对')

for rel, t in out.items():
    try: yaml.safe_load(t)
    except yaml.YAMLError as e: die(f'{rel} 解析失败 {e}')
left = [r for r, t in out.items() if re.search(r'9F[ ·]*世界 ?BOSS|tp %player% 0\.5 (?:64|88|112|136|160|184|208|232|256) ', t)]
if left: die(f'还有旧高度或旧叫法：{left}')


# ==================== 写包 ====================
def sha(b): return hashlib.sha256(b).hexdigest()


JARS = {'SG-PvE': ('deploy/surv1/worldboss_hard_1224/SG-PvE-1.4.0.jar', 'dad0e211'), 'SG-RPG': ('deploy/surv1/zhengti_1225/bin/SG-RPG-1.12.4.jar', 'cf7c4d21'),
        'SG-Quest': ('deploy/surv1/zhengti_1225/bin/SG-Quest-1.6.3.jar', '27263915')}
if SKY: JARS['SG-Abyss'] = ('deploy/surv1/totem_1225/bin/SG-Abyss-1.0.9.jar', '416ff30c')
LIB = {'packetevents-spigot-2.15.1.jar': '7574f06ce5bbe2fc6c342c220465eeba4bae95b1aa9765d7ae2c636f370ddd53', 'SG-ChunkFix-1.0.0.jar': '50c645abe4f8c863b88f985015acf19bcd9e8dfa1e19cd16ca4c9ada203963ab'}
put = []  # (包里的路径, 内容)
for name, (p, h) in JARS.items():
    live = [os.path.basename(f) for f in glob.glob(os.path.join(BASE, name + '-[0-9]*.jar'))]
    b = open(os.path.join(REPO, p), 'rb').read()
    if len(live) != 1 or not sha(b).startswith(h): die(f'{name} 的 jar 对不上：{live}')
    put.append(('update/' + live[0], b))
for name, h in LIB.items():
    b = open(os.path.join(LIBS, name), 'rb').read()
    if sha(b) != h or glob.glob(os.path.join(BASE, name.split('-')[0] + ('-spigot' if name[0] == 'p' else '-ChunkFix') + '*')): die(name + ' 校验不对，或区里已经有了')
    put.append(('plugins/' + name, b))
lines = []


def step(how, old, rel, data):
    put.append(('move/files/' + rel, data)); lines.append('\t'.join((how, old, sha(data), rel)))


for rel, t in sorted(out.items()):
    p = os.path.join(BASE, rel)
    if not os.path.exists(p): how, old = 'NEW', '-'
    elif '/Spawners/' in rel: how, old = 'SET', '*'  # MythicMobs 关服时会重写计时，内容不看
    else: how, old = 'SET', sha(open(p, 'rb').read())
    step(how, old, 'plugins/' + rel, t.encode('utf-8'))
dim = 'zhucheng/dimensions/minecraft/shuaguai/'
for k in 'region', 'poi':  # 塔都在这两个文件里；实体文件不动，旧怪旧箭由 SG-PvE 在搬完后第一次加载区块时清
    for r in 'r.-1.0.mca', 'r.0.0.mca':
        step('SET', '*', dim + k + '/' + r, open(os.path.join(REGION, k, r), 'rb').read())
if os.path.exists(OUT): die(OUT + ' 已经有了，先挪开')
for rel, b in put + [('move/list.txt', ('\n'.join(lines) + '\n').encode('utf-8'))]:
    p = os.path.join(OUT, rel); os.makedirs(os.path.dirname(p), exist_ok=True)
    open(p, 'wb').write(b)
print(ZONE, '改', sum(l.startswith('SET') for l in lines), '个，新增', sum(l.startswith('NEW') for l in lines), '个，jar', len(JARS) + len(LIB), '个 →', OUT)
