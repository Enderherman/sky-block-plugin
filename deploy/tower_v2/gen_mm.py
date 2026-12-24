# -*- coding: utf-8 -*-
"""9F、10F 的 MythicMobs 文件（全是新文件，不碰线上已有的）。python3 gen_mm.py <MythicMobs 目录>"""
import os
import sys

OUT = sys.argv[1]
ROOM = {'N': (0, 274), 'S': (0, 326), 'W': (-26, 300), 'E': (26, 300)}
RN = {'N': '北', 'S': '南', 'W': '西', 'E': '东'}
BOSS_C = (34, 270)


def FY(n):
    return -63 + 24 * (n - 1)


def wf(p, s):
    p = os.path.join(OUT, p)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    open(p, 'w', encoding='utf-8', newline='\n').write(s)


def mob(mid, typ, disp, hp, dmg, opts, skills, drops, equip=(), extra=''):
    o = {'PreventOtherDrops': 'true', 'PreventSunburn': 'true', 'PreventRandomEquipment': 'true', **opts}
    s = f"{mid}:\n  Type: {typ}\n  Display: '{disp}'\n  Health: {hp}\n  Damage: {dmg}\n{extra}  Options:\n"
    s += ''.join(f'    {k}: {v}\n' for k, v in o.items())
    if equip: s += '  Equipment:\n' + ''.join(f'  - {e}\n' for e in equip)
    if skills: s += '  Skills:\n' + ''.join(f'  - {k}\n' for k in skills)
    return s + '  Drops:\n' + ''.join(f'  - {d}\n' for d in drops)


def marker(mid, disp, skills):
    return (f"{mid}:\n  Type: ARMOR_STAND\n  Display: '{disp}'\n  Health: 1\n  Options:\n    Invisible: true\n    Invincible: true\n"
            f"    Silent: true\n    NoGravity: true\n    Marker: true\n    PreventOtherDrops: true\n    Despawn: true\n  Skills:\n"
            + ''.join(f'  - {k}\n' for k in skills))


# 北极熊原版不主动打人，换成见人就打
AI = '''  AIGoalSelectors:
  - 0 clear
  - 1 float
  - 2 meleeattack
  - 3 randomstroll
  AITargetSelectors:
  - 0 clear
  - 1 players
'''
M = ['# 圣光之城 杀戮尖塔 9F、10F（deploy/tower_v2/gen_mm.py 生成）。普攻伤害看 SG-PvE/config.yml 的 mob-damage，这里的 Damage 只是占位。']
# ---- 小怪 ----
for r in 'NS':
    M.append(mob(f'SG_T9_JuXiong_{r}', 'POLAR_BEAR', '&b霜鬃巨熊', 480, 10, {'MovementSpeed': 0.28, 'FollowRange': 20, 'KnockbackResistance': 0.6},
                 ['skill{s=SG_T9_PuJi} @target ~onTimer:120'], ['SG_T_Drop_SG_T9_JuXiong'],
                 extra=AI))
    M.append(mob(f'SG_T10_MoZhu_{r}', 'ZOGLIN', '&c陨铁魔猪', 600, 10, {'MovementSpeed': 0.3, 'FollowRange': 20, 'KnockbackResistance': 0.6},
                 ['throw{velocity=4;velocityY=7} @target ~onAttack 0.35'], ['SG_T_Drop_SG_T10_MoZhu']))
for r in 'WE':
    M.append(mob(f'SG_T9_NvWu_{r}', 'WITCH', '&3寒潮女巫', 440, 10, {'MovementSpeed': 0.25, 'FollowRange': 20},
                 ['skill{s=SG_T9_BingWu} @target ~onTimer:160', 'skill{s=SG_T9_HuiFu} @self ~onTimer:140'], ['SG_T_Drop_SG_T9_NvWu']))
    M.append(mob(f'SG_T10_YouLing_{r}', 'GHAST', '&d星火幽灵', 480, 10, {'Scale': 0.35, 'FollowRange': 24},
                 ['particles{p=end_rod;amount=2;hS=0.4;vS=0.4} @self ~onTimer:20'], ['SG_T_Drop_SG_T10_YouLing']))
# ---- 精英 ----
ELITE = {9: ('SG_T9_JY', 'STRAY', '&b&l霜冠射手', 1500, {'Scale': 1.6, 'MovementSpeed': 0.26, 'FollowRange': 24},
             ['skill{s=SG_T9_BingLong} @target ~onTimer:200', 'arrowvolley{amount=5;spread=16;velocity=2.2;removeDelay=60} @target ~onTimer:130'],
             ['BOW HAND', 'DIAMOND_HELMET HEAD']),
         10: ('SG_T10_JY', 'MAGMA_CUBE', '&6&l陨星核', 1950, {'Size': 6, 'PreventSlimeSplit': 'true', 'FollowRange': 24},
              ['setvariable{var=caster.lie;value=0;type=INTEGER} @self ~onSpawn'] + [f'skill{{s=SG_T10_JY_LIE_{i}}} @self ~onDamaged' for i in (1, 2, 3)], [])}
for n, (mid, typ, disp, hp, opts, sk, eq) in ELITE.items():
    for r in 'NSWE':
        M.append(mob(f'{mid}_{r}', typ, disp, hp, 12, {**opts, 'AlwaysShowName': 'true', 'KnockbackResistance': 0.8}, sk + [
            f'message{{m="&6&l[杀戮尖塔 {n}F] {disp} &f出现在 &e{RN[r]}房&f！快去围剿！"}} @PlayersInWorld ~onSpawn',
            'sound{s=entity.evoker.prepare_summon;v=1;p=1} @PlayersInRadius{r=60} ~onSpawn',
            f'message{{m="&6&l[杀戮尖塔 {n}F] {disp} &f被 &a<trigger.name> &f击败了！"}} @PlayersInWorld ~onDeath'],
            [f'SG_T_Drop_{mid}'], eq))
    M.append(marker(f'{mid}_Summoner', '精英召唤器', [f'skill{{s={mid}_ZH}} @self ~onSpawn', 'remove{delay=20} @self ~onSpawn']))
M.append(mob('SG_T10_SuiHe', 'MAGMA_CUBE', '&6陨星碎核', 150, 10, {'Size': 2, 'PreventSlimeSplit': 'true', 'FollowRange': 24}, [], ['experience 10 1']))
M.append(marker('SG_T9_YJ_BingLong', '预警', ['skill{s=SG_T9_YJ_BingLong_S} @self ~onSpawn']))
# ---- 首领 ----
B = '&5&l星渊监守者'
M.append(mob('SG_T10_Boss_XingYuan', 'WARDEN', B, 12000, 30,
             {'AlwaysShowName': 'true', 'Despawn': 'false', 'KnockbackResistance': 1, 'MaxCombatDistance': 30, 'Scale': 1.25},
             ['setvariable{var=caster.wuren;value=0;type=INTEGER} @self ~onSpawn', 'skill{s=SG_Boss_WuRen} @self ~onTimer:20',
              f'message{{m="&4&l[杀戮尖塔 10F] {B} &f在 &410F 首领房&f苏醒了！它靠声音找人，蹲着不动就听不见！"}} @Server ~onSpawn',
              'sound{s=entity.wither.spawn;v=0.6;p=1} @PlayersInRadius{r=60} ~onSpawn', 'particles{p=end_rod;amount=4;hS=0.8;vS=1.2;y=1.5} @self ~onTimer:20',
              f'message{{m="&4&l[杀戮尖塔 10F] {B} &f被 &a<trigger.name> &f等人击败了！下一只 45 分钟内出现。"}} @Server ~onDeath'],
             ['SG_T_Drop_Boss10'], extra=f"  BossBar:\n    Enabled: true\n    Title: '{B}'\n    Range: 48\n    Color: PURPLE\n    Style: SEGMENTED_10\n"))
M.append(mob('SG_T10_Boss_XingWei', 'WITHER_SKELETON', '&d&l星渊侍卫', 600, 10, {'Glowing': 'true', 'FollowRange': 24, 'KnockbackResistance': 0.4},
             ['particles{p=end_rod;amount=3;hS=0.3;vS=0.6} @self ~onTimer:10'], ['experience 15 1'], ['NETHERITE_SWORD HAND']))
wf('Mobs/shengguang_ta910.yml', '\n'.join(M))

# ---------- 技能 ----------
S = ['# 杀戮尖塔 9F、10F 技能（gen_mm.py 生成）']
for n in (9, 10):
    mid = f'SG_T{n}_JY'
    S.append(f'''{mid}_ZH:
  Conditions:
  - mobsinradius{{types={','.join(f'{mid}_{r}' for r in 'NSWE')};amount=0;radius=60}} true
  Skills:
  - randomskill{{skills={','.join(f'{mid}_ZH_{r}' for r in 'NSWE')}}} @self''')
    for r, (x, z) in ROOM.items():
        S.append(f'{mid}_ZH_{r}:\n  Skills:\n  - summon{{type={mid}_{r};amount=1}} @Location{{c={x + 0.5},{FY(n)},{z + 0.5}}}')
S.append('''SG_T9_PuJi:
  TargetConditions:
  - distance{d=>4} true
  - distance{d=<14} true
  Skills:
  - sound{s=entity.polar_bear.warning;v=1.5;p=0.8} @self
  - delay 12
  - leap{velocity=90} @target
SG_T9_BingWu:
  Skills:
  - particles{p=snowflake;amount=60;hS=2;vS=0.5;speed=0.02} @target
  - potion{type=SLOWNESS;duration=60;level=1} @target
SG_T9_HuiFu:
  Skills:
  - heal{a=40} @MobsInRadius{r=8;types=SG_T9_NvWu_W,SG_T9_NvWu_E}
  - particles{p=heart;amount=3;hS=0.4;vS=0.4;y=2} @self
SG_T9_BingLong:
  Skills:
  - message{m="&b&l霜冠射手 &f在 &e<target.name> &f脚下结冰笼，快躲开！"} @PlayersInRadius{r=18}
  - summon{type=SG_T9_YJ_BingLong;amount=1} @target
SG_T9_YJ_BingLong_S:
  Skills:
  - particlering{p=snowflake;radius=2.5;points=25;amount=1;y=0.2;repeat=8;repeatInterval=5} @self
  - delay 40
  - particles{p=block;m=packed_ice;amount=80;hS=1.5;vS=1;y=1} @self
  - sound{s=block.glass.break;v=1.5;p=0.6} @self
  - percentdamage{p=0.2;ignorearmor=true;ignoreenchantments=true;damagecause=FREEZE;preventknockback=true} @PlayersInRadius{r=2.5}
  - potion{type=SLOWNESS;duration=60;level=5} @PlayersInRadius{r=2.5}
  - remove @self''')
for i, p in ((1, 75), (2, 50), (3, 25)):
    S.append(f'''SG_T10_JY_LIE_{i}:
  Conditions:
  - healthpercent{{p=<{p}%}} true
  - variableequals{{var=caster.lie;value={i - 1}}} true
  Skills:
  - setvariable{{var=caster.lie;value={i};type=INTEGER}} @self
  - sound{{s=entity.magma_cube.squish;v=2;p=0.5}} @self
  - particles{{p=lava;amount=40;hS=1;vS=1}} @self
  - summon{{type=SG_T10_SuiHe;amount=3;noise=3}} @self''')
wf('skills/shengguang_ta910.yml', '\n'.join(S) + '\n')

# ---------- 材料 ----------
IT = [('SG_ShuangPo', 'BLUE_ICE', '&b霜魄', ['&79F 霜寂圣堂的怪身上凝出的寒气。', '&e用来把王者装备升成圣光装备']),
      ('SG_XingHui', 'GLOWSTONE_DUST', '&d星辉碎片', ['&710F 星陨天台的怪身上掉下的星屑。', '&e用来把王者装备升成圣光装备']),
      ('SG_ShengHui', 'GOLD_NUGGET', '&e&l圣光徽记', ['&79F、10F 精英的徽记，还留着圣光的余温。', '&e用来把王者装备升成圣光装备']),
      ('SG_ShengXin', 'NETHER_STAR', '&6&l圣光之心', ['&7星渊监守者吞下的一颗圣光。', '&e用来把王者装备升成圣光装备'])]
wf('Items/shengguang_ta910.yml', '# 9F、10F 材料（gen_mm.py 生成）。先不能卖给系统。\n' + '\n'.join(
    f"{i}:\n  Id: {m}\n  Display: '{d}'\n  Lore:\n" + ''.join(f"  - '{x}'\n" for x in lo) + '  Enchantments:\n  - UNBREAKING:1\n  Hide:\n  - ENCHANTS\n' for i, m, d, lo in IT))

# ---------- 掉落（这里写无抢夺时的概率；生成后要再跑 looting.py，小怪才吃抢夺） ----------
wf('DropTables/shengguang_ta910.yml', '''# 9F、10F 掉落（gen_mm.py 生成）。概率固定，不吃抢夺。
SG_T_Drop_SG_T9_JuXiong:
  Drops:
  - SG_ShuangPo 1 0.5
  - SG_ShengHui 1 0.05
  - experience 25 1

SG_T_Drop_SG_T9_NvWu:
  Drops:
  - SG_ShuangPo 1 0.5
  - SG_ShengHui 1 0.05
  - experience 25 1

SG_T_Drop_SG_T9_JY:
  Drops:
  - SG_ShengHui 2-3 1
  - SG_ShuangPo 3-5 1
  - experience 150 1

SG_T_Drop_SG_T10_MoZhu:
  Drops:
  - SG_XingHui 1 0.5
  - SG_ShengHui 1 0.05
  - experience 30 1

SG_T_Drop_SG_T10_YouLing:
  Drops:
  - SG_XingHui 1 0.5
  - SG_ShengHui 1 0.05
  - experience 30 1

SG_T_Drop_SG_T10_JY:
  Drops:
  - SG_ShengHui 2-3 1
  - SG_XingHui 3-5 1
  - experience 180 1

SG_T_Drop_Boss10:
  Drops:
  - SG_ShengXin 2 1
  - SG_ShengHui 4 1
  - DIAMOND 3-5 1
  - experience 1200 1
''')

# ---------- 刷怪点 ----------
KEYS = '''  Radius: {rad}
  RadiusY: 0
  UseTimer: true
  MaxMobs: 1
  MobLevel: 1
  MobsPerSpawn: 1
  Cooldown: {cd}
  Warmup: 0
  CheckForPlayers: true
  ActivationRange: {ar}
  LeashRange: -1
  HealOnLeash: false
  ResetThreatOnLeash: false
  ShowFlames: false
  Breakable: false
  Chance: 1
  RandomRotation: true
  UseWorldScaling: false
  Conditions: []
  CooldownTimer: 0
  WarmupTimer: 0
  ActiveMobs: 0
'''


def sp(name, m, n, x, z, rad, cd, ar):
    wf(f'Spawners/{name}.yml', f'# gen_mm.py 生成\n{name}:\n  MobName: {m}\n  World: shuaguai\n  SpawnerGroup: sg_t{n}\n  X: {x}\n  Y: {FY(n)}\n  Z: {z}\n'
       + KEYS.format(rad=rad, cd=cd, ar=ar))


for n, ns, we in ((9, 'SG_T9_JuXiong', 'SG_T9_NvWu'), (10, 'SG_T10_MoZhu', 'SG_T10_YouLing')):
    for r, (x, z) in ROOM.items():
        for i, (a, b) in enumerate([(-5, -5), (5, -5), (-5, 5), (5, 5)], 1):
            sp(f'sg_t{n}{r.lower()}{i}', (ns if r in 'NS' else we) + '_' + r, n, x + a, z + b, 2, 20, 22)
    sp(f'sg_t{n}_jy', f'SG_T{n}_JY_Summoner', n, 0, 300, 0, 240, 45)
sp('sg_t10_boss', 'SG_T10_Boss_XingYuan', 10, *BOSS_C, 0, 2700, 40)
print('写好', OUT)
