# 9F 世界首领 堕落圣骑士（SG_World_DuoLuo），由 SG-RPG world-boss 定时刷出。
# 2026-12-22 重做：大招、圣光柱护盾、三阶段、狂暴都由 SG-PvE（bosses.yml）负责，这里只定义怪物本体。
# 部署时要把 shengguang_jinjie.yml 里旧的 SG_World_DuoLuo / SG_World_QiShi 删掉，不然重名。
import os, sys
OUT = sys.argv[1]
HP = int(sys.argv[2]) if len(sys.argv) > 2 else 20000

def wfile(rel, text):
    p = os.path.join(OUT, rel); os.makedirs(os.path.dirname(p), exist_ok=True)
    open(p, 'w', encoding='utf-8').write(text)

mobs = f'''# 9F 世界首领 堕落圣骑士。机制见 SG-PvE/bosses.yml；离开场地由 SG-PvE 拉回。
SG_World_DuoLuo:
  Type: ZOMBIE
  Display: '&6&l堕落圣骑士'
  Health: {HP}
  Damage: 16
  BossBar:
    Enabled: true
    Title: '&6&l堕落圣骑士'
    Range: 80
    Color: YELLOW
    Style: SEGMENTED_10
  Options:
    PreventOtherDrops: true
    PreventSunburn: true
    AlwaysShowName: true
    PreventRandomEquipment: true
    PreventConversion: true
    KnockbackResistance: 1
    MovementSpeed: 0.27
    MaxCombatDistance: 48
    FollowRange: 48
    Despawn: false
    UseThreatTable: true
    Scale: 2.0
  Equipment:
  - NETHERITE_SWORD HAND
  - SHIELD OFFHAND
  - GOLDEN_HELMET HEAD
  - GOLDEN_CHESTPLATE CHEST
  - GOLDEN_LEGGINGS LEGS
  - GOLDEN_BOOTS FEET
  Skills:
  - particles{{p=end_rod;amount=3;hS=0.6;vS=1.2;y=2}} @self ~onTimer:10
  - throw{{velocity=8;velocityY=3}} @target ~onAttack 0.3
  Drops:
  - SG_Drop_World

SG_World_QiShi:
  Type: ZOMBIE
  Display: '&6堕落骑士'
  Health: 60
  Damage: 6
  Options:
    PreventOtherDrops: true
    PreventSunburn: true
    PreventRandomEquipment: true
    PreventConversion: true
    MovementSpeed: 0.3
  Equipment:
  - IRON_SWORD HAND
  - GOLDEN_HELMET HEAD
  - CHAINMAIL_CHESTPLATE CHEST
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
    Silent: true
  Skills:
  - particles{{p=end_rod;amount=12;hS=0.4;vS=3;y=3}} @self ~onTimer:10
  - effect:lightning @self ~onDeath
  Drops:
  - experience 20 1
'''
wfile('plugins/MythicMobs/Mobs/sg_world_boss.yml', mobs)
print('世界首领', HP, '血')
