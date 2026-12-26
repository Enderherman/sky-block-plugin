# -*- coding: utf-8 -*-
"""空岛、酸岛主菜单重排：python -X utf8 menu.py <sky1|acid1> <线上 caidan.yml> <输出目录>
原有按钮整段照搬，只换位置；对不上准备时的样子就停。排布见同目录 主菜单排布.md。"""
import os
import re
import sys

import yaml

ZONE, SRC, OUT = sys.argv[1:4]
SKY = ZONE == 'sky1'


def die(m): sys.exit('停：主菜单 ' + m)


raw = open(SRC, encoding='utf-8', newline='').read()
old = yaml.safe_load(raw)
body = raw[raw.index('\nitems:\n') + 8:]
body = re.sub(r'(?m)^  # -{3,}.*\n', '', body)
B = {m[1]: m[0].rstrip('\n') + '\n' for m in re.finditer(r'(?m)^  (\w+):\n(?:    .*\n?|[ \t]*\n)+', body)}
if {k: yaml.safe_load(v)[k] for k, v in B.items()} != old['items']: die('拆不开')

WAS = (dict(qiandao=0, info=4, lobby=8, island=11, gonghui_home=12, spawn=13, warps=14, fumo=15, shuaguai=20, shenyuan=21, xuanshang=22, tujian=23, pvp=24,
            sd=29, huishou=30, shangdian=31, auction=32, duihuan=33, skills=38, rank=39, island_settings=40, guild=41, paihang=47, renwu=49, jingji=51, close=53) if SKY else
       dict(qiandao=0, info=4, lobby=8, island=10, spawn=11, shangdian=12, fumo=13, ta=14, pvp=15, sd=19, huishou=20, duihuan=21, auction=22, xuanshang=23, jingji=24,
            island_settings=28, rank=29, skills=30, tujian=31, shuifen=32, baltop=37, ranktop=38, istop=39, skilltop=40, diaoyu=41, challenges=45, xinshou=46, close=53))
if {k: v['slot'] for k, v in old['items'].items() if 'slot' in v} != WAS: die('按钮和准备时不一样，先看是谁改的')


def move(k, slot):
    B[k], n = re.subn(r'(?m)^    slot: \d+$', f'    slot: {slot}', B[k])
    if n != 1: die(k)


def sub(k, a, b):
    if B[k].count(a) != 1: die(f'{k} 找不到「{a}」')
    B[k] = B[k].replace(a, b)


def button(slot, mat, name, lore, cmd):
    return (f'    slot: {slot}\n    item:\n      material: {mat}\n      name: "{name}"\n      lore:\n' + ''.join(f'        - "{x}"\n' for x in lore)
            + f'    actions:\n      - type: close\n      - type: player-command\n        commands:\n          - "{cmd}"\n')


def add(k, *a): B[k] = f'  {k}:\n' + button(*a)


def label(k, slots, mat, name, lore):
    B[k] = f'  {k}:\n    slots: [{slots[0]},{slots[1]}]\n    item:\n      material: {mat}\n      name: "{name}"\n      lore:\n' + ''.join(f'        - "{x}"\n' for x in lore)


# 「经济指南」并进黄玻璃「金融」的说明，和生存一区一样
start, earn = ('666', '种田 · 养殖 · 挖矿 · 刷怪') if SKY else ('1000', '种田 · 钓鱼 · 挖矿 · 潜海 · 刷怪')
if start not in B.pop('jingji'): die('经济指南的起步金币变了')
label('label_jiaoyi', (27, 35), 'YELLOW_STAINED_GLASS_PANE', '&e&l金融', [
    '&f买、卖、兑换、拍卖', '', f'&f货币：&e金币 &f（新人起步 {start}）', '&a赚钱：&f' + earn, '&f　　　用 &e/hs &f卖给系统，卖多少都是原价',
    '&b花钱：&f系统商店 &e/sd &f· 拍卖行 &e/pm &f· 玩家箱子店', '&d转账：&e/pay 玩家 金额 &f（收 2% 手续费）', '&f在主城回收免手续费，在别处用 /hs 收 5%'])
label('label_zhandou', (18, 26), 'RED_STAINED_GLASS_PANE', '&c&l战斗', ['&f刷怪、悬赏、PVP'])
label('label_gongneng', (36, 44), 'LIME_STAINED_GLASS_PANE', '&a&l功能', ['&f技能、军衔、空岛、公会' if SKY else '&f技能、军衔、岛屿、水分、钓鱼'])
B.pop('label_paihang', None)

add('choujiang', 28, 'FIREWORK_ROCKET', '&6&l抽奖', ['&f头奖每次 &e1%&f，抽满 &e50 &f次必出，每 30 天换一期', '&f7,500 金币或 1 张抽奖券一次，每周能领 1 张券',
    '&f概率和你还差几次，里面都写着', '', '&e点击打开 &f(/choujiang)'], 'choujiang')
add('zahuo', 34, 'ARMOR_STAND', '&e&l装修工具', ['&6杂货铺&f：食物、家电、小动物等 259 种装饰头颅，100 金币起', '&a坐下&f：空手右键楼梯、台阶的上面，或者 &e/sit&f；躺下 &e/lay',
    '&b盔甲架&f：蹲下空手右键，摆姿势、装手臂、隐身、缩小、挪位置', '', '&e点击打开杂货铺 &f(/zahuo)'], 'zahuo')
add('feixing', 37, 'FEATHER', '&b&l岛上飞行', ['&f在自己的岛上飞，离开就自动关', '&f按分钟扣金币，有飞行卡就不扣', '', '&e点一下开，再点一下关 &f(/feixing)'], 'feixing')
add('gengxin', 50, 'FILLED_MAP', '&a&l更新日志', ['&f最近加了什么、改了什么，按日期排好', '&f你不在时更新的会标「新」', '', '&e点击打开 &f(/gengxin)'], 'gengxin')

if SKY:
    add('shijieboss', 19, 'WITHER_SKELETON_SKULL', '&4&l世界 BOSS', ['&f杀戮尖塔塔顶 · 审判庭，堕落圣骑士', '&f每天 &e10、13、16、20、22 点 &f降临',
        '&f按伤害排名发奖，大家一起打', '', '&a死亡不掉落 &f· &e点击前往'], 'sgrpg go')
    sub('duihuan', '武器、金币神器、技能经验券也在这里', '武器、金币神器、技能经验券、宝石台也在这里')
    ROWS = [('第一行', 'qiandao info lobby'), ('第二行：传送', 'island gonghui_home spawn warps fumo'), ('第三行：战斗', 'shijieboss shuaguai shenyuan xuanshang tujian pvp'),
            ('第四行：金融', 'choujiang sd huishou shangdian auction duihuan zahuo'), ('第五行：功能', 'feixing skills rank island_settings guild'), ('最后一行', 'paihang renwu gengxin close')]
    title, who = '空岛一区', '空岛'
else:
    for k, s in dict(island=11, spawn=13, fumo=15, ta=20, xuanshang=21, tujian=23, pvp=24, sd=29, huishou=30, shangdian=31, auction=32, duihuan=33,
                     skills=38, rank=39, island_settings=40, shuifen=41, diaoyu=42, xinshou=46, challenges=49).items(): move(k, s)
    sub('shangdian', '系统商店 · 传送', '商店门口')
    sub('duihuan', '辣条、闪烁、旋风棒等神器', '辣条、闪烁、旋风棒等神器，宝石台也在这里')
    sub('diaoyu', '满 &e20 &f分还有 &e300 &f金币参与奖"\n', '满 &e20 &f分还有 &e300 &f金币参与奖"\n        - "&f另送未鉴定的宝石：&e3 / 2 / 1 &f颗，参与 &e1 &f颗"\n')
    add('warps', 12, 'OAK_SIGN', '&f&l参观岛屿', ['&f去别人开放的岛屿逛逛', '&f在岛上放 [WELCOME] 告示牌即可开放自己的', '', '&e点击打开'], 'is warps')
    move('spawn', 13); move('fumo', 14)
    B['paihang'] = '''  paihang:
    slot: 47
    item:
      material: GOLD_BLOCK
      name: "&6&l排行榜"
      lore:
        - "&f金币 · 军衔 · 岛屿等级 · 技能"
        - ""
        - "&e点击打开"
    actions:
      - type: inventory
        inventory: "paihang"
'''
    ROWS = [('第一行', 'qiandao info lobby'), ('第二行：传送', 'island warps spawn fumo'), ('第三行：战斗', 'ta xuanshang tujian pvp'),
            ('第四行：金融', 'choujiang sd huishou shangdian auction duihuan zahuo'), ('第五行：功能', 'feixing skills rank island_settings shuifen diaoyu'), ('最后一行', 'xinshou paihang challenges gengxin close')]
    title, who = '酸岛一区', '酸岛'
    P = {'baltop': 11, 'ranktop': 12, 'istop': 14, 'skilltop': 15}
    for k, s in P.items(): move(k, s)
    pai = '''# 排行榜（总菜单「排行榜」打开）。改完 /zm reload
name: "&8圣光之城 · 排行榜"
size: 27
items:
  background:
    slots: [0,1,2,3,4,5,6,7,8,9,10,13,16,17,19,20,21,22,23,24,25]
    item:
      material: GRAY_STAINED_GLASS_PANE
      name: "&r"
  back:
    slot: 18
    item:
      material: ARROW
      name: "&f&l返回总菜单"
    actions:
      - type: inventory
        inventory: "caidan"
  close:
    slot: 26
    item:
      material: BARRIER
      name: "&c&l关闭"
    actions:
      - type: close
''' + ''.join(B.pop(k) for k in P)
    y = yaml.safe_load(pai)

names = {k: re.sub('&.', '', yaml.safe_load(v)[k]['item']['name']) for k, v in B.items()}
slots = {k: yaml.safe_load(v)[k].get('slot') for k, v in B.items()}
last = [s for s in range(1, 8) if s != 4] + [s for s in range(45, 54) if s not in slots.values()]
B['background'] = f'  background:\n    slots: [{",".join(map(str, last))}]\n    item:\n      material: GRAY_STAINED_GLASS_PANE\n      name: "&r"\n'
text = f'# {title}总菜单（2026-12-26 重排，加抽奖、装修工具、更新日志、岛上飞行）。Shift+F、右键时钟或 /caidan（/cd）打开\n'
text += ''.join(f'# {r}：' + ' · '.join(names[k] for k in ks.split()) + '\n' for r, ks in ROWS) + '# 排行榜是二级菜单 paihang.yml。改完 /zm reload\n'
text += re.search(r'(?m)^name: .*\nsize: 54\n', raw)[0] + 'items:\n' + ''.join(B.pop(k) for k in ('background', 'label_chuansong', 'label_zhandou', 'label_jiaoyi', 'label_gongneng'))
for r, ks in ROWS: text += f'\n  # ---------- {r} ----------\n' + ''.join(B.pop(k) for k in ks.split())
if B: die('漏了按钮 ' + ' '.join(B))
new = yaml.safe_load(text)
used = [s for i in new['items'].values() for s in (i.get('slots') or [i['slot']])]
if len(used) != len(set(used)) or max(used) > 53: die('有两个按钮占了同一格')
gone = set(old['items']) - set(new['items']) - {'jingji', 'label_paihang'} - (set() if SKY else set(P))
if gone: die(f'少了 {gone}')
os.makedirs(OUT)
open(os.path.join(OUT, 'caidan.yml'), 'w', encoding='utf-8', newline='').write(text)
if not SKY: open(os.path.join(OUT, 'paihang.yml'), 'w', encoding='utf-8', newline='').write(pai)
for r in range(6):
    print(' '.join(next((names.get(k) or '｜' for k, i in new['items'].items() if k != 'background' and r * 9 + c in (i.get('slots') or [i['slot']])), '·') for c in range(9)))
