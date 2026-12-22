# 9F 世界首领 堕落圣骑士（SG_World_DuoLuo）。由 SG-RPG world-boss 定时刷出。
import os, sys
OUT = sys.argv[1]
W = 'shuaguai'; C = (0.5, 257, 300.5)
PD = 'ignorearmor=true;ignoreenchantments=true;damagecause=MAGIC;preventknockback=true'
ZHU = [(C[0] + dx, C[1], C[2] + dz) for dx, dz in [(-6, -6), (6, -6), (-6, 6), (6, 6)]]
def wfile(rel, text):
    p = os.path.join(OUT, rel); os.makedirs(os.path.dirname(p), exist_ok=True)
    open(p, 'w', encoding='utf-8').write(text)
MSG = '&e&l[世界首领] '

mobs = f'''# 9F 世界首领 堕落圣骑士，三阶段。SG-RPG 的 world-boss 刷出，ID 不变。
SG_World_DuoLuo:
  Type: WITHER_SKELETON
  Display: '&6&l堕落圣骑士'
  Health: 10000
  Damage: 23
  BossBar:
    Enabled: true
    Title: '&6&l堕落圣骑士'
    Range: 64
    Color: YELLOW
    Style: SOLID
  Options:
    PreventOtherDrops: true
    PreventSunburn: true
    AlwaysShowName: true
    PreventRandomEquipment: true
    KnockbackResistance: 1
    MovementSpeed: 0.26
    MaxCombatDistance: 40
    Despawn: false
    UseThreatTable: true
  Equipment:
  - NETHERITE_SWORD HAND
  - GOLDEN_HELMET HEAD
  - GOLDEN_CHESTPLATE CHEST
  - GOLDEN_LEGGINGS LEGS
  - GOLDEN_BOOTS FEET
  Skills:
  - setvariable{{var=caster.jd;value=1;type=INTEGER}} @self ~onSpawn
  - setvariable{{var=caster.sp;value=1;type=INTEGER}} @self ~onSpawn
  - setvariable{{var=caster.yun;value=0;type=INTEGER}} @self ~onSpawn
  - setvariable{{var=caster.zhu;value=0;type=INTEGER}} @self ~onSpawn
  - skill{{s=SG_HuiFang_WB}} @self ~onTimer:20
  - skill{{s=SG_W_ShenPan}} @self ~onTimer:240
  - skill{{s=SG_W_ZhenDi}} @self ~onTimer:160
  - skill{{s=SG_W_ZhaoHuan}} @self ~onDamaged 0.04
  - skill{{s=SG_W_JD2}} @self ~onDamaged
  - skill{{s=SG_W_JD3}} @self ~onDamaged
  - skill{{s=SG_W_DunZi;sync=true}} @self ~onDamaged
  - skill{{s=SG_W_ZhuHui}} @self ~onTimer:100
  - skill{{s=SG_W_ZhuSui}} @self ~onTimer:20
  - skill{{s=SG_W_TianFa}} @self ~onTimer:160
  - skill{{s=SG_W_Yin_A}} @self ~onTimer:600
  - skill{{s=SG_W_ShengYan}} @self ~onTimer:80
  Drops:
  - SG_Drop_World

SG_World_QiShi:
  Type: ZOMBIE
  Display: '&6堕落骑士'
  Health: 20
  Damage: 6
  Options:
    PreventOtherDrops: true
    PreventSunburn: true
    PreventRandomEquipment: true
  Equipment:
  - IRON_SWORD HAND
  - GOLDEN_HELMET HEAD
  Drops:
  - experience 5 1

SG_World_ZhuZi:
  Type: IRON_GOLEM
  Display: '&e&l圣光柱'
  Health: 600
  Options:
    NoAI: true
    AlwaysShowName: true
    Glowing: true
    KnockbackResistance: 1
    PreventOtherDrops: true
    Despawn: false
  Drops:
  - experience 20 1
'''
def marker(mid):
    return f'''
{mid}:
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
'''
def ring(mid, r, part, dl, pct, extra=(), fx='effect:lightning @self'):
    return f'''{mid}_S:
  Skills:
  - particlering{{p={part};radius={r};points={max(16, int(r * 10))};amount=1;y=0.2;repeat={dl // 5};repeatInterval=5}} @self
  - delay {dl}
  - {fx}
  - percentdamage{{p={pct};{PD}}} @PlayersInRadius{{r={r}}}
''' + ''.join(f'  - {e}\n' for e in extra) + '  - remove @self\n'
for m in ['SG_W_YJ_ShenPan', 'SG_W_YJ_ZhenDi', 'SG_W_YJ_TianFa']:
    mobs += marker(m)

def cond(*c): return '  Conditions:\n' + ''.join(f'  - {x} true\n' for x in c)
V = lambda k, v: f'variableequals{{var=caster.{k};value={v}}}'
sk = '# 9F 世界首领 堕落圣骑士技能。百分比伤害记成魔法伤害，不吃护甲和套装减伤。\n'
sk += f'''SG_W_ShenPan:
{cond(V('sp', 1), V('yun', 0))}  Skills:
  - message{{m="{MSG}&6堕落圣骑士 &f降下圣光审判，离开脚下的光圈！"}} @PlayersInRadius{{r=48}}
  - summon{{type=SG_W_YJ_ShenPan;amount=1}} @PlayerLocationsInRadius{{r=40}}
SG_W_ZhenDi:
{cond(V('sp', 1), V('yun', 0))}  Skills:
  - summon{{type=SG_W_YJ_ZhenDi;amount=1}} @selflocation
SG_W_ZhaoHuan:
{cond('mobsinradius{types=SG_World_QiShi;amount=0to5;radius=40}')}  Skills:
  - summon{{type=SG_World_QiShi;amount=1;noise=4}} @self
SG_W_JD2:
{cond('healthpercent{p=<70%}', V('jd', 1))}  Skills:
  - setvariable{{var=caster.jd;value=2;type=INTEGER}} @self
  - setvariable{{var=caster.zhu;value=1;type=INTEGER}} @self
  - teleportto{{location={C[0]},{C[1]},{C[2]};world={W}}} @self
  - message{{m="{MSG}&6堕落圣骑士 &f立起了 4 根圣光柱！柱子不碎它不会受伤，还会回血！"}} @PlayersInWorld
  - sound{{s=block.beacon.activate;v=1;p=0.8}} @PlayersInRadius{{r=48}}
''' + ''.join(f'  - summon{{type=SG_World_ZhuZi;amount=1}} @Location{{c={x},{y},{z}}}\n' for x, y, z in ZHU) + f'''SG_W_DunZi:
{cond('mobsinradius{types=SG_World_ZhuZi;amount=1to99;radius=40}')}  Skills:
  - cancelevent{{sync=true}}
  - particles{{p=end_rod;amount=6;hS=0.8;vS=1;y=1}} @self
SG_W_ZhuHui:
{cond('mobsinradius{types=SG_World_ZhuZi;amount=1to99;radius=40}')}  Skills:
  - healpercent{{m=0.01}} @self
  - particles{{p=end_rod;amount=30;hS=1;vS=1.5;y=1}} @self
SG_W_ZhuSui:
{cond(V('zhu', 1), 'mobsinradius{types=SG_World_ZhuZi;amount=0;radius=40}')}  Skills:
  - setvariable{{var=caster.zhu;value=2;type=INTEGER}} @self
  - setvariable{{var=caster.yun;value=1;type=INTEGER}} @self
  - message{{m="{MSG}&f圣光柱全碎了！&6堕落圣骑士 &f瘫痪 10 秒，全力输出！"}} @PlayersInWorld
  - potion{{type=SLOWNESS;duration=200;level=9}} @self
  - potion{{type=WEAKNESS;duration=200;level=9}} @self
  - particles{{p=smoke;amount=30;hS=0.6;vS=1;y=1;repeat=20;repeatInterval=10}} @self
  - delay 200
  - setvariable{{var=caster.yun;value=0;type=INTEGER}} @self
SG_W_JD3:
{cond('healthpercent{p=<40%}', V('jd', 2), V('zhu', 2))}  Skills:
  - setvariable{{var=caster.jd;value=3;type=INTEGER}} @self
  - setvariable{{var=caster.sp;value=0;type=INTEGER}} @self
  - message{{m="{MSG}&6堕落圣骑士 &c彻底堕落了！天罚降临！"}} @PlayersInWorld
  - sound{{s=entity.wither.spawn;v=1;p=0.7}} @PlayersInRadius{{r=48}}
  - potion{{type=SPEED;duration=72000;level=0}} @self
  - potion{{type=STRENGTH;duration=72000;level=2}} @self
SG_W_TianFa:
{cond(V('jd', 3), V('yun', 0))}  Skills:
  - summon{{type=SG_W_YJ_TianFa;amount=1}} @RandomLocationsNearCaster{{a=5;r=12}}
SG_W_Yin_A:
{cond(V('jd', 3), V('yun', 0))}  Skills:
  - skill{{s=SG_W_Yin}} @target
SG_W_Yin:
  Skills:
  - message{{m="{MSG}&c<target.name> &f被打上审判之印！8 秒后落下，队友站到他身边能分担！"}} @PlayersInRadius{{r=48}}
  - particles{{p=enchanted_hit;amount=15;hS=0.4;vS=0.4;y=2.3;repeat=32;repeatInterval=5}} @target
  - delay 160
  - effect:lightning @target
  - skill{{s=SG_W_Yin_1}} @target
  - skill{{s=SG_W_Yin_2}} @target
  - skill{{s=SG_W_Yin_3}} @target
SG_W_Yin_1:
  TargetConditions:
  - playersinradius{{amount=1;radius=3}} true
  Skills:
  - percentdamage{{p=0.5;{PD}}} @target
SG_W_Yin_2:
  TargetConditions:
  - playersinradius{{amount=2;radius=3}} true
  Skills:
  - percentdamage{{p=0.25;{PD}}} @target
SG_W_Yin_3:
  TargetConditions:
  - playersinradius{{amount=3to99;radius=3}} true
  Skills:
  - percentdamage{{p=0.15;{PD}}} @target
SG_W_ShengYan:
{cond(V('jd', 3), V('yun', 0))}  Skills:
  - particles{{p=flame;amount=60;hS=3;vS=0.3}} @self
  - percentdamage{{p=0.06;{PD}}} @PlayersInRadius{{r=3}}
  - potion{{type=WEAKNESS;duration=80;level=0}} @PlayersInRadius{{r=3}}
'''
sk += ring('SG_W_YJ_ShenPan', 2.5, 'end_rod', 40, 0.25)
sk += ring('SG_W_YJ_ZhenDi', 6, 'crit', 30, 0.2, ['potion{type=SLOWNESS;duration=60;level=1} @PlayersInRadius{r=6}'], 'particles{p=explosion;amount=20;hS=5;vS=0.3} @self')
sk += ring('SG_W_YJ_TianFa', 2, 'electric_spark', 30, 0.2)
wfile('plugins/MythicMobs/Mobs/sg_world_boss.yml', mobs)
wfile('plugins/MythicMobs/skills/sg_world_boss.yml', sk)
