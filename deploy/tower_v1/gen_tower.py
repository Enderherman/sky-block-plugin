# -*- coding: utf-8 -*-
"""分层刷怪塔 v1 生成器（设计/分层刷怪塔-方案-v2.md，2026-12-05 用户定稿）。
python3 gen_tower.py <输出目录>
输出：
  plugins/MythicMobs/{Mobs,skills,DropTables,Items}/shengguang_ta.yml、Spawners/sg_t*.yml
  plugins/DecentHolograms/holograms/shuaguai_ta*.yml
  plugins/zMenu/inventories/ta.yml
  sgrpg_mob_rewards.yml / sgrpg_zones.yml（apply_tower.py 并进 SG-RPG/config.yml）
  搭建命令-刷怪塔.txt（开服后控制台/RCON 逐条执行：建塔 + NPC）
"""
import os, sys

OUT = sys.argv[1]
W = 'shuaguai'
CX, CZ = 0, 300
def FY(n): return 64 + 24 * (n - 1)

# 房间中心（x, z）与外框
ROOM_C = {'N': (0, 274), 'S': (0, 326), 'W': (-26, 300), 'E': (26, 300)}
ROOM_BOX = {'N': (-13, 261, 13, 287), 'S': (-13, 313, 13, 339), 'W': (-39, 287, -13, 313), 'E': (13, 287, 39, 313)}
HALL_BOX = (-9, 291, 9, 309)
BOSS_C = (34, 270)
BOSS_BOX = (19, 255, 49, 285)
ROOM_NAME = {'N': '北', 'S': '南', 'W': '西', 'E': '东'}
PULL_ROOM, PULL_BOSS = 17, 21

# 武器给伤害加的值（最终伤害 = MM Damage + 武器加成）
WEAP = {'STONE_SWORD': 4, 'IRON_SWORD': 5, 'DIAMOND_SWORD': 6, 'NETHERITE_SWORD': 7, 'GOLDEN_AXE': 6, 'IRON_AXE': 8, 'IRON_SPEAR': 3, 'NETHERITE_SPEAR': 5, 'NETHERITE_AXE': 10, 'GOLDEN_SWORD': 4}

RANKS = {2: '上等兵', 3: '下士', 4: '中士', 5: '上士', 6: '少尉', 8: '上尉', 9: '少校'}

# 战利品显示名
ITEM_NAME = {'SG_YaChi': '僵尸獠牙', 'SG_GuPian': '风化骨片', 'SG_XianNang': '毒蛛腺囊', 'SG_HuoYaoHe': '不稳定火药核',
             'SG_HuiJi': '精英徽记', 'SG_WangGuan': '尸王王冠碎片', 'SG_CanRen': '暗影残刃', 'SG_YuJin': '熔火余烬',
             'SG_YaoZha': '瘟疫药渣', 'SG_HuiZhang': '掠夺者徽章', 'SG_HuiJi_JJ': '进阶徽记', 'SG_ShenYuanHe': '深渊之核',
             'SG_WangZheJingHua': '王者精华'}

# 普通怪：id, 实体, 显示名, 血, 最终伤害, 武器, 其他装备, 额外选项, 额外技能, 掉落(见 drops 说明), 经验
# drops: ('loot', 物品, 每次个数) 吃抢夺 40/55/70/80%；('pick', 组名, 每次个数) 吃抢夺、从一组里随机一种；('fix', 物品, 个数, 概率)
F = {}
F[1] = dict(name='荒芜墓园', color='&2', gear='裸装、石剑', theme=('mossy_stone_bricks', 'podzol', 'shroomlight'), gate=None,
    rooms={'N': 'A', 'S': 'A', 'W': 'B', 'E': 'B'},
    mobs={'A': ('SG_T1_JiangShi', 'ZOMBIE', '&2游荡僵尸', 20, 3, None, [], {'PreventRandomEquipment': 'true'}, [], [('loot', 'SG_YaChi', 1), ('fix', 'ROTTEN_FLESH', 1, 0.5)], 5),
          'B': ('SG_T1_ZhiZhu', 'SPIDER', '&8洞穴毒蛛', 20, 3, None, [], {}, [], [('loot', 'SG_XianNang', 1), ('fix', 'STRING', 1, 0.5)], 5)},
    elite=('SG_T1_JY', 'ZOMBIE', '&6&l墓园守墓人', 80, 7, 'IRON_SWORD', ['IRON_HELMET HEAD', 'IRON_CHESTPLATE CHEST'], {'PreventRandomEquipment': 'true'}, [],
           [('fix', 'SG_HuiJi', 1, 0.6), ('fix', 'IRON_INGOT', '1-2', 0.3)], 20),
    reward=(1, 5), ereward=(8, 80), maxmobs=2, cd=15)
F[2] = dict(name='枯骨回廊', color='&f', gear='铁甲铁剑', theme=('bone_block', 'packed_mud', 'glowstone'), gate=(2, 3),
    rooms={'N': 'A', 'S': 'A', 'W': 'B', 'E': 'B'},
    mobs={'A': ('SG_T2_KuLou', 'SKELETON', '&7枯骨射手', 28, 5, None, ['BOW HAND'], {}, [], [('loot', 'SG_GuPian', 1), ('fix', 'BONE', 1, 0.5), ('fix', 'ARROW', '1-2', 0.5)], 6),
          'B': ('SG_T2_KuLiPa', 'CREEPER', '&a躁动苦力怕', 28, 0, None, [], {}, [], [('loot', 'SG_HuoYaoHe', 1), ('fix', 'GUNPOWDER', 1, 0.5)], 6)},
    elite=('SG_T2_JY', 'WITHER_SKELETON', '&6&l骸骨队长', 110, 9, 'IRON_SWORD', ['CHAINMAIL_HELMET HEAD'], {'PreventRandomEquipment': 'true'}, [],
           [('fix', 'SG_HuiJi', 1, 1), ('fix', 'IRON_INGOT', '1-2', 0.3)], 25),
    reward=(1, 6), ereward=(10, 100), maxmobs=2, cd=15)
F[3] = dict(name='毒蛛巢穴', color='&5', gear='铁/钻石 + 猎魔散件', theme=('mossy_cobblestone', 'moss_block', 'ochre_froglight'), gate=(3, 6),
    rooms={'N': 'A', 'S': 'B', 'W': 'C', 'E': 'C'},
    mobs={'A': ('SG_T3_ShiKe', 'HUSK', '&6尸壳', 38, 6, None, [], {'PreventRandomEquipment': 'true'}, [], [('loot', 'SG_YaChi', 2)], 8),
          'B': ('SG_T3_DuZhu', 'CAVE_SPIDER', '&5剧毒蛛群', 38, 6, None, [], {}, [], [('loot', 'SG_XianNang', 2)], 8),
          'C': ('SG_T3_SheShou', 'STRAY', '&b毒蛛射手', 38, 6, None, ['SG_T_Gong_1 HAND'], {}, [], [('loot', 'SG_GuPian', 2)], 8)},
    elite=('SG_T3_JY', 'SPIDER', '&6&l毒巢女王', 150, 11, None, [], {'MovementSpeed': '0.33'}, ['potion{type=POISON;duration=60;level=0} @target ~onAttack 0.5'],
           [('fix', 'SG_HuiJi', 2, 1), ('fix', 'SG_HuiJi_JJ', 1, 0.1)], 30),
    reward=(2, 8), ereward=(15, 130), maxmobs=2, cd=15)
F[4] = dict(name='熔火炼狱', color='&6', gear='猎魔全套', theme=('nether_bricks', 'netherrack', 'glowstone'), gate=(4, 10),
    rooms={'N': 'A', 'S': 'A', 'W': 'B', 'E': 'B'},
    mobs={'A': ('SG_T4_RongHuo', 'BLAZE', '&6熔火术士', 52, 8, None, [], {}, ['velocity{m=add;x=0;y=-0.3;z=0} @self ~onTimer:2'], [('loot', 'SG_YuJin', 1)], 10),
          'B': ('SG_T4_LueDuo', 'VINDICATOR', '&7地窟掠夺者', 52, 8, 'GOLDEN_AXE', [], {'MovementSpeed': '0.35'}, [], [('loot', 'SG_HuiZhang', 1), ('fix', 'EMERALD', 1, 0.1)], 10)},
    elite=('SG_T4_JY', 'WITHER_SKELETON', '&6&l炼狱刽子手', 210, 13, 'NETHERITE_SWORD', ['NETHERITE_HELMET HEAD'], {}, ['ignite{ticks=60} @target ~onAttack 0.4'],
           [('fix', 'SG_HuiJi_JJ', 1, 1), ('fix', 'IRON_INGOT', '2-3', 0.4)], 40),
    reward=(3, 10), ereward=(20, 160), maxmobs=1, cd=20)
F[5] = dict(name='暗影圣所', color='&8', gear='猎魔全套 + 暗影散件', theme=('polished_blackstone_bricks', 'polished_blackstone', 'verdant_froglight'), gate=(5, 15),
    rooms={'N': 'A', 'S': 'A', 'W': 'B', 'E': 'B'},
    mobs={'A': ('SG_T5_AnYing', 'CREAKING', '&8苍白窥伺者', 80, 12, None, [], {'PreventRandomEquipment': 'true'},
                ['teleport @trigger ~onDamaged 0.2'], [('loot', 'SG_CanRen', 1), ('fix', 'SG_HuiJi_JJ', 1, 0.03)], 12),
          'B': ('SG_T5_WenYi', 'BOGGED', '&2腐沼弓手', 70, 0, None, ['SG_T_Gong_2 HAND'], {'PreventRandomEquipment': 'true'},
                ['skill{s=SG_T5_FuZhao} @self ~onTimer:160'], [('loot', 'SG_YaoZha', 1), ('fix', 'SG_HuiJi_JJ', 1, 0.03)], 12)},
    elite=('SG_T5_JY', 'EVOKER', '&d&l暗影大主教', 300, 0, None, [], {},
           ['setvariable{var=caster.eg;value=0;type=INTEGER} @self ~onSpawn', 'skill{s=SG_T5_JY_EGui} @self ~onDamaged'],
           [('fix', 'SG_HuiJi_JJ', 2, 1), ('fix', 'SG_ShenYuanHe', 1, 0.1)], 50),
    reward=(3, 12), ereward=(30, 200), maxmobs=1, cd=20)
F[6] = dict(name='深渊回廊', color='&5', gear='暗影全套', theme=('deepslate_tiles', 'sculk', 'pearlescent_froglight'), gate=(6, 20),
    rooms={'N': 'A', 'S': 'A', 'W': 'B', 'E': 'B'},
    mobs={'A': ('SG_T6_YingWei', 'HUSK', '&5深渊矛兵', 100, 12, 'IRON_SPEAR', [], {'PreventRandomEquipment': 'true'},
                ['skill{s=SG_T6_TiaoPi} @target ~onTimer:200'], [('pick', 'CR_HZ', 2), ('fix', 'SG_HuiJi_JJ', 1, 0.04)], 15),
          'B': ('SG_T6_ShuShi', 'PARCHED', '&6焦骸射手', 95, 0, None, ['SG_T_Gong_2 HAND'], {'PreventRandomEquipment': 'true'},
                ['potion{type=WITHER;duration=60;level=0} @PlayersInRadius{r=5} ~onTimer:120'], [('pick', 'YJ_YZ', 2), ('fix', 'SG_HuiJi_JJ', 1, 0.04)], 15)},
    elite=('SG_T6_JY', 'HUSK', '&d&l深渊骑兵长', 250, 20, 'NETHERITE_SPEAR', ['NETHERITE_HELMET HEAD'], {'PreventRandomEquipment': 'true', '_mount': 'SG_T6_JY_LT'},
           ['skill{s=SG_T6_JY_ChongFeng} @target ~onTimer:240'],
           [('fix', 'SG_HuiJi_JJ', 3, 1), ('fix', 'SG_ShenYuanHe', 1, 0.2)], 60),
    reward=(4, 15), ereward=(40, 250), maxmobs=1, cd=20)
F[7] = dict(name='虚空裂隙', color='&d', gear='暗影全套 + 王者散件', theme=('purpur_block', 'end_stone_bricks', 'sea_lantern'), gate=(8, 25),
    rooms={'N': 'A', 'S': 'A', 'W': 'B', 'E': 'B'},
    mobs={'A': ('SG_T7_XingZhe', 'IRON_GOLEM', '&d裂隙铁傀儡', 120, 14, None, [], {'MovementSpeed': '0.28', 'KnockbackResistance': '0.8', 'FollowRange': '24',
           '_AIGoalSelectors': ['0 clear', '1 meleeattack', '2 randomstroll'], '_AITargetSelectors': ['0 clear', '1 players']},
                ['skill{s=SG_T7_ZhenDi} @self ~onTimer:160'], [('pick', 'ANY4', 3), ('fix', 'SG_HuiJi_JJ', 1, 0.06)], 18),
          'B': ('SG_T7_LieXi', 'BREEZE', '&b裂隙魔', 130, 0, None, [], {},
                ['skill{s=SG_T7_LieXiZhiRen} @target ~onTimer:100'], [('fix', 'SG_HuiJi_JJ', 1, 0.15)], 18)},
    elite=('SG_T7_JY', 'BREEZE', '&d&l风暴之眼', 600, 0, None, [], {'Scale': '2.5', 'KnockbackResistance': '1'},
           ['skill{s=SG_T7_JY_LongJuan} @self ~onTimer:200', 'skill{s=SG_T7_JY_ZhaoHuan} @self ~onTimer:400',
            'skill{s=SG_T7_JY_KuangFeng} @target ~onTimer:40'],
           [('fix', 'SG_HuiJi_JJ', 3, 1), ('fix', 'SG_ShenYuanHe', 1, 0.5)], 70),
    reward=(5, 18), ereward=(50, 300), maxmobs=1, cd=20)
F[8] = dict(name='王者之座', color='&6', gear='王者全套', theme=('quartz_bricks', 'smooth_quartz', 'glowstone'), gate=(9, 30),
    rooms={'N': 'A', 'S': 'A', 'W': 'B', 'E': 'B'},
    mobs={'A': ('SG_T8_WeiShi', 'PIGLIN_BRUTE', '&6王座斧卫', 175, 18, 'GOLDEN_AXE', ['GOLDEN_HELMET HEAD', 'GOLDEN_CHESTPLATE CHEST'],
                {'PreventRandomEquipment': 'true', 'PreventConversion': 'true', 'PreventTransformation': 'true'},
                ['skill{s=SG_T8_ZhongPi} @self ~onTimer:160'], [('fix', 'SG_ShenYuanHe', 1, 0.08), ('fix', 'SG_HuiJi_JJ', 1, 0.08)], 22),
          'B': ('SG_T8_FaShi', 'PILLAGER', '&9王庭弩手', 175, 0, None, ['SG_T_Nu_8 HAND'],
                {'PreventRandomEquipment': 'true'},
                ['arrowvolley{amount=7;spread=20;velocity=2.2;removeDelay=60} @target ~onTimer:140', 'potion{type=SLOWNESS;duration=40;level=0} @target ~onAttack 0.5'],
                [('fix', 'SG_HuiJi_JJ', 1, 0.25)], 22)},
    elite=('SG_T8_JY', 'ZOMBIE', '&6&l王座骑士长', 700, 32, 'NETHERITE_SPEAR',
           ['NETHERITE_HELMET HEAD', 'NETHERITE_CHESTPLATE CHEST', 'NETHERITE_LEGGINGS LEGS', 'NETHERITE_BOOTS FEET'],
           {'KnockbackResistance': '0.8', 'PreventRandomEquipment': 'true', 'PreventSunburn': 'true', 'PreventConversion': 'true', '_mount': 'SG_T8_JY_MA'},
           ['skill{s=SG_T6_JY_ChongFeng} @target ~onTimer:200', 'setvariable{var=caster.dun;value=0;type=INTEGER} @self ~onSpawn',
            'skill{s=SG_T8_JY_JuDun} @self ~onTimer:300', 'skill{s=SG_T8_JY_FanTan;sync=true} @trigger ~onDamaged'],
           [('fix', 'SG_ShenYuanHe', 1, 1), ('fix', 'SG_HuiJi_JJ', 2, 1)], 80),
    reward=(6, 22), ereward=(60, 400), maxmobs=1, cd=20)

PICKS = {'CR_HZ': ['SG_CanRen', 'SG_HuiZhang'], 'YJ_YZ': ['SG_YuJin', 'SG_YaoZha'], 'ANY4': ['SG_CanRen', 'SG_YuJin', 'SG_YaoZha', 'SG_HuiZhang']}
LOOT_P = [0.4, 0.55, 0.7, 0.8]
LOOT_COND = ['hasenchantment{e=LOOTING} false', 'hasenchantment{e=LOOTING;l=1to1} true', 'hasenchantment{e=LOOTING;l=2to2} true', 'hasenchantment{e=LOOTING;l=>2} true']

# 首领：层 -> (刷怪点刷的怪, 冷却秒, 显示名(提示用), 血, 描述)
BOSS = {2: ('SG_T2_Boss_Summoner', 600, '轮换首领', 0, '尸王/君主/母巢 三选一'),
        4: ('SG_T4_Boss_RongYu', 900, '熔狱之主', 3000, ''),
        6: ('SG_T6_Boss_ShenYuan', 900, '深渊领主', 4000, ''),
        8: ('SG_T8_Boss_WangZuo', 1800, '王座之主', 6000, '')}

# ---------------- 逐房间配置（rooms.yml，可选；没写的项用上面的层默认值） ----------------
# floors: {n: {N/S/W/E: {hp, damage, cooldown, per-spawn, max}, elite: {hp, damage, check, max}, boss: {cooldown, <首领ID>: {hp, damage}}}}
import yaml as _yaml
_RP = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'rooms.yml')
ROOMS_YML = (_yaml.safe_load(open(_RP, encoding='utf-8')) or {}).get('floors', {}) if os.path.exists(_RP) else {}
def _ov(n, key):
    return (ROOMS_YML.get(n) or ROOMS_YML.get(str(n)) or {}).get(key) or {}
def room_cfg(n, r):
    f = F[n]; m = f['mobs'][f['rooms'][r]]
    d = {'hp': m[3], 'damage': m[4], 'cooldown': f['cd'], 'per-spawn': 1, 'max': 4 * f['maxmobs']}
    d.update(_ov(n, r)); return d
def elite_cfg(n):
    e = F[n]['elite']; d = {'hp': e[3], 'damage': e[4], 'check': 300, 'max': 1}
    d.update(_ov(n, 'elite')); return d
def boss_cfg(n, mid, hp, dmg):
    d = {'hp': hp, 'damage': dmg}; d.update(_ov(n, 'boss').get(mid) or {}); return d
def boss_cd(n):
    return _ov(n, 'boss').get('cooldown', BOSS[n][1])
def split_max(total):
    """房间同时最多 total 只，分给 4 个刷怪点；分到 0 的点不刷（Chance 0）。"""
    return [total // 4 + (1 if i < total % 4 else 0) for i in range(4)]

def bhd(n, mid, hp, dmg):
    c = boss_cfg(n, mid, hp, dmg); return c['hp'], c['damage']

def q(s): return "'" + s.replace("'", "''") + "'"
def strip(s):
    import re
    return re.sub(r'&[0-9a-fk-or]', '', s)

def wfile(rel, text):
    p = os.path.join(OUT, rel); os.makedirs(os.path.dirname(p), exist_ok=True)
    open(p, 'w', encoding='utf-8', newline='\n').write(text)

def hf_name(n, r): return f'SG_T{n}_HF_{r}'

# ---------------- Mobs ----------------
mobs = ['# 圣光之城 分层刷怪塔（shuaguai 世界，塔心 0,300，1F y64，每层 +24）。gen_tower.py 生成，改数值改生成器再生成。',
        '# 最终伤害（无甲） = Damage + 武器加成（石剑+4 铁剑+5 下界合金剑+7 金斧+6）。远程怪的 Damage 不影响箭。', '']
def mob_block(mid, typ, disp, hp, dmg, weap, equip, opts, skills, droptable, pull, extra_opts=None, header=None):
    L = []
    if header: L.append(header)
    L += [f'{mid}:', f'  Type: {typ}', f'  Display: {q(disp)}', f'  Health: {hp}']
    if dmg:
        L.append(f'  Damage: {max(1, dmg - WEAP.get(weap, 0)) if weap else dmg}')
    L += ['  Options:', '    PreventOtherDrops: true', '    PreventSunburn: true']
    o = dict(opts); o.update(extra_opts or {})
    top = {k[1:]: o.pop(k) for k in [k for k in o if k.startswith('_')]}
    for k, v in o.items(): L.append(f'    {k}: {v}')
    for k, v in top.items():
        if isinstance(v, list): L.append(f'  {k}:'); L += [f'  - {x}' for x in v]
        else: L.append(f'  {k}: {v}')
    eq = ([f'{weap} HAND'] if weap else []) + list(equip)
    if eq:
        L.append('  Equipment:'); L += [f'  - {e}' for e in eq]
    L.append('  Skills:')
    if pull: L.append(f'  - skill{{s={pull}}} @self ~onTimer:20')
    L += [f'  - {s}' for s in skills]
    if droptable:
        L += ['  Drops:', f'  - {droptable}']
    return '\n'.join(L) + '\n'

rewards = []  # (mid, name, rank, fxp, broadcast)
for n in range(1, 9):
    f = F[n]; c = f['color']
    mobs.append(f'# ==================== {n}F {f["name"]} ====================')
    # 普通怪：每种怪每个房间一个变体（拉回点不同）
    for key, m in f['mobs'].items():
        mid, typ, disp, hp, dmg, weap, equip, opts, skills, drops, xp = m
        rewards.append((mid, strip(disp), f['reward'][0], f['reward'][1], False, 'room'))
        for r, k in f['rooms'].items():
            if k != key: continue
            rc = room_cfg(n, r)
            mobs.append(mob_block(f'{mid}_{r}', typ, disp, rc['hp'], rc['damage'], weap, equip, opts, skills, f'SG_T_Drop_{mid}', hf_name(n, r)))
    # 精英：4 个房间变体 + 召唤器
    mid, typ, disp, hp, dmg, weap, equip, opts, skills, drops, xp = f['elite']
    rewards.append((mid, strip(disp), f['ereward'][0], f['ereward'][1], False, 'room'))
    for r in 'NSWE':
        sk = list(skills) + [
            f'message{{m="&6&l[刷怪塔 {n}F] {disp} &f出现在 &e{ROOM_NAME[r]}房&f！快去围剿！"}} @PlayersInWorld ~onSpawn',
            'sound{s=entity.evoker.prepare_summon;v=1;p=1} @PlayersInRadius{r=60} ~onSpawn',
            f'message{{m="&6&l[刷怪塔 {n}F] {disp} &f被 &a<trigger.name> &f击败了！"}} @PlayersInWorld ~onDeath']
        ec = elite_cfg(n)
        eo = dict(opts)
        if '_mount' in eo: eo['_Mount'] = f"{eo.pop('_mount')}_{r}"
        mobs.append(mob_block(f'{mid}_{r}', typ, disp, ec['hp'], ec['damage'], weap, equip, eo, sk, f'SG_T_Drop_{mid}', hf_name(n, r),
                              {'AlwaysShowName': 'true', 'KnockbackResistance': opts.get('KnockbackResistance', '0.5')}))
        if n == 8:
            mobs.append(mob_block(f'SG_T8_JY_MA_{r}', 'ZOMBIE_HORSE', '&6王座战马', 250, 0, None, [], {'PreventRandomEquipment': 'true', 'KnockbackResistance': '0.6', 'MovementSpeed': '0.3'},
                                  ['summon{type=SG_T8_Boss_ShiWei;amount=2;noise=2} @self ~onDeath', 'potion{type=SPEED;duration=12000;level=0} @Passenger ~onDeath'],
                                  None, hf_name(n, r)).rstrip('\n') + '\n  Drops:\n  - experience 10 1\n')
        if n == 6:
            mobs.append(mob_block(f'SG_T6_JY_LT_{r}', 'CAMEL_HUSK', '&5深渊骆驼', 200, 0, None, [], {'PreventRandomEquipment': 'true', 'KnockbackResistance': '0.5'},
                                  ['potion{type=SPEED;duration=12000;level=1} @Passenger ~onDeath'], None, hf_name(n, r)).rstrip('\n') + '\n  Drops:\n  - experience 10 1\n')
    mobs.append(f'''SG_T{n}_JY_Summoner:
  Type: ARMOR_STAND
  Display: '精英召唤器'
  Health: 1
  Options:
    Invisible: true
    Invincible: true
    Silent: true
    NoGravity: true
    Marker: true
    PreventOtherDrops: true
  Skills:
  - skill{{s=SG_T{n}_JY_ZH}} @self ~onSpawn
  - remove{{delay=20}} @self ~onSpawn
''')

# ---- 首领 ----
def boss_common(n, disp, color_bar, hp, dmg, weap, equip, typ, extra_skills, droptable, spawn_msg, kill_msg, opts=None):
    o = {'AlwaysShowName': 'true', 'PreventRandomEquipment': 'true', 'KnockbackResistance': '0.8', 'MaxCombatDistance': '30', 'Despawn': 'false'}
    o.update(opts or {})
    L = [f'  Type: {typ}', f'  Display: {q(disp)}', f'  Health: {hp}', f'  Damage: {dmg - WEAP.get(weap, 0) if weap else dmg}',
         '  BossBar:', '    Enabled: true', f'    Title: {q(disp)}', '    Range: 48', f'    Color: {color_bar}', '    Style: SOLID',
         '  Options:', '    PreventOtherDrops: true', '    PreventSunburn: true'] + [f'    {k}: {v}' for k, v in o.items()]
    eq = ([f'{weap} HAND'] if weap else []) + equip
    if eq: L += ['  Equipment:'] + [f'  - {e}' for e in eq]
    L += ['  Skills:', '  - setvariable{var=caster.wuren;value=0;type=INTEGER} @self ~onSpawn', '  - skill{s=SG_Boss_WuRen} @self ~onTimer:20',
          f'  - skill{{s={hf_name(n, "B")}}} @self ~onTimer:20',
          f'  - message{{m="{spawn_msg}"}} @Server ~onSpawn', '  - sound{s=entity.wither.spawn;v=0.6;p=1} @PlayersInRadius{r=60} ~onSpawn']
    L += [f'  - {s}' for s in extra_skills]
    L += [f'  - message{{m="{kill_msg}"}} @Server ~onDeath', '  Drops:', f'  - {droptable}']
    return '\n'.join(L) + '\n'

def minion(mid, typ, disp, hp, dmg, weap, equip, n, xp, extra=None):
    return mob_block(mid, typ, disp, hp, dmg, weap, equip, {'PreventRandomEquipment': 'true'}, extra or [], None, hf_name(n, 'B')).rstrip('\n') + f'\n  Drops:\n  - experience {xp} 1\n'

mobs.append('# ==================== 首领 ====================')
mobs.append('# 2F 轮换首领：首领房刷怪点刷出看不见的召唤器，房里没有首领时三选一召唤（同旧新手区，数值同旧版）')
mobs.append('''SG_T2_Boss_Summoner:
  Type: ARMOR_STAND
  Display: '首领召唤器'
  Health: 1
  Options:
    Invisible: true
    Invincible: true
    Silent: true
    NoGravity: true
    Marker: true
    PreventOtherDrops: true
  Skills:
  - skill{s=SG_T2_Boss_LunHuan} @self ~onSpawn
  - remove{delay=20} @self ~onSpawn
''')
def bmsg(n, name): return (f'&4&l[刷怪塔 {n}F] &c{name} &f在 &4{n}F 首领房&f苏醒了！从菜单进刷怪塔挑战它！',
                           f'&4&l[刷怪塔 {n}F] &c{name} &f被 &a<trigger.name> &f等人击败了！')
s, k = bmsg(2, '腐化尸王')
mobs.append('SG_T2_Boss_ShiWang:\n' + boss_common(2, '&4&l腐化尸王', 'RED', *bhd(2, 'SG_T2_Boss_ShiWang', 2000, 25), 'NETHERITE_SWORD', ['GOLDEN_HELMET HEAD'], 'ZOMBIE',
    ['skill{s=SG_T2_ShiWang_ZhaoHuan} @self ~onDamaged 0.08', 'throw{velocity=12;velocityY=4} @target ~onAttack 0.25'], 'SG_Drop_Boss', s, k + '下一只 10 分钟内出现。',
    {'MovementSpeed': '0.27'}))
s, k = bmsg(2, '骸骨君主')
mobs.append('SG_T2_Boss_JunZhu:\n' + boss_common(2, '&4&l骸骨君主', 'WHITE', *bhd(2, 'SG_T2_Boss_JunZhu', 1000, 10), None, ['BOW HAND', 'NETHERITE_HELMET HEAD'], 'SKELETON',
    ['skill{s=SG_JunZhu_JianYu} @target ~onTimer:160', 'skill{s=SG_T2_JunZhu_ZhaoHuan} @self ~onDamaged 0.08'], 'SG_Drop_Boss', s, k + '下一只 10 分钟内出现。',
    {'KnockbackResistance': '0.6', 'MovementSpeed': '0.27'}))
s, k = bmsg(2, '剧毒母巢')
mobs.append('SG_T2_Boss_MuChao:\n' + boss_common(2, '&4&l剧毒母巢', 'GREEN', *bhd(2, 'SG_T2_Boss_MuChao', 1500, 8), None, [], 'SPIDER',
    ['potion{type=POISON;duration=60;level=0} @target ~onAttack 0.5', 'skill{s=SG_MuChao_DuWu} @self ~onTimer:200', 'skill{s=SG_T2_MuChao_FuHua} @self ~onDamaged 0.08'],
    'SG_Drop_Boss', s, k + '下一只 10 分钟内出现。', {'KnockbackResistance': '0.4', 'MovementSpeed': '0.33'}))
mobs.append(minion('SG_T2_Boss_XiaoGuai', 'ZOMBIE', '&c尸王仆从', 20, 4, None, [], 2, 3))
mobs.append(minion('SG_T2_Boss_XiaoGu', 'SKELETON', '&c君主侍从', 20, 3, None, ['BOW HAND'], 2, 3))
mobs.append(minion('SG_T2_Boss_XiaoZhu', 'CAVE_SPIDER', '&c母巢幼蛛', 12, 2, None, [], 2, 2))

s, k = bmsg(4, '熔狱之主')
mobs.append('# 4F 熔狱之主：大招和火灵护盾在 SG-PvE bosses.yml\nSG_T4_Boss_RongYu:\n' + boss_common(4, '&6&l熔狱之主', 'RED', *bhd(4, 'SG_T4_Boss_RongYu', 3000, 14), 'NETHERITE_SWORD',
    ['NETHERITE_HELMET HEAD', 'NETHERITE_CHESTPLATE CHEST'], 'WITHER_SKELETON',
    ['ignite{ticks=80} @target ~onAttack 0.5', 'throw{velocity=10;velocityY=3} @target ~onAttack 0.2'], 'SG_T_Drop_Boss4', s, k + '下一只 15 分钟内出现。', {'KnockbackResistance': '1'}))
mobs.append(minion('SG_T4_Boss_HuoLing', 'BLAZE', '&6熔狱火灵', 60, 6, None, [], 4, 5, ['particles{p=flame;amount=8;hS=0.3;vS=0.5} @self ~onTimer:10']).replace('  Options:\n', '  Options:\n    NoAI: true\n    Glowing: true\n    AlwaysShowName: true\n', 1))

s, k = bmsg(6, '深渊领主')
mobs.append('# 6F 深渊领主（监守者）：大招、回响之种、阶段都在 SG-PvE bosses.yml\nSG_T6_Boss_ShenYuan:\n' + boss_common(6, '&5&l深渊领主', 'PURPLE', *bhd(6, 'SG_T6_Boss_ShenYuan', 4000, 22), None, [], 'WARDEN',
    ['potion{type=DARKNESS;duration=60;level=0} @target ~onAttack 0.3'],
    'SG_T_Drop_Boss6', s, k + '下一只 15 分钟内出现。', {'KnockbackResistance': '1'}))
def fixed(mid, typ, disp, hp, extra_opts, equip, xp):
    L = [f'{mid}:', f'  Type: {typ}', f'  Display: {q(disp)}', f'  Health: {hp}', '  Options:', '    NoAI: true', '    AlwaysShowName: true', '    Glowing: true',
         '    KnockbackResistance: 1', '    PreventOtherDrops: true', '    PreventSunburn: true', '    PreventRandomEquipment: true', '    Despawn: false']
    L += [f'    {k2}: {v}' for k2, v in extra_opts.items()]
    if equip: L += ['  Equipment:'] + [f'  - {e}' for e in equip]
    L += ['  Drops:', f'  - experience {xp} 1']
    return '\n'.join(L) + '\n'
mobs.append(fixed('SG_T6_ZhongZi', 'ZOMBIE', '&3&l回响之种', 150, {'Invisible': 'true', 'Silent': 'true', 'Scale': '1.4'}, ['SCULK_SHRIEKER HEAD'], 10))

s, k = bmsg(8, '王座之主')
mobs.append('# 8F 王座之主（放大的卫道士）：大招、护盾、阶段都在 SG-PvE bosses.yml\nSG_T8_Boss_WangZuo:\n' + boss_common(8, '&6&l王座之主', 'YELLOW', *bhd(8, 'SG_T8_Boss_WangZuo', 6000, 40), 'NETHERITE_AXE',
    [], 'VINDICATOR',
    ['skill{s=SG_T8_JunLin} @self ~onTimer:200', 'particles{p=wax_on;amount=4;hS=0.6;vS=1;y=2.6} @self ~onTimer:20'],
    'SG_T_Drop_Boss8', s, k + '下一只 30 分钟内出现。', {'KnockbackResistance': '1', 'MovementSpeed': '0.3', 'Scale': '1.7'}))
mobs.append(minion('SG_T8_Boss_ShiWei', 'PIGLIN', '&6王座侍卫', 80, 12, 'GOLDEN_SWORD', ['GOLDEN_HELMET HEAD'], 8, 8).replace('  Options:\n', '  Options:\n    PreventConversion: true\n    PreventTransformation: true\n', 1))
mobs.append(minion('SG_T8_Boss_HuWei', 'PIGLIN_BRUTE', '&e&l王权护卫', 300, 16, 'GOLDEN_AXE', ['GOLDEN_HELMET HEAD', 'GOLDEN_CHESTPLATE CHEST'], 8, 15,
                   ['particles{p=wax_on;amount=6;hS=0.3;vS=0.6} @self ~onTimer:10']).replace('  Options:\n', '  Options:\n    PreventConversion: true\n    PreventTransformation: true\n    Glowing: true\n', 1))
mobs.append('# 5F、7F 精英的召唤物（30 秒后消失）')
mobs.append(mob_block('SG_T5_JY_EGui', 'VEX', '&8暗影恼鬼', 14, 6, None, [], {'PreventRandomEquipment': 'true'}, ['remove{delay=600} @self ~onSpawn'], None, None).rstrip('\n') + '\n  Drops:\n  - experience 3 1\n')
mobs.append(mob_block('SG_T7_JY_XiaoFeng', 'BREEZE', '&b小旋风', 40, 0, None, [], {}, ['remove{delay=600} @self ~onSpawn'], None, None).rstrip('\n') + '\n  Drops:\n  - experience 3 1\n')

# 预警圈：看不见的标记，落在玩家脚下或首领身边，冒一圈粒子，到时间对圈里的人扣最大生命百分比（魔法伤害，不吃护甲和套装减伤）
YJ = {}
def yujing(mid, r, part, delay, pct, extra=None, fx='effect:lightning @self'):
    YJ[mid] = (r, part, delay, pct, extra or [], fx)
    mobs.append(f"""{mid}:
  Type: ARMOR_STAND
  Display: '预警'
  Health: 1
  Options:
    Invisible: true
    Invincible: true
    Silent: true
    NoGravity: true
    Marker: true
    PreventOtherDrops: true
    Despawn: true
  Skills:
  - skill{{s={mid}_S}} @self ~onSpawn
""")
yujing('SG_T6_YJ_JiJing', 6, 'sculk_soul', 40, 0.25, ['potion{type=SLOWNESS;duration=60;level=1} @PlayersInRadius{r=6}'], 'particles{p=sonic_boom;amount=1} @self')
yujing('SG_T8_YJ_ShenPan', 2.5, 'wax_on', 40, 0.25)

mobs.append('''# 随机事件「宝藏哥布林」（SG-PvE 刷出，血量按层设置，30 秒不打死就逃走；掉落由 SG-PvE 按层发）
SG_T_GeBuLin:
  Type: RABBIT
  Display: '&6&l宝藏哥布林'
  Health: 40
  Options:
    AlwaysShowName: true
    PreventOtherDrops: true
    MovementSpeed: 0.45
    KnockbackResistance: 0.5
  Skills:
  - particles{p=wax_off;amount=10;hS=0.4;vS=0.4} @self ~onTimer:10
  Drops:
  - experience 30 1
''')
wfile('plugins/MythicMobs/Mobs/shengguang_ta.yml', '\n'.join(mobs))

# ---------------- Skills ----------------
sk = ['# 圣光之城 分层刷怪塔技能（MythicMobs 5.14.0 免费版）。gen_tower.py 生成。',
      '# 拉回：每只怪每秒检查一次，离自己房间中心超过 17 格（首领房 21 格）就拉回中心并回复约 50% 已损失血量（SG_HuiXue 在 shengguang.yml）。', '']
for n in range(1, 9):
    y = FY(n)
    for r, (x, z) in list(ROOM_C.items()) + ([('B', BOSS_C)] if n in BOSS else []):
        d = PULL_BOSS if r == 'B' else PULL_ROOM
        sk.append(f'''{hf_name(n, r)}:
  Conditions:
  - distanceFromLocation{{w={W};x={x};y={y};z={z};d=>{d}}} true
  Skills:
  - skill{{s=SG_HuiXue}} @self
  - teleportto{{location={x + 0.5},{y},{z + 0.5};world={W}}} @self''')
    # 精英召唤：本层没有精英时随机挑一个房间
    eid = F[n]['elite'][0]
    types = ','.join(f'{eid}_{r}' for r in 'NSWE')
    sk.append(f'''SG_T{n}_JY_ZH:
  Conditions:
  - mobsinradius{{types={types};amount={'0' if elite_cfg(n)['max'] <= 1 else '0to' + str(elite_cfg(n)['max'] - 1)};radius=60}} true
  Skills:
  - randomskill{{skills={','.join(f'SG_T{n}_JY_ZH_{r}' for r in 'NSWE')}}} @self''')
    for r, (x, z) in ROOM_C.items():
        sk.append(f'''SG_T{n}_JY_ZH_{r}:
  Skills:
  - summon{{type={eid}_{r};amount=1}} @Location{{c={x + 0.5},{y},{z + 0.5}}}''')
sk.append('''
# ---------- 首领技能 ----------
SG_T2_Boss_LunHuan:
  Conditions:
  - mobsinradius{types=SG_T2_Boss_ShiWang,SG_T2_Boss_JunZhu,SG_T2_Boss_MuChao;amount=0;radius=30} true
  Skills:
  - randomskill{skills=SG_T2_ZH_ShiWang,SG_T2_ZH_JunZhu,SG_T2_ZH_MuChao} @self
SG_T2_ZH_ShiWang:
  Skills:
  - summon{type=SG_T2_Boss_ShiWang;amount=1} @self
SG_T2_ZH_JunZhu:
  Skills:
  - summon{type=SG_T2_Boss_JunZhu;amount=1} @self
SG_T2_ZH_MuChao:
  Skills:
  - summon{type=SG_T2_Boss_MuChao;amount=1} @self
SG_T2_ShiWang_ZhaoHuan:
  Conditions:
  - mobsinradius{types=SG_T2_Boss_XiaoGuai;amount=0to2;radius=25} true
  Skills:
  - summon{type=SG_T2_Boss_XiaoGuai;amount=1;noise=4} @self
SG_T2_JunZhu_ZhaoHuan:
  Conditions:
  - mobsinradius{types=SG_T2_Boss_XiaoGu;amount=0to1;radius=25} true
  Skills:
  - summon{type=SG_T2_Boss_XiaoGu;amount=1;noise=4} @self
SG_T2_MuChao_FuHua:
  Conditions:
  - mobsinradius{types=SG_T2_Boss_XiaoZhu;amount=0to2;radius=25} true
  Skills:
  - summon{type=SG_T2_Boss_XiaoZhu;amount=2;noise=3} @self

SG_T4_RongYu_XinXing:
  Skills:
  - message{m="&6&l[刷怪塔 4F] &e熔狱之主 &f释放了烈焰新星！"} @PlayersInRadius{r=30}
  - particles{p=flame;amount=200;hS=6;vS=1} @self
  - damage{amount=6} @PlayersInRadius{r=6}
  - ignite{ticks=80} @PlayersInRadius{r=6}
SG_T4_RongYu_ZhaoHuan:
  Conditions:
  - mobsinradius{types=SG_T4_Boss_HuoLing;amount=0to2;radius=25} true
  Skills:
  - summon{type=SG_T4_Boss_HuoLing;amount=1;noise=4} @self

SG_T6_HX_A:
  Conditions:
  - healthpercent{p=>20%} true
  Skills:
  - skill{s=SG_T6_HuiXiang} @PlayersInRadius{r=25;limit=1;sort=RANDOM}
SG_T6_HX_B:
  Conditions:
  - healthpercent{p=<20%} true
  Skills:
  - skill{s=SG_T6_HuiXiang} @PlayersInRadius{r=25;limit=1;sort=RANDOM}
SG_T6_HuiXiang:
  Skills:
  - message{m="&5&l[刷怪塔 6F] &d<target.name> &f被打上了回响标记，3 秒后炸开，附近的人快散开！"} @PlayersInRadius{r=30}
  - particles{p=sculk_charge_pop;amount=20;hS=0.5;vS=1;y=2;repeat=12;repeatInterval=5} @target
  - delay 60
  - particles{p=sculk_soul;amount=60;hS=2;vS=1} @target
  - sound{s=entity.warden.sonic_boom;v=1;p=1.2} @target
  - percentdamage{p=0.2;ignorearmor=true;ignoreenchantments=true;damagecause=MAGIC;preventknockback=true} @PlayersNearTargetLocations{r=4}
SG_T6_JiJing:
  Skills:
  - message{m="&5&l[刷怪塔 6F] &d深渊领主 &f脚下的地面在震动，离开圈子！"} @PlayersInRadius{r=30}
  - summon{type=SG_T6_YJ_JiJing;amount=1} @selflocation
SG_T6_ZhongXia:
  Conditions:
  - healthpercent{p=<50%} true
  - variableequals{var=caster.zz;value=0} true
  Skills:
  - setvariable{var=caster.zz;value=1;type=INTEGER} @self
  - message{m="&5&l[刷怪塔 6F] &d深渊领主 &f在房间四角种下了回响之种！种子不碎，它不会受伤！"} @PlayersInRadius{r=40}
  - summon{type=SG_T6_ZhongZi;amount=1} @Location{c=ZZ1}
  - summon{type=SG_T6_ZhongZi;amount=1} @Location{c=ZZ2}
  - summon{type=SG_T6_ZhongZi;amount=1} @Location{c=ZZ3}
  - summon{type=SG_T6_ZhongZi;amount=1} @Location{c=ZZ4}
SG_T6_DunZi:
  Conditions:
  - mobsinradius{types=SG_T6_ZhongZi;amount=1to99;radius=40} true
  Skills:
  - cancelevent{sync=true}
  - particles{p=sculk_soul;amount=8;hS=1;vS=1;y=1} @self
SG_T6_ZZ_Hui:
  Conditions:
  - mobsinradius{types=SG_T6_ZhongZi;amount=1to99;radius=40} true
  Skills:
  - healpercent{m=0.01} @self
SG_T6_KuangBao:
  Conditions:
  - healthpercent{p=<20%} true
  - variableequals{var=caster.kb;value=0} true
  Skills:
  - setvariable{var=caster.kb;value=1;type=INTEGER} @self
  - potion{type=SPEED;duration=12000;level=0} @self
  - message{m="&5&l[刷怪塔 6F] &d深渊领主 &c狂暴了！回响标记越来越快！"} @PlayersInRadius{r=40}

SG_T8_WangZuo_ShenPan:
  Skills:
  - message{m="&6&l[刷怪塔 8F] &e王座之主 &f降下王之审判，快离开脚下的金圈！"} @PlayersInRadius{r=30}
  - summon{type=SG_T8_YJ_ShenPan;amount=1} @PlayerLocationsInRadius{r=25}
SG_T8_JunLin:
  Skills:
  - particles{p=wax_on;amount=40;hS=3;vS=0.5} @self
  - potion{type=WEAKNESS;duration=100;level=1} @PlayersInRadius{r=3}
  - potion{type=MINING_FATIGUE;duration=100;level=1} @PlayersInRadius{r=3}
SG_T8_ZhuiLie_A:
  Skills:
  - skill{s=SG_T8_ZhuiLie} @PlayersInRadius{r=25;limit=1;sort=FURTHEST}
SG_T8_ZhuiLie:
  TargetConditions:
  - distance{d=>6} true
  Skills:
  - message{m="&6&l[刷怪塔 8F] &e王座之主 &f瞬移到了 &e<target.name> &f身边！"} @PlayersInRadius{r=30}
  - particles{p=portal;amount=40;hS=0.5;vS=1} @self
  - teleport @target
  - damage{amount=30} @target
SG_T8_HuDun_1:
  Conditions:
  - healthpercent{p=<60%} true
  - variableequals{var=caster.hd;value=0} true
  Skills:
  - setvariable{var=caster.hd;value=1;type=INTEGER} @self
  - skill{s=SG_T8_HuDun_ZH} @self
SG_T8_HuDun_2:
  Conditions:
  - healthpercent{p=<30%} true
  - variableequals{var=caster.hd;value=1} true
  Skills:
  - setvariable{var=caster.hd;value=2;type=INTEGER} @self
  - skill{s=SG_T8_HuDun_ZH} @self
SG_T8_HuDun_ZH:
  Skills:
  - message{m="&6&l[刷怪塔 8F] &e王座之主 &f升起王权护盾！先打掉 4 名王权护卫！"} @PlayersInRadius{r=40}
  - summon{type=SG_T8_Boss_HuWei;amount=1} @Location{c=HW1}
  - summon{type=SG_T8_Boss_HuWei;amount=1} @Location{c=HW2}
  - summon{type=SG_T8_Boss_HuWei;amount=1} @Location{c=HW3}
  - summon{type=SG_T8_Boss_HuWei;amount=1} @Location{c=HW4}
SG_T8_DunZi:
  Conditions:
  - mobsinradius{types=SG_T8_Boss_HuWei;amount=1to99;radius=40} true
  Skills:
  - cancelevent{sync=true}
SG_T8_DunLi:
  Conditions:
  - mobsinradius{types=SG_T8_Boss_HuWei;amount=1to99;radius=40} true
  Skills:
  - particlering{p=wax_on;radius=1.2;points=16;amount=1;y=1} @self
SG_T8_WangZuo_ZhaoHuan:
  Conditions:
  - mobsinradius{types=SG_T8_Boss_ShiWei;amount=0to3;radius=25} true
  Skills:
  - summon{type=SG_T8_Boss_ShiWei;amount=2;noise=4} @self

# ---------- 5F~8F 小怪和精英技能 ----------
SG_T5_FuZhao:
  Skills:
  - particles{p=item_slime;amount=20;hS=2.5;vS=0.3} @self
  - potion{type=SLOWNESS;duration=60;level=0} @PlayersInRadius{r=5}
SG_T5_JY_EGui:
  Conditions:
  - healthpercent{p=<50%} true
  - variableequals{var=caster.eg;value=0} true
  Skills:
  - setvariable{var=caster.eg;value=1;type=INTEGER} @self
  - summon{type=SG_T5_JY_EGui;amount=2;noise=2} @self
SG_T6_TiaoPi:
  Skills:
  - leap{velocity=150;noise=1} @target
  - delay 20
  - particles{p=block;m=deepslate;amount=40;hS=2;vS=0.2} @self
  - potion{type=SLOWNESS;duration=40;level=1} @PlayersInRadius{r=3}
SG_T6_JY_ChongFeng:
  Skills:
  - particleline{p=sweep_attack;amount=1;distanceBetween=1} @target
  - sound{s=item.spear.lunge_1;v=1;p=1} @self
  - damage{amount=14} @target
SG_T7_LieXiZhiRen:
  Skills:
  - particleline{p=sweep_attack;amount=1;distanceBetween=0.8} @target
  - damage{amount=10} @target
SG_T7_JY_LongJuan:
  Skills:
  - message{m="&d&l[刷怪塔 7F] &b风暴之眼 &f卷起了龙卷！"} @PlayersInRadius{r=20}
  - particles{p=cloud;amount=120;hS=4;vS=2} @self
  - pull{velocity=6} @PlayersInRadius{r=8}
  - delay 15
  - damage{amount=12} @PlayersInRadius{r=4}
SG_T7_JY_ZhaoHuan:
  Conditions:
  - mobsinradius{types=SG_T7_JY_XiaoFeng;amount=0to2;radius=20} true
  Skills:
  - summon{type=SG_T7_JY_XiaoFeng;amount=2;noise=3} @self
SG_T7_JY_KuangFeng:
  Conditions:
  - healthpercent{p=<30%} true
  Skills:
  - skill{s=SG_T7_LieXiZhiRen} @target
SG_T8_ZhongPi:
  Skills:
  - particles{p=sweep_attack;amount=10;hS=2;vS=0.3} @self
  - damage{amount=12} @PlayersInRadius{r=3}
  - potion{type=SLOWNESS;duration=40;level=0} @PlayersInRadius{r=3}
SG_T8_JY_JuDun:
  Skills:
  - setvariable{var=caster.dun;value=1;type=INTEGER} @self
  - message{m="&6&l[刷怪塔 8F] &e王座近卫长 &f举起了盾，现在打它会被反弹！"} @PlayersInRadius{r=16}
  - particles{p=wax_on;amount=30;hS=0.6;vS=0.6;y=2.4;repeat=12;repeatInterval=5} @self
  - delay 60
  - setvariable{var=caster.dun;value=0;type=INTEGER} @self
SG_T8_JY_FanTan:
  Conditions:
  - variableequals{var=caster.dun;value=1} true
  Skills:
  - cancelevent{sync=true}
  - sound{s=item.shield.block;v=1;p=1} @self
  - damage{amount=16} @trigger

# 8F 虚空法师：每 5 秒对目标打一发虚空弹（8 点，吃护甲）
SG_T_XuKongDan:
  Skills:
  - particleline{p=witch;amount=2;distanceBetween=0.5} @target
  - damage{amount=8} @target
# 7F 裂隙铁傀儡：每 8 秒砸地，1 秒预警圈
SG_T7_ZhenDi:
  Conditions:
  - playerwithin{d=5} true
  Skills:
  - sound{s=entity.iron_golem.repair;v=1.5;p=0.5} @self
  - particlering{p=crit;radius=4;points=40;amount=1;y=0.2;repeat=4;repeatInterval=5} @self
  - delay 20
  - sound{s=entity.iron_golem.attack;v=1.5;p=0.6} @self
  - particlering{p=campfire_cosy_smoke;radius=3;points=20;amount=1;y=0.1} @self
  - damage{amount=8} @PlayersInRadius{r=4}
  - potion{type=SLOWNESS;duration=40;level=0} @PlayersInRadius{r=4}
''')
for mid, (r, part, dl, pct, extra, fx) in YJ.items():
    sk.append(f'''{mid}_S:
  Skills:
  - particlering{{p={part};radius={r};points={max(16, int(r * 10))};amount=1;y=0.2;repeat={dl // 5};repeatInterval=5}} @self
  - delay {dl}
  - {fx}
  - percentdamage{{p={pct};ignorearmor=true;ignoreenchantments=true;damagecause=MAGIC;preventknockback=true}} @PlayersInRadius{{r={r}}}''' + ''.join(f'\n  - {e}' for e in extra) + '\n  - remove @self\n')
_sk = '\n'.join(sk) + '\n'
for i, (dx, dz) in enumerate([(-10, -10), (10, -10), (-10, 10), (10, 10)], 1):
    _sk = _sk.replace(f'c=ZZ{i}}}', f'c={BOSS_C[0] + dx + 0.5},{FY(6)},{BOSS_C[1] + dz + 0.5}}}').replace(f'c=HW{i}}}', f'c={BOSS_C[0] + dx + 0.5},{FY(8)},{BOSS_C[1] + dz + 0.5}}}')
wfile('plugins/MythicMobs/skills/shengguang_ta.yml', _sk)

# ---------------- DropTables ----------------
dt = ['# 圣光之城 分层刷怪塔掉落表。专属战利品吃抢夺：无/I/II/III = 40/55/70/80%（同旧刷怪区）。gen_tower.py 生成。',
      '# 旧表里已有的 SG_LT_<物品>_0~3（每次 1 个）直接用；这里补每次 2/3 个的 SG_LT<k>_<物品>_0~3 和随机一种的 SG_T_PICK_*。', '']
need_lt = set()   # (item, amount) amount>1
need_pick = set()  # (group, amount)
def drops_lines(drops, xp):
    L = []
    for d in drops:
        if d[0] == 'loot':
            _, it, a = d
            if a > 1: need_lt.add((it, a))
            pre = 'SG_LT' if a == 1 else f'SG_LT{a}'
            L += [f'  - {pre}_{it}_{i} 1 1' for i in range(4)]
        elif d[0] == 'pick':
            _, g, a = d; need_pick.add((g, a))
            L += [f'  - SG_LTP_{g}_{a}_{i} 1 1' for i in range(4)]
        else:
            _, it, a, p = d; L.append(f'  - {it} {a} {p}')
    L.append(f'  - experience {xp} 1')
    return L
for n in range(1, 9):
    f = F[n]
    dt.append(f'# ---- {n}F {f["name"]} ----')
    for m in list(f['mobs'].values()) + [f['elite']]:
        dt.append(f'SG_T_Drop_{m[0]}:\n  Drops:\n' + '\n'.join(drops_lines(m[9], m[10])) + '\n')
dt.append('''# ---- 首领（2F 用旧的 SG_Drop_Boss；6F 套旧的 SG_Drop_ShenYuan 再加进阶徽记） ----
SG_T_Drop_Boss4:
  Drops:
  - SG_HuiJi_JJ 6 1
  - SG_YuJin 5-8 1
  - SG_HuiZhang 5-8 1
  - DIAMOND 1 0.5
  - experience 300 1

SG_T_Drop_Boss6:
  Drops:
  - SG_Drop_ShenYuan 1 1
  - SG_HuiJi_JJ 4 1

SG_T_Drop_Boss8:
  Drops:
  - SG_HuiJi_JJ 5 1
  - SG_ShenYuanHe 6-10 1
  - SG_WangZheJingHua 1 1
  - DIAMOND 2-3 1
  - experience 800 1
''')
dt.append('# ---------- 抢夺分档子表 ----------')
for it, a in sorted(need_lt):
    for i in range(4):
        dt.append(f'SG_LT{a}_{it}_{i}:\n  TriggerConditions:\n  - {LOOT_COND[i]}\n  Drops:\n  - {it} {a} {LOOT_P[i]}\n')
for g, a in sorted(need_pick):
    dt.append(f'# 从 {"/".join(ITEM_NAME[x] for x in PICKS[g])} 里随机一种，每次 {a} 个\nSG_T_PICK_{g}_{a}:\n  TotalItems: 1\n  Drops:\n' +
              '\n'.join(f'  - {x} {a} 1' for x in PICKS[g]) + '\n')
    for i in range(4):
        dt.append(f'SG_LTP_{g}_{a}_{i}:\n  TriggerConditions:\n  - {LOOT_COND[i]}\n  Drops:\n  - SG_T_PICK_{g}_{a} 1 {LOOT_P[i]}\n')
wfile('plugins/MythicMobs/DropTables/shengguang_ta.yml', '\n'.join(dt))

# ---------------- Items ----------------
wfile('plugins/MythicMobs/Items/shengguang_ta.yml', '''# 圣光之城 分层刷怪塔新物品
SG_WangZheJingHua:
  Id: PRISMARINE_CRYSTALS
  Display: '&6&l王者精华'
  Lore:
  - '&7王座之主留下的精华，蕴含王者之力。'
  - '&e留着！以后用于装备强化'
  Enchantments:
  - UNBREAKING:1
  Hide:
  - ENCHANTS

# 怪物用的弓（不会掉落）
SG_T_Gong_1:
  Id: BOW
  Enchantments:
  - POWER:1
SG_T_Gong_2:
  Id: BOW
  Enchantments:
  - POWER:2
SG_T_Gong_3:
  Id: BOW
  Enchantments:
  - POWER:3
SG_T_Nu_8:
  Id: CROSSBOW
  Enchantments:
  - MULTISHOT:1
  - PIERCING:2
  - QUICK_CHARGE:1
''')

# ---------------- Spawners ----------------
SP_TMPL = '''# 圣光之城 分层刷怪塔刷怪点（gen_tower.py 生成）。一个文件只放一个刷怪点；改文件要先停服，开着服用 /mm s set 改。
{name}:
  MobName: {mob}
  World: shuaguai
  SpawnerGroup: {group}
  X: {x}
  Y: {y}
  Z: {z}
  Radius: {rad}
  RadiusY: 0
  UseTimer: true
  MaxMobs: {mx}
  MobLevel: 1
  MobsPerSpawn: {ps}
  Cooldown: {cd}
  Warmup: 0
  CheckForPlayers: true
  ActivationRange: {ar}
  LeashRange: -1
  HealOnLeash: false
  ResetThreatOnLeash: false
  ShowFlames: false
  Breakable: false
  Chance: {ch}
  RandomRotation: true
  UseWorldScaling: false
  Conditions: []
  CooldownTimer: 0
  WarmupTimer: 0
  ActiveMobs: 0
'''
nsp = 0
hot = []  # 开着服热改刷怪点用
for n in range(1, 9):
    f = F[n]; y = FY(n)
    for r, (x, z) in ROOM_C.items():
        mid = f['mobs'][f['rooms'][r]][0] + '_' + r
        rc = room_cfg(n, r); per = split_max(int(rc['max']))
        for i, (dx, dz) in enumerate([(-5, -5), (5, -5), (-5, 5), (5, 5)], 1):
            name = f'sg_t{n}{r.lower()}{i}'
            mx, ch = (per[i - 1], 1) if per[i - 1] > 0 else (1, 0)
            wfile(f'plugins/MythicMobs/Spawners/{name}.yml', SP_TMPL.format(name=name, mob=mid, group=f'sg_t{n}', x=x + dx, y=y, z=z + dz, rad=2,
                                                                              mx=mx, cd=rc['cooldown'], ar=22, ps=rc['per-spawn'], ch=ch)); nsp += 1
            hot.append((name, rc['cooldown'], mx, rc['per-spawn'], ch))
    name = f'sg_t{n}_jy'
    wfile(f'plugins/MythicMobs/Spawners/{name}.yml', SP_TMPL.format(name=name, mob=f'SG_T{n}_JY_Summoner', group=f'sg_t{n}', x=CX, y=y, z=CZ, rad=0,
                                                                      mx=1, cd=elite_cfg(n)['check'], ar=45, ps=1, ch=1)); nsp += 1
    hot.append((name, elite_cfg(n)['check'], 1, 1, 1))
    if n in BOSS:
        mob, cd = BOSS[n][0], boss_cd(n)
        name = f'sg_t{n}_boss'
        wfile(f'plugins/MythicMobs/Spawners/{name}.yml', SP_TMPL.format(name=name, mob=mob, group=f'sg_t{n}', x=BOSS_C[0], y=y, z=BOSS_C[1], rad=0,
                                                                          mx=1, cd=cd, ar=40, ps=1, ch=1)); nsp += 1
        hot.append((name, cd, 1, 1, 1))

_hc = []
for name, cd, mx, ps, ch in hot:
    _hc += [f'mm spawners set {name} cooldown {cd}', f'mm spawners set {name} maxmobs {mx}', f'mm spawners set {name} mobsperspawn {ps}', f'mm spawners set {name} chance {ch}']
wfile('热改命令-刷怪点.txt', '\n'.join(_hc) + '\n')

# ---------------- SG-RPG：击杀奖励 + 门槛 ----------------
rw = ['    # ---- 分层刷怪塔（gen_tower.py 生成；同一种怪在不同房间是不同变体，奖励一样） ----']
for n in range(1, 9):
    f = F[n]
    for k, m in f['mobs'].items():
        for r, kk in f['rooms'].items():
            if kk == k: rw.append(f'    {m[0]}_{r}: {{ name: {strip(m[2])}, rank-exp: {f["reward"][0]}, fighting-xp: {f["reward"][1]} }}')
    e = f['elite']
    for r in 'NSWE':
        rw.append(f'    {e[0]}_{r}: {{ name: {strip(e[2])}, rank-exp: {f["ereward"][0]}, fighting-xp: {f["ereward"][1]} }}')
for mid, name, rk, fx in [('SG_T2_Boss_ShiWang', '腐化尸王', 50, 300), ('SG_T2_Boss_JunZhu', '骸骨君主', 50, 300), ('SG_T2_Boss_MuChao', '剧毒母巢', 50, 300),
                          ('SG_T4_Boss_RongYu', '熔狱之主', 80, 450), ('SG_T6_Boss_ShenYuan', '深渊领主', 100, 600), ('SG_T8_Boss_WangZuo', '王座之主', 200, 1000)]:
    rw.append(f'    {mid}: {{ name: {name}, rank-exp: {rk}, fighting-xp: {fx}, broadcast: true }}')
wfile('sgrpg_mob_rewards.yml', '\n'.join(rw) + '\n')

zn = ['  # ---- 分层刷怪塔 2F~8F 门槛（gen_tower.py 生成；满足一个即可；不满足时电梯传送会被拦下并红字提示） ----']
for n in range(2, 9):
    rk, fg = F[n]['gate']; y = FY(n)
    zn.append(f'''  ta-{n}f:
    enabled: true
    world: shuaguai
    min: [-45, {y - 3}, 250]
    max: [55, {y + 20}, 345]
    require:
      rank: {rk}       # {RANKS[rk]}
      fighting: {fg}
    push-back: [0.5, 64, 300.5, 180]
    message: "<red><bold>[刷怪塔 {n}F]</bold> 进入条件不足，传送失败！需要 <yellow>军衔 {RANKS[rk]}</yellow> 或 <yellow>战斗 Lv.{fg}</yellow>（满足一个即可）。输入 <aqua>/rank</aqua> 看军衔，<aqua>/skills</aqua> 看战斗等级</red>"''')
wfile('sgrpg_zones.yml', '\n'.join(zn) + '\n')

# ---------------- 文字说明用 ----------------
def mob_desc(m):
    mid, typ, disp, hp, dmg, weap, *_ = m
    return f'{disp} &7{hp} 血'
def drop_desc(drops):
    out = []
    for d in drops:
        if d[0] == 'loot': out.append(ITEM_NAME[d[1]] + (f' ×{d[2]}' if d[2] > 1 else ''))
        elif d[0] == 'pick': out.append('/'.join(ITEM_NAME[x] for x in PICKS[d[1]]) + f' 任一 ×{d[2]}')
        elif d[1] in ITEM_NAME: out.append(ITEM_NAME[d[1]] + (f' ×{d[2]}' if str(d[2]) != '1' else '') + (f' {int(d[3]*100)}%' if d[3] < 1 else ''))
    return '、'.join(out)
BOSS_TXT = {2: ('腐化尸王/骸骨君主/剧毒母巢', '10 分钟', '尸王王冠碎片、精英徽记'), 4: ('熔狱之主', '15 分钟', '进阶徽记 ×6、熔火余烬、掠夺者徽章'),
            6: ('深渊领主', '15 分钟', '深渊之核 3~5、进阶徽记 ×4 起'), 8: ('王座之主', '30 分钟', '深渊之核 6~10、王者精华、进阶徽记 ×5')}
def gate_txt(n):
    if not F[n]['gate']: return '无门槛'
    rk, fg = F[n]['gate']; return f'军衔 {RANKS[rk]} 或 战斗 Lv.{fg}'

# ---------------- 全息字 ----------------
HOLO = '''location: shuaguai:{x}:{y}:{z}
enabled: true
display-range: 32
update-range: 32
update-interval: 20
facing: 0.0
down-origin: false
pages:
- lines:
{lines}
'''
def holo(name, x, y, z, lines):
    wfile(f'plugins/DecentHolograms/holograms/{name}.yml', HOLO.format(x=x, y=y, z=z, lines='\n'.join(f'  - content: {q(l)}' for l in lines)))
for n in range(1, 9):
    f = F[n]; y = FY(n); c = f['color']
    em = f['elite']
    lines = [f'{c}&l✦ {n}F · {f["name"]} ✦', f'&f推荐装备：&e{f["gear"]}', f'&f进入条件：&e{gate_txt(n)}',
             f'&6层精英 {strip(em[2])} &f每 5 分钟出现在随机一个房间', f'&f精英掉落：&6{drop_desc(em[9])}', '&b右键电梯 NPC 或 /ta 换层']
    if n in BOSS_TXT: lines.insert(4, f'&4首领 {BOSS_TXT[n][0]} &f在北房东边的首领房')
    holo(f'shuaguai_ta{n}_zx', 0.5, y + 4.2, 300.5, lines)
    pos = {'N': (0.5, 292.4), 'S': (0.5, 308.6), 'W': (-7.6, 300.5), 'E': (8.6, 300.5)}
    arrow = {'N': '▲', 'S': '▼', 'W': '◀', 'E': '▶'}
    for r, (hx, hz) in pos.items():
        m = f['mobs'][f['rooms'][r]]
        holo(f'shuaguai_ta{n}_{r.lower()}', hx, y + 3.9, hz,
             [f'{c}&l{arrow[r]} {ROOM_NAME[r]}房 {arrow[r]}', f'{m[2]} &7{room_cfg(n, r)["hp"]} 血', f'&7掉落 &f{drop_desc(m[9])}'])
    if n in BOSS_TXT:
        b = BOSS_TXT[n]
        holo(f'shuaguai_ta{n}_boss', 12.6, y + 3.9, 270.5, [f'&4&l☠ 首领房 ▶', f'&c{b[0]}', f'&f{b[1]}一只 &8· &7掉落 &f{b[2]}'])

holo('shuaguai_ta_liansha', -4.5, FY(1) + 4.2, 296.5, ['&c&l🔥 今日连杀榜 🔥'] + [f'&6{i}. &f%sgpve_top_{i}_name% &c×%sgpve_top_{i}_value%' for i in range(1, 6)]
     + ['&7悬赏 &e/xs &7· 图鉴 &e/tujian'])

# ---------------- zMenu 电梯菜单 /ta ----------------
MAT = {1: 'ROTTEN_FLESH', 2: 'BONE', 3: 'SPIDER_EYE', 4: 'BLAZE_POWDER', 5: 'WITHER_SKELETON_SKULL', 6: 'ECHO_SHARD', 7: 'ENDER_EYE', 8: 'GOLDEN_HELMET'}
SLOT = {1: 19, 2: 21, 3: 23, 4: 25, 5: 10, 6: 12, 7: 14, 8: 16}
menu = ['# 分层刷怪塔电梯（gen_tower.py 生成）。/ta 或 /刷怪塔 打开，菜单「分层刷怪塔」也进这里。改完 /zm reload',
        '# 传送到所选层的中央大厅；2F 起有门槛，不够的会被 SG-RPG 拦下并红字提示。',
        'name: "&8分层刷怪塔 · 电梯"', 'size: 36', 'items:', '  background:', '    slots: [0,1,2,3,4,5,6,7,8,9,11,13,15,17,18,20,22,24,26,28,29,30,32,33,34]',
        '    item:', '      material: GRAY_STAINED_GLASS_PANE', '      name: "&r"']
for n in range(1, 9):
    f = F[n]; y = FY(n); c = f['color']
    lore = [f'&f推荐装备：&e{f["gear"]}']
    for k, m in f['mobs'].items():
        lore.append(f'&f{strip(m[2])}：&7{drop_desc(m[9])}')
    lore.append(f'&6精英 {strip(f["elite"][2])}：&7{drop_desc(f["elite"][9])}')
    if n in BOSS_TXT: lore.append(f'&4首领 {BOSS_TXT[n][0]}（{BOSS_TXT[n][1]}）')
    lore.append('')
    if f['gate']:
        rk, fg = f['gate']
        lore += ['&e进入条件（满足一个即可）：', f'&f· 军衔 &e{RANKS[rk]} &f及以上（你现在：&d%sgrank_name%&f）',
                 f'&f· 战斗技能 &eLv.{fg} &f及以上（你现在：&aLv.%auraskills_fighting%&f）']
    else:
        lore.append('&a无门槛，新人从这里开始')
    lore += ['', '&a死亡不掉落 &f· &e点击前往']
    menu += [f'  f{n}:', f'    slot: {SLOT[n]}', '    item:', f'      material: {MAT[n]}', f'      name: "{c}&l{n}F {f["name"]}"', '      lore:']
    menu += [f'        - "{l}"' for l in lore]
    menu += ['    actions:', '      - type: close', '      - type: console-command', '        commands:',
             f'          - "minecraft:execute in minecraft:shuaguai run minecraft:tp %player% 0.5 {y} 300.5 180 0"']
menu += ['''  old:
    slot: 31
    item:
      material: NETHERITE_SWORD
      name: "&5&l旧刷怪区 · 暗影地窟 · 世界 BOSS"
      lore:
        - "&f原来的四个怪房、暗影地窟、深渊领主"
        - "&f世界 BOSS 竞技场也在这里（苦力怕房往西）"
    actions:
      - type: close
      - type: console-command
        commands:
          - "mvtp %player% shuaguai"
  back:
    slot: 27
    item:
      material: ARROW
      name: "&f返回菜单"
    actions:
      - type: inventory
        inventory: "caidan"
  close:
    slot: 35
    item:
      material: BARRIER
      name: "&c&l关闭"
    actions:
      - type: close
''']
wfile('plugins/zMenu/inventories/ta.yml', '\n'.join(menu))

# ---------------- 搭建命令 ----------------
cmd = []
def ex(c): cmd.append(f'execute in minecraft:shuaguai run {c}')
def fill(x1, y1, z1, x2, y2, z2, b, mode=''):
    ex(f'fill {x1} {y1} {z1} {x2} {y2} {z2} minecraft:{b}' + (f' {mode}' if mode else ''))
ex('forceload add -48 240 64 352')
for n in range(1, 9):
    y = FY(n); wall, floor, light = F[n]['theme']
    boxes = [HALL_BOX] + list(ROOM_BOX.values()) + ([BOSS_BOX] if n in BOSS else [])
    for (x1, z1, x2, z2) in boxes:
        fill(x1, y - 1, z1, x2, y + 10, z2, wall, 'hollow')
        fill(x1 + 1, y - 1, z1 + 1, x2 - 1, y - 1, z2 - 1, floor)
    # 走廊：外框 + 打通
    cors = [((-3, 288, 3, 290), (-2, 287, 2, 291)), ((-3, 310, 3, 312), (-2, 309, 2, 313)),
            ((-12, 297, -10, 303), (-13, 298, -9, 302)), ((10, 297, 12, 303), (9, 298, 13, 302))]
    if n in BOSS: cors.append(((14, 267, 18, 273), (13, 268, 19, 272)))
    for (a, b) in cors:
        fill(a[0], y - 1, a[1], a[2], y + 5, a[3], wall, 'hollow')
        fill(b[0], y, b[1], b[2], y + 4, b[3], 'air')
        fill(b[0], y - 1, b[1], b[2], y - 1, b[3], floor)
    # 塔身：大厅上方到上一层之间封成竖井，外观像一座塔
    if n < 8:
        fill(-9, y + 10, 291, 9, y + 23, 309, 'deepslate_bricks', 'hollow')
        # hollow 会把上一层大厅地面也填成深板岩砖，下一层循环会重铺地面
    # 顶灯
    for (x, z) in ROOM_C.values():
        for dx in (-8, 0, 8):
            for dz in (-8, 0, 8):
                ex(f'setblock {x + dx} {y + 10} {z + dz} minecraft:{light}')
    for dx in (-4, 4):
        for dz in (-4, 4):
            ex(f'setblock {dx} {y + 10} {300 + dz} minecraft:{light}')
    if n in BOSS:
        for dx in (-9, 0, 9):
            for dz in (-9, 0, 9):
                ex(f'setblock {BOSS_C[0] + dx} {y + 10} {BOSS_C[1] + dz} minecraft:{light}')
    # 大厅地面中心标记（电梯落点）
    ex(f'setblock 0 {y - 1} 300 minecraft:{light}')
ex('forceload remove -48 240 64 352')

# NPC：每层大厅一个电梯 NPC
for n in range(1, 9):
    y = FY(n); nm = f'sg_ta_{n}'
    cmd += [f'npc create {nm} --type villager --location 4.5 {y} 296.5 --world shuaguai',
            f'npc displayname {nm} <gold><b>刷怪塔电梯</b></gold> <white>{n}F</white> <aqua>(右键换层)</aqua>',
            f'npc turn_to_player {nm} true',
            f'npc action {nm} ANY_CLICK add player_command ta']
wfile('搭建命令-刷怪塔.txt', '\n'.join(cmd) + '\n')

print('spawners', nsp, 'commands', len(cmd), 'rewards lines', len(rw) - 1)
