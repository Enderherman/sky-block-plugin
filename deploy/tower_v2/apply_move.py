# -*- coding: utf-8 -*-
"""杀戮尖塔重排：改配置。先全部算好、都能解析才写，写之前备份原文件。
python -X utf8 apply_move.py <surv1 目录> <MythicMobs 新文件目录> <搬好的 region 目录> [--write]
只读线上文件，把新文件和清单写进 plugins/SG-PvE/move（加 --write 才写）；下次重启时 SG-PvE 1.3.0 在加载世界之前一次换完（PendingMove.java）。
坐标：y 63~242 减 127（1F~8F），254~301 加 18（世界 BOSS 场地）。只动塔相关的行。
"""
import glob
import hashlib
import os
import re
import sys
import uuid

import yaml

ROOT, MM, REGION = sys.argv[1], sys.argv[2], sys.argv[3]
BASE = os.path.join(ROOT, 'plugins')
WRITE = '--write' in sys.argv
out = {}


def die(m):
    sys.exit('停：' + m + '（什么都没写）')


def read(rel):
    if rel in out: return out[rel]
    return open(os.path.join(BASE, rel), 'rb').read().decode('utf-8').replace('\r\n', '\n')


def one(t, a, b, what, n=1):
    if t.count(a) != n: die(f'{what}：「{a[:50]}」应有 {n} 处，实际 {t.count(a)} 处')
    return t.replace(a, b)


def my(y):
    y = float(y)
    if 63 <= y < 243: y -= 127
    elif 254 <= y <= 302: y += 18
    else: die(f'y={y} 不在塔的旧范围，可能已经搬过')
    return ('%g' % round(y, 3))


def FY(n):
    return -63 + 24 * (n - 1)


# ---------- 刷怪点 ----------
for f in glob.glob(os.path.join(BASE, 'MythicMobs/Spawners/sg_t*.yml')):
    rel = os.path.relpath(f, BASE).replace(os.sep, '/')
    if re.search(r'sg_t(9|10)', rel): continue
    t, k = re.subn(r'(?m)^(  Y: )([\d.-]+)$', lambda m: m[1] + my(m[2]), read(rel))
    if k != 1: die(rel + ' 没找到 Y')
    out[rel] = t
# ---------- 新怪文件 ----------
for f in glob.glob(os.path.join(MM, '**', '*.yml'), recursive=True):
    rel = 'MythicMobs/' + os.path.relpath(f, MM).replace(os.sep, '/')
    if os.path.exists(os.path.join(BASE, rel)): die(rel + ' 已经存在')
    out[rel] = open(f, encoding='utf-8').read()
# ---------- 技能里的固定坐标 ----------
rel = 'MythicMobs/skills/shengguang_ta.yml'
out[rel] = re.sub(r'(@Location\{c=[\d.-]+,)([\d.]+)(,)', lambda m: m[1] + my(m[2]) + m[3], read(rel))
# ---------- 悬浮字 ----------
HD = 'DecentHolograms/holograms/'
for f in glob.glob(os.path.join(BASE, HD, 'shuaguai_*.yml')):
    rel = HD + os.path.basename(f)
    t, k = re.subn(r'(?m)^(location: shuaguai:[\d.-]+:)([\d.-]+)(:)', lambda m: m[1] + my(m[2]) + m[3], read(rel))
    if k != 1: die(rel + ' 位置格式不对')
    out[rel] = t
out[HD + 'shuaguai_ta9_rukou.yml'] = one(out[HD + 'shuaguai_ta9_rukou.yml'], '✦ 9F · 世界 BOSS ✦', '✦ 塔顶 · 审判庭 ✦', '塔顶悬浮字')


def holo(name, x, y, z, lines):
    rel = HD + name + '.yml'
    if os.path.exists(os.path.join(BASE, rel)): die(rel + ' 已经存在')
    out[rel] = (f'location: shuaguai:{x}:{y:g}:{z}\nenabled: true\ndisplay-range: 32\nupdate-range: 32\nupdate-interval: 20\nfacing: 0.0\ndown-origin: false\npages:\n- lines:\n'
                + ''.join(f"  - content: '{l}'\n" for l in lines))


FL = {9: dict(name='霜寂圣堂', c='&b', gate='军衔 上校 或 战斗 Lv.40', rank=(11, '上校'), fight=40, mat='BLUE_ICE', slot=3, elite='霜冠射手',
              ns=('&b霜鬃巨熊', 480), we=('&3寒潮女巫', 440), drop='霜魄 50%、圣光徽记 5%', edrop='圣光徽记 2~3、霜魄 3~5'),
      10: dict(name='星陨天台', c='&d', gate='军衔 少将 或 战斗 Lv.45', rank=(13, '少将'), fight=45, mat='AMETHYST_SHARD', slot=5, elite='陨星核',
               ns=('&c陨铁魔猪', 600), we=('&d星火幽灵', 480), drop='星辉碎片 50%、圣光徽记 5%', edrop='圣光徽记 2~3、星辉碎片 3~5')}
POS = {'n': (0.5, 292.4, '▲', '北', 'ns'), 's': (0.5, 308.6, '▼', '南', 'ns'), 'w': (-7.6, 300.5, '◀', '西', 'we'), 'e': (8.6, 300.5, '▶', '东', 'we')}
WARN = '王者全套 + 保护四，差一点都扛不住'
for n, f in FL.items():
    c, y = f['c'], FY(n)
    L = [f'{c}&l✦ {n}F · {f["name"]} ✦', f'&f推荐装备：&c{WARN}', f'&f进入条件：&e{f["gate"]}', f'&6层精英 {f["elite"]} &f每 4 分钟出现在随机一个房间',
         f'&f精英掉落：&6{f["edrop"]}', '&b右键电梯 NPC 或 /ta 换层']
    if n == 10: L.insert(4, '&4首领 星渊监守者 &f在北房东边的首领房')
    holo(f'shuaguai_ta{n}_zx', 0.5, y + 4.2, 300.5, L)
    for r, (x, z, a, rn, k) in POS.items():
        holo(f'shuaguai_ta{n}_{r}', x, y + 3.9, z, [f'{c}&l{a} {rn}房 {a}', f'{f[k][0]} &7{f[k][1]} 血', f'&7掉落 &f{f["drop"]}'])
holo('shuaguai_ta10_boss', 12.6, FY(10) + 3.9, 270.5, ['&4&l☠ 首领房 ▶', '&d星渊监守者', '&f45 分钟一只 &8· &7掉落 &f圣光之心 ×2', '&7它靠声音找人，听到提示就蹲着别动'])
# ---------- 电梯 ----------
rel = 'zMenu/inventories/ta.yml'
t = re.sub(r'(minecraft:tp %player% 0\.5 )(\d+)( )', lambda m: m[1] + my(m[2]) + m[3], read(rel))
t = one(t, 'slots: [0,1,2,3,4,5,6,', 'slots: [0,1,2,4,6,', '电梯背景')
t = one(t, '&f在 9F 大厅中央降临', '&f在塔顶审判庭中央降临', '电梯世界BOSS'); t = one(t, '点击前往 9F', '点击前往塔顶', '电梯世界BOSS')
new = ''
for n, f in FL.items():
    lore = [f'&f推荐装备：&c{WARN}', f'&f{f["ns"][0][2:]}、{f["we"][0][2:]}：&7{f["drop"]}', f'&6精英 {f["elite"]}：&7{f["edrop"]}']
    if n == 10: lore.append('&4首领 星渊监守者（45 分钟）：&7圣光之心 ×2')
    lore += ['', '&e进入条件（满足一个即可）：', f'&f· 军衔 &e{f["rank"][1]} &f及以上（你现在：&d%sgrank_name%&f）',
             f'&f· 战斗技能 &eLv.{f["fight"]} &f及以上（你现在：&aLv.%auraskills_fighting%&f）', '', '&a死亡不掉落 &f· &e点击前往']
    new += (f'  f{n}:\n    slot: {f["slot"]}\n    item:\n      material: {f["mat"]}\n      name: "{f["c"]}&l{n}F {f["name"]}"\n      lore:\n' + ''.join(f'        - "{x}"\n' for x in lore)
            + f'    actions:\n      - type: close\n      - type: console-command\n        commands:\n          - "minecraft:execute in minecraft:shuaguai run minecraft:tp %player% 0.5 {FY(n)} 300.5 180 0"\n')
out[rel] = one(t, '  old:\n', new + '  old:\n', '电梯插入')
# ---------- SG-RPG ----------
rel = 'SG-RPG/config.yml'
t = read(rel)
a, b = t.index('  ta-2f:'), t.index('# ---------- 世界 BOSS')
z = re.sub(r'(min: \[-45, |max: \[55, |push-back: \[0\.5, )(\d+)', lambda m: m[1] + ('%d' % (int(m[2]) - 127)), t[a:b])
zs = ''
for n, f in FL.items():
    zs += (f'  ta-{n}f:\n    enabled: true\n    world: shuaguai\n    min: [-45, {FY(n) - 3}, 250]\n    max: [55, {FY(n) + 20}, 345]\n    require:\n      rank: {f["rank"][0]}       # {f["rank"][1]}\n      fighting: {f["fight"]}\n'
           f'    push-back: [0.5, -63, 300.5, 180]\n    message: "<red><bold>[杀戮尖塔 {n}F]</bold> 进入条件不足，传送失败！需要 <yellow>军衔 {f["rank"][1]}</yellow> 或 <yellow>战斗 Lv.{f["fight"]}</yellow>（满足一个即可）。输入 <aqua>/rank</aqua> 看军衔，<aqua>/skills</aqua> 看战斗等级</red>"\n')
t = t[:a] + z.rstrip('\n') + '\n' + zs + '\n' + t[b:]
t = one(t, 'location: [0.5, 257, 300.5]', 'location: [0.5, 275, 300.5]', '世界BOSS'); t = one(t, 'go-location: [0.5, 256, 335.5, 180]', 'go-location: [0.5, 274, 335.5, 180]', '世界BOSS')
t = one(t, '杀戮尖塔 9F！<click', '杀戮尖塔塔顶！<click', '世界BOSS公告'); t = one(t, "传送到杀戮尖塔 9F 世界 BOSS", "传送到杀戮尖塔塔顶的世界 BOSS", '世界BOSS公告', 2)
rw = ''
for mid, nm, rs, r, x in [('SG_T9_JuXiong', '霜鬃巨熊', 'NS', 8, 32), ('SG_T9_NvWu', '寒潮女巫', 'WE', 8, 32), ('SG_T9_JY', '霜冠射手', 'NSWE', 80, 550),
                          ('SG_T10_MoZhu', '陨铁魔猪', 'NS', 10, 40), ('SG_T10_YouLing', '星火幽灵', 'WE', 10, 40), ('SG_T10_JY', '陨星核', 'NSWE', 100, 700)]:
    rw += ''.join(f'    {mid}_{k}: {{ name: {nm}, rank-exp: {r}, fighting-xp: {x} }}\n' for k in rs)
rw += '    SG_T10_Boss_XingYuan: { name: 星渊监守者, rank-exp: 350, fighting-xp: 1800, broadcast: true }\n'
i = t.index('    SG_T2_Boss_ShiWang:')
out[rel] = t[:i] + rw + t[i:]
# ---------- SG-PvE ----------
rel = 'SG-PvE/config.yml'
t = read(rel)
t = re.sub(r'(?m)^(    [1-8]: \{ y: )(\d+)', lambda m: m[1] + my(m[2]), t)
t = one(t, 'name: 王者之座, rank: 9, fighting: 30 }\n', 'name: 王者之座, rank: 9, fighting: 30 }\n' + ''.join(
    f'    {n}: {{ y: {FY(n)}, name: {f["name"]}, rank: {f["rank"][0]}, fighting: {f["fight"]} }}\n' for n, f in FL.items()), '楼层')
t = one(t, 'tower:\n  center:', 'tower:\n  # 1F 大厅；在旧位置下线、/back 到旧高度的人送到这里。moved-at 是搬塔的时间（秒），这之前下线的一律送回\n'
        f'  hall: [0.5, -63, 300.5]\n  moved-at: 0\n  arena-y: 274\n  center:', '塔')
t = one(t, '^SG_T\\\\d_', '^SG_T\\\\d+_', '词缀')
t = one(t, '    8: ["SG_ShenYuanHe 1-2", "SG_HuiJi_JJ 1-2"]\n', '    8: ["SG_ShenYuanHe 1-2", "SG_HuiJi_JJ 1-2"]\n    9: ["SG_ShuangPo 4-8", "SG_ShengHui 1-2"]\n    10: ["SG_XingHui 4-8", "SG_ShengHui 1-2"]\n', '哥布林')
d = [('d9_a', 9, 'SG_T9_JuXiong', '霜鬃巨熊', 16, 5300, 55, 'SG_ShuangPo 3'), ('d9_b', 9, 'SG_T9_NvWu', '寒潮女巫', 16, 5300, 55, 'SG_ShuangPo 3'),
     ('d9_jy', 9, 'SG_T9_JY', '霜冠射手', 3, 7500, 87, 'SG_ShengHui 1'), ('d10_a', 10, 'SG_T10_MoZhu', '陨铁魔猪', 14, 5800, 60, 'SG_XingHui 3'),
     ('d10_b', 10, 'SG_T10_YouLing', '星火幽灵', 14, 5800, 60, 'SG_XingHui 3'), ('d10_jy', 10, 'SG_T10_JY', '陨星核', 3, 8200, 95, 'SG_ShengHui 1')]
s = ''.join(f'    - {{ id: {i}, floor: {n}, type: kill, name: "击杀 {a} 只{nm}（{n}F{" 精英" if i.endswith("jy") else ""}）", mobs: [{m}], amount: {a}, reward: {{ gold: {g}, rank-exp: {r}, items: ["{it}"] }} }}\n'
            for i, n, m, nm, a, g, r, it in d)
t = one(t, '    - { id: d_streak30,', s + '    - { id: d_streak30,', '日常')
w = ''.join(f'    - {{ id: w{n}_jy, floor: {n}, type: kill, name: "击杀 20 只 {n}F 层精英", mobs: [SG_T{n}_JY], amount: 20, reward: {{ gold: {g}, rank-exp: {r}, items: ["SG_ShengHui 3"] }} }}\n' for n, g, r in ((9, 39500, 305), (10, 43000, 330)))
w += '    - { id: w10_boss, floor: 10, type: kill, name: "击败 3 次 10F 首领（星渊监守者）", mobs: [SG_T10_Boss_XingYuan], exclude: [Summoner, Xiao], amount: 3, reward: { gold: 50000, rank-exp: 400, items: ["SG_ShengXin 1"] } }\n'
i = t.index('# ---------- F 图鉴')
t = t[:i].rstrip('\n') + '\n' + w + '\n' + t[i:]
cx = ''
for n, f, g, r, es in [(9, FL[9], 18000, 270, [('SG_T9_JuXiong', '&b霜鬃巨熊', 480, 209, '霜魄 50%'), ('SG_T9_NvWu', '&3寒潮女巫', 440, 209, '霜魄 50%'), ('SG_T9_JY', '&b&l霜冠射手', 1500, 267, '圣光徽记 2~3')]),
                       (10, FL[10], 20000, 300, [('SG_T10_MoZhu', '&c陨铁魔猪', 600, 209, '星辉碎片 50%'), ('SG_T10_YouLing', '&d星火幽灵', 480, 209, '星辉碎片 50%'), ('SG_T10_JY', '&6&l陨星核', 1950, 267, '圣光徽记 2~3'),
                                                 ('SG_T10_Boss_XingYuan', '&5&l星渊监守者', 12000, 316, '圣光之心 ×2')])]:
    cx += f'    f{n}:\n      name: "{f["c"]}&l{n}F {f["name"]}"\n      reward: {{ gold: {g}, rank-exp: {r}, health: 1 }}\n      entries:\n' + ''.join(
        f'        {m}: {{ name: "{nm}", hp: {h}, damage: {dm}, drops: "{dr}" }}\n' for m, nm, h, dm, dr in es)
t = one(t, '    boss:\n      name: "&4&l首领"', cx + '    boss:\n      name: "&4&l首领"', '图鉴')
t = t.rstrip('\n') + '''

# ---------- 9F、10F 普攻伤害（减伤之前的数） ----------
# 用户 12-24 定：全套王者 + 保护四，小怪扣 8、精英 12、首领 16。hit 近战/箭/火球，magic 药水（不过护甲），sonic 音波
mob-damage:
  SG_T9_JuXiong: { hit: 209 }
  SG_T9_NvWu: { hit: 209, magic: 111 }
  SG_T9_JY: { hit: 267 }
  SG_T10_MoZhu: { hit: 209 }
  SG_T10_YouLing: { hit: 209 }
  SG_T10_JY: { hit: 267 }
  SG_T10_SuiHe: { hit: 209 }
  SG_T10_Boss_XingYuan: { hit: 316, sonic: 80 }
  SG_T10_Boss_XingWei: { hit: 209 }
'''
out[rel] = t
rel = 'SG-PvE/bosses.yml'
t, k = re.subn(r'(center: \[[\d.]+, )(\d+)(, )', lambda m: m[1] + my(m[2]) + m[3], read(rel))
if k != 7: die(f'bosses.yml 首领中心应有 7 处，实际 {k}')
boss = open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'boss10.yml'), encoding='utf-8').read()
i = t.index('  # ---------------- 9F 世界首领')
t = t[:i] + boss.rstrip('\n') + '\n\n' + t[i:].replace('9F 世界首领', '塔顶 世界首领', 1)
out[rel] = t.replace('#   summon  召小怪', '#   listen  听声辨位：warn 秒内动静最大的 count 人挨 damage（蹲下不动没动静，noise 是起步线）；全场安静则瘫痪 stun 秒\n#   gravity 引力：前 drag 秒把全场往身边拖，warn 秒时 radius 格内爆开\n#   summon  召小怪', 1)
# ---------- 「9 层」的介绍 ----------
for rel, a, b in [('DecentHolograms/holograms/dk_shuaguai.yml', '9 层 PvE', '10 层 PvE'), ('zMenu/inventories/caidan.yml', '&f9 层，越往上', '&f10 层，越往上'), ('SG-Hub/config.yml', '9 层怪一层比一层强', '10 层怪一层比一层强')]:
    out[rel] = one(read(rel), a, b, rel)
for rel, t in out.items():
    try: yaml.safe_load(t)
    except yaml.YAMLError as e: die(f'{rel} 解析失败 {e}')
# ---------- NPC：搬 8 层的电梯员、军需官，9F/10F 照 8F 的抄一份 ----------
rel = 'FancyNpcs/npcs.yml'
npc, k = [], 0
for b in re.split(r'(?m)^(?=  [0-9a-f]{8}-[0-9a-f-]{27}:\n)', read(rel)):
    nm = re.search(r'(?m)^    name: (sg_ta_\d|sg_dh_sg(?:_\d)?)$', b)
    if nm and '      world: shuaguai\n' in b:
        b = re.sub(r'(?m)^(      y: )([\d.]+)$', lambda m: m[1] + '%.1f' % float(my(m[2])), b, count=1); k += 1
        npc.append(b)
        if nm[1] in ('sg_ta_8', 'sg_dh_sg_8'):
            for n in (9, 10):
                c = b.replace('name: ' + nm[1], 'name: ' + nm[1][:-1] + str(n), 1).replace('<white>8F</white>', f'<white>{n}F</white>')
                c = c.replace('      y: %.1f' % FY(8), '      y: %.1f' % FY(n), 1)
                npc.append(re.sub(r'^  [0-9a-f-]{36}', '  ' + str(uuid.uuid5(uuid.NAMESPACE_DNS, 'sg-surv1-' + nm[1][:-1] + str(n))), c))
    else:
        npc.append(b)
if k != 16: die(f'NPC 应有 16 个，实际 {k}')
out[rel] = ''.join(npc)
OPT = {rel}
# ---------- 世界出生点 ----------
rel = 'Multiverse-Core/worlds.yml'
t = read(rel); i = t.index('minecraft:shuaguai:'); j = t.index('spawn-location:', i)
out[rel] = t[:j] + one(t[j:j + 200], 'y: 64.0', 'y: -63.0', '世界出生点') + t[j + 200:]
OPT.add(rel)
for rel in OPT: yaml.safe_load(out[rel])
print('改', sum(os.path.exists(os.path.join(BASE, r)) for r in out), '个，新增', sum(not os.path.exists(os.path.join(BASE, r)) for r in out), '个')


def sha(b):
    return hashlib.sha256(b).hexdigest()


if WRITE:
    MOVE = os.path.join(BASE, 'SG-PvE', 'move')
    if os.path.exists(MOVE): die(MOVE + ' 已经有了，先挪开')
    lines = []

    def put(how, old, rel, data):
        p = os.path.join(MOVE, 'files', rel); os.makedirs(os.path.dirname(p), exist_ok=True)
        open(p, 'wb').write(data); lines.append('\t'.join((how, old, sha(data), rel)))
    for rel, t in out.items():
        p = os.path.join(BASE, rel)
        if not os.path.exists(p): how, old = 'NEW', '-'
        elif '/Spawners/' in rel: how, old = 'SET', '*'  # MythicMobs 关服时会重写计时，内容不看
        else: how, old = 'OPT' if rel in OPT else 'SET', sha(open(p, 'rb').read())
        put(how, old, 'plugins/' + rel, t.encode('utf-8'))
    dim = 'zhucheng/dimensions/minecraft/shuaguai/'
    for r in ('r.-1.0.mca', 'r.0.0.mca'):  # 塔和场地都在这两块里；旧怪、旧箭跟着实体文件一起删
        put('SET', '*', dim + 'region/' + r, open(os.path.join(REGION, r), 'rb').read())
        lines.append('\t'.join(('DEL', '*', '-', dim + 'entities/' + r)))
        lines.append('\t'.join(('DEL', '*', '-', dim + 'poi/' + r)))
    open(os.path.join(MOVE, 'list.txt'), 'w', encoding='utf-8', newline='\n').write('\n'.join(lines) + '\n')
    print('写好', MOVE, len(lines), '项')
