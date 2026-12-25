"""gear.yml 加四把战斧。材料照抄同档的剑，王者、圣光的金币是剑的两倍；只插入，不改别的行。
用法：python -X utf8 add_axe.py <gear.yml> [--write]
要用装了 PyYAML 的 Python。对不上就不写；写前备份成 *.bak_20261226_axe。"""
import os
import shutil
import sys

import yaml

F = sys.argv[1]
ANCHOR = '  # 不可损坏工具（'
# id 前缀, 名字, 材质, 面板攻击, 面板攻速（原版斧子 +0.3）, 金币是剑的几倍, 狂斩秒数
AXES = [('lm', '猎魔战斧', 'IRON_AXE', 9, 1.2, 1, 2), ('ay', '暗影战斧', 'DIAMOND_AXE', 9, 1.3, 1, 3),
        ('wz', '开天', 'NETHERITE_AXE', 10, 1.3, 2, 4), ('sg', '圣光战斧', 'NETHERITE_AXE', 10, 1.3, 2, 5)]

raw = open(F, encoding='utf-8', newline='').read()
nl = '\r\n' if '\r\n' in raw else '\n'
text = raw.replace('\r\n', '\n')
old = yaml.safe_load(text)
if text.count('\n' + ANCHOR) != 1 or any(k.endswith('_axe') for k in old['pieces']):
    sys.exit('什么都没改：插入的位置对不上，或者已经加过了')
lines = ['  # ===== 战斧（2026-12-26 用户要求）=====',
         '  # 材料同剑，王者、圣光金币翻倍；加成按档位。fury-seconds 右键「狂斩」几秒内攻击没有间隔，fury-cooldown 冷却秒，只在 weapon-ability-worlds 里能用']
want = {}
prev = None
for k, name, mat, dmg, speed, mul, sec in AXES:
    s = old['pieces'][k + '_sword']
    gold = int(s['gold'] * mul)
    up = f' upgrade-from: {prev},' if prev else ''
    cost = ', '.join(f'{a}: {b}' for a, b in s['cost'].items())
    lines.append(f"  {k}_axe:     {{ tier: {s['tier']}, slot: AXE, material: {mat}, name: {name},{up} gold: {gold}, cost: {{ {cost} }},")
    lines.append(f'                attack-damage: {dmg}, attack-speed: {speed}, params: {{ fury-seconds: {sec}, fury-cooldown: 120 }} }}')
    want[k + '_axe'] = dict(tier=s['tier'], slot='AXE', material=mat, name=name, gold=gold, cost=s['cost'],
                            params={'fury-seconds': sec, 'fury-cooldown': 120},
                            **{'attack-damage': dmg, 'attack-speed': speed}, **({'upgrade-from': prev} if prev else {}))
    prev = k + '_axe'
text = text.replace('\n' + ANCHOR, '\n' + '\n'.join(lines) + '\n\n' + ANCHOR)
new = yaml.safe_load(text)
got = {k: new['pieces'].pop(k) for k in want}
if got != want or new != old:
    sys.exit('什么都没改：改完和预期不一样')
print('\n'.join(lines))
print(f"检查通过，装备 {len(old['pieces'])} → {len(old['pieces']) + 4} 件")
if '--write' not in sys.argv:
    sys.exit('加 --write 写入')
if not os.path.exists(F + '.bak_20261226_axe'):
    shutil.copy2(F, F + '.bak_20261226_axe')
with open(F + '.tmp', 'w', encoding='utf-8', newline='') as o:
    o.write(text.replace('\n', nl))
os.replace(F + '.tmp', F)
print('已写入', F)
