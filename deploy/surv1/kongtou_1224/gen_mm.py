# 生成 MythicMobs 怪物文件
import sys
out=sys.argv[1]
def mob(id,typ,disp,hp,dmg,eq=(),opts=None,skills=(),extra=''):
    o={'PreventOtherDrops':'true','PreventSunburn':'true','PreventRandomEquipment':'true'}
    o.update(opts or {})
    s=f"{id}:\n  Type: {typ}\n  Display: '{disp}'\n  Health: {hp}\n  Damage: {dmg}\n  Options:\n"+''.join(f'    {k}: {v}\n' for k,v in o.items())
    if eq: s+='  Equipment:\n'+''.join(f'  - {e}\n' for e in eq)
    if skills: s+='  Skills:\n'+''.join(f'  - {k}\n' for k in skills)
    return s+extra+'\n'
E={'AlwaysShowName':'true','KnockbackResistance':'0.4'}
L=['# 圣光之城 资源世界野外奇遇（SG-Yewai 插件刷，掉落在 SG-Yewai/config.yml）。\n# 实际伤害 = Damage + 武器加成（石剑+4 铁剑+5 钻石剑+6 铁斧+8 金斧+6）。\n']
L+=[
mob('SG_Y_QiShi','WITHER_SKELETON','&f&l骷髅骑士',60,2,['IRON_SWORD HAND','SHIELD OFFHAND','CHAINMAIL_HELMET HEAD'],E,['skill{s=SG_Y_ChongFeng} @target ~onTimer:140']),
mob('SG_Y_ShiJiang','ZOMBIE','&2&l荒野尸将',75,3,['STONE_SWORD HAND','IRON_HELMET HEAD','CHAINMAIL_CHESTPLATE CHEST'],{**E,'PreventTransformation':'true'},['throw{velocity=8;velocityY=4} @target ~onAttack 0.25','skill{s=SG_Y_ZhenDi} @self ~onTimer:180']),
mob('SG_Y_ZhuMu','SPIDER','&5&l剧毒蛛母',60,6,[],{**E,'Scale':'1.3'},['potion{type=POISON;duration=80;level=0} @target ~onAttack 0.35','skill{s=SG_Y_ZhuLuan} @self ~onDamaged 0.12']),
mob('SG_Y_ZhuZai','CAVE_SPIDER','&5小毒蛛',10,2,[],{},['remove{delay=900} @self ~onSpawn']),
mob('SG_Y_BaoPo','HUSK','&6&l爆破矿工',65,3,['IRON_PICKAXE HAND','LEATHER_HELMET HEAD'],{**E,'PreventTransformation':'true'},['skill{s=SG_Y_ZhaYao} @target ~onTimer:140']),
mob('SG_Y_ShuangGu','STRAY','&b&l霜骨射手',55,4,['BOW HAND','CHAINMAIL_HELMET HEAD'],E,['skill{s=SG_Y_BingShuang} @self ~onTimer:180']),
mob('SG_Y_NvWu','WITCH','&2&l瘟疫女巫',60,0,[],E,['skill{s=SG_Y_WenYi} @target ~onTimer:160']),
mob('SG_Y_DuiZhang','VINDICATOR','&c&l掠夺队长',80,3,['IRON_AXE HAND'],{**E,'PreventJockeyMounts':'true'},['skill{s=SG_Y_ChongFeng} @target ~onTimer:160']),
mob('SG_Y_YouYing','WITHER_SKELETON','&8&l幽影剑客',85,3,['DIAMOND_SWORD HAND'],E,['skill{s=SG_Y_ShanXian} @target ~onTimer:140']),
mob('SG_Y_WangHun','SKELETON','&7&l矿道亡魂',60,3,['IRON_PICKAXE HAND','LEATHER_HELMET HEAD'],E,['skill{s=SG_Y_ChongFeng} @target ~onTimer:140','potion{type=MINING_FATIGUE;duration=100;level=0} @target ~onAttack 0.3']),
mob('SG_Y_TaiGu','BOGGED','&2&l沼苔毒弓',55,4,['BOW HAND'],E,['skill{s=SG_Y_WenYi} @target ~onTimer:180']),
mob('SG_Y_ShiWei','HUSK','&8&l岩甲石卫',110,4,['STONE_AXE HAND','CHISELED_DEEPSLATE HEAD','NETHERITE_CHESTPLATE CHEST'],{**E,'KnockbackResistance':'0.9','MovementSpeed':'0.18','Scale':'1.2','PreventTransformation':'true'},['skill{s=SG_Y_ZhenDi} @self ~onTimer:160']),
mob('SG_Y_YouNi','HUSK','&3&l幽匿猎手',85,4,['IRON_SWORD HAND','SCULK_CATALYST HEAD'],{**E,'PreventTransformation':'true'},['skill{s=SG_Y_YouXiao} @target ~onTimer:160']),
mob('SG_Y_ManBing','PIGLIN_BRUTE','&6&l熔火蛮兵',90,3,['GOLDEN_AXE HAND'],{**E,'PreventTransformation':'true'},['ignite{ticks=60} @target ~onAttack 0.4','skill{s=SG_Y_ZhenDi} @self ~onTimer:180']),
mob('SG_Y_HuiJin','WITHER_SKELETON','&4&l灰烬骑士',85,4,['STONE_SWORD HAND','GOLDEN_HELMET HEAD'],E,['ignite{ticks=60} @target ~onAttack 0.4','skill{s=SG_Y_ChongFeng} @target ~onTimer:140']),
mob('SG_Y_YouXia','STRAY','&d&l末地游侠',90,6,['BOW HAND','LEATHER_CHESTPLATE CHEST'],E,['skill{s=SG_Y_ShanXian} @target ~onTimer:180']),
'# ---- 事件小怪和首领 ----\n',
mob('SG_Y_XiaoShi','ZOMBIE','&2行军亡灵',26,3,[],{'PreventTransformation':'true'}),
mob('SG_Y_XiaoGu','SKELETON','&f行军弓手',22,4,['BOW HAND']),
mob('SG_Y_LueDuo','PILLAGER','&7车队护卫',28,4,['CROSSBOW HAND']),
mob('SG_Y_JieLue','RAVAGER','&c&l押货劫掠兽',160,10,[],{**E,'KnockbackResistance':'1'}),
mob('SG_Y_DuJun','VINDICATOR','&c&l空投督军',1200,5,['IRON_AXE HAND'],{**E,'KnockbackResistance':'0.8','PreventJockeyMounts':'true'},['skill{s=SG_Y_ChongFeng} @target ~onTimer:160','skill{s=SG_Y_ZhenDi} @self ~onTimer:240','skill{s=SG_Y_JiaoYuan} @self ~onTimer:400','skill{s=SG_Y_KuangNu} @self ~onDamaged <50%']),
mob('SG_Y_YuanBing','PILLAGER','&7空投援兵',20,3,['CROSSBOW HAND'],{},['remove{delay=900} @self ~onSpawn']),
mob('SG_Y_XiaoYan','HUSK','&6熔火步兵',34,4,['GOLDEN_SWORD HAND'],{'PreventTransformation':'true'},['ignite{ticks=40} @target ~onAttack 0.3']),
mob('SG_Y_GeBuLin','ZOMBIE','&e&l宝藏哥布林',90,0,['GOLD_BLOCK HEAD'],{'AlwaysShowName':'true','PreventTransformation':'true','MovementSpeed':'0.34'},['effect:particles{p=happy_villager;amount=6;hS=0.4;vS=0.5;y=0.8} @self ~onTimer:10'],"  AIGoalSelectors:\n  - 0 clear\n  - 1 float\n  - 2 fleeplayers\n  - 3 randomstroll\n  AITargetSelectors:\n  - 0 clear\n").replace("  Health: 90\n","  Health: 90\n").replace('    PreventSunburn: true\n','    PreventSunburn: true\n    Scale: 0.6\n'),
mob('SG_Y_GuWang','WITHER_SKELETON','&6&l骷髅王',600,5,['GOLDEN_SWORD HAND','GOLDEN_HELMET HEAD','GOLDEN_CHESTPLATE CHEST'],{**E,'KnockbackResistance':'0.8','MovementSpeed':'0.27'},
 ['skill{s=SG_Y_WangZhaoHuan} @self ~onTimer:500','skill{s=SG_Y_WangZhongJi} @target ~onTimer:220','skill{s=SG_Y_ZhenDi} @self ~onTimer:300']),
mob('SG_Y_BuXia','SKELETON','&7王之部下',20,4,['BOW HAND'],{},['remove{delay=900} @self ~onSpawn']),
]
open(out+'/Mobs/sg_yewai.yml','w').write('\n'.join(L))
S='''# 圣光之城 资源世界野外奇遇 技能。都先预警再伤人，不破坏方块。
SG_Y_ChongFeng:
  Cooldown: 6
  Conditions:
  - targetwithin{d=14}
  Skills:
  - effect:sound{s=entity.ravager.roar;v=0.6;p=1.4} @self
  - effect:particles{p=crit;amount=20;hS=0.5;vS=0.5;y=1} @self
  - delay 15
  - lunge{velocity=9;velocityY=2} @target

SG_Y_ZhenDi:
  Cooldown: 8
  Skills:
  - effect:particlering{p=flame;radius=4;points=32;amount=1;y=0.2} @self
  - effect:sound{s=block.anvil.land;v=0.6;p=0.6} @self
  - delay 25
  - effect:particles{p=explosion;amount=4;hS=1.5;vS=0.2;y=0.3} @self
  - effect:sound{s=entity.generic.explode;v=0.8;p=1} @self
  - damage{amount=6} @PlayersInRadius{r=4}
  - throw{velocity=6;velocityY=5} @PlayersInRadius{r=4}

SG_Y_ZhuLuan:
  Cooldown: 20
  Skills:
  - effect:sound{s=entity.spider.ambient;v=1;p=0.6} @self
  - summon{mob=SG_Y_ZhuZai;amount=2;noise=2} @self

SG_Y_ZhaYao:
  Cooldown: 6
  Conditions:
  - targetwithin{d=16}
  Skills:
  - effect:sound{s=entity.tnt.primed;v=1;p=1} @target
  - skill{s=SG_Y_ZhaYao_Bao} @TargetLocation

SG_Y_ZhaYao_Bao:
  Skills:
  - effect:particlering{p=flame;radius=3;points=24;amount=1;y=0.2} @origin
  - delay 30
  - effect:particles{p=explosion;amount=4;hS=1;vS=0.3;y=0.5} @origin
  - effect:sound{s=entity.generic.explode;v=0.8;p=1.1} @origin
  - damage{amount=7} @PlayersNearOrigin{r=3}

SG_Y_BingShuang:
  Cooldown: 8
  Skills:
  - effect:particles{p=snowflake;amount=80;hS=3;vS=0.5;y=0.5} @self
  - potion{type=SLOWNESS;duration=80;level=1} @PlayersInRadius{r=12}

SG_Y_WenYi:
  Cooldown: 7
  Conditions:
  - targetwithin{d=14}
  Skills:
  - effect:particles{p=witch;amount=40;hS=1;vS=1;y=1} @target
  - delay 15
  - potion{type=POISON;duration=80;level=0} @target
  - potion{type=WEAKNESS;duration=80;level=0} @target

SG_Y_YouXiao:
  Cooldown: 7
  Conditions:
  - targetwithin{d=14}
  Skills:
  - effect:sound{s=entity.warden.sonic_charge;v=0.8;p=1.3} @self
  - potion{type=DARKNESS;duration=80;level=0} @target
  - effect:particles{p=sculk_soul;amount=20;hS=0.5;vS=1;y=1} @self
  - delay 30
  - effect:sound{s=entity.warden.sonic_boom;v=0.7;p=1.3} @self
  - effect:particles{p=sonic_boom;amount=1;y=1.5} @self
  - damage{amount=7} @PlayersInRadius{r=7}

SG_Y_ShanXian:
  Cooldown: 6
  Conditions:
  - targetwithin{d=18}
  Skills:
  - effect:particles{p=portal;amount=60;hS=0.5;vS=1;y=1} @self
  - effect:sound{s=entity.enderman.teleport;v=1;p=0.8} @self
  - delay 15
  - teleport @target
  - potion{type=BLINDNESS;duration=30;level=0} @target

SG_Y_WangZhaoHuan:
  Cooldown: 20
  Skills:
  - message{m="&6&l骷髅王&f：起来吧，我的部下！"} @PlayersInRadius{r=40}
  - delay 20
  - summon{mob=SG_Y_BuXia;amount=3;noise=4} @self

SG_Y_JiaoYuan:
  Cooldown: 18
  Conditions:
  - playerwithin{d=30}
  Skills:
  - message{m="&c&l空投督军&f吹响了号角，援兵来了！"} @PlayersInRadius{r=40}
  - effect:sound{s=event.raid.horn;v=8;p=1.2} @self
  - delay 20
  - summon{mob=SG_Y_YuanBing;amount=2;noise=4} @self

SG_Y_KuangNu:
  Cooldown: 20
  Skills:
  - message{m="&c&l空投督军&f发怒了，动作更快！"} @PlayersInRadius{r=40}
  - effect:particles{p=angry_villager;amount=12;hS=0.5;vS=0.8;y=1.5} @self
  - potion{type=SPEED;duration=200;level=1} @self

SG_Y_WangZhongJi:
  Cooldown: 10
  Conditions:
  - targetwithin{d=25}
  Skills:
  - message{m="&6&l骷髅王&f举起了剑，快躲开脚下！"} @PlayersInRadius{r=30}
  - skill{s=SG_Y_WangZhongJi_Luo} @TargetLocation

SG_Y_WangZhongJi_Luo:
  Skills:
  - effect:particlering{p=flame;radius=4;points=32;amount=1;y=0.2} @origin
  - delay 30
  - teleport @origin
  - effect:particles{p=explosion;amount=6;hS=2;vS=0.3;y=0.5} @origin
  - effect:sound{s=entity.generic.explode;v=1;p=0.7} @origin
  - damage{amount=9} @PlayersNearOrigin{r=4}
  - throw{velocity=8;velocityY=5} @PlayersNearOrigin{r=4}
'''
open(out+'/skills/sg_yewai.yml','w').write(S)
