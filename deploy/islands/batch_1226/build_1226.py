# -*- coding: utf-8 -*-
"""空岛 sky1、酸岛 acid1 第二批（2026-12-26）：战斧、宝石、换大券、装修工具、更新日志、抽奖、主菜单。只读线上，产出放到输出目录。
python -X utf8 build_1226.py <sky1|acid1> <区服目录> <仓库> <GSit-3.9.0.jar> <输出目录>，要 PyYAML。要调的数在开头。
产出照 sync_1225/place.py 的格式：move/（重启时由 SG-PvE 换上）、update/（换 jar）、plugins/（新 jar）。原文对不上就停。"""
import copy
import glob
import hashlib
import os
import re
import shutil
import subprocess
import sys

import yaml

ZONE, ROOT, REPO, GSIT, OUT = sys.argv[1:6]
SKY = ZONE == 'sky1'
if ZONE not in ('sky1', 'acid1'): sys.exit('只做 sky1、acid1')
BASE = os.path.join(ROOT, 'plugins')
HERE = os.path.dirname(os.path.abspath(__file__))
S1 = os.path.join(REPO, 'deploy/surv1')

# ==================== 要调的数 ====================
CHOU_PRICE = 7500   # 抽一次。生存一区 5,000、闪烁 20 万；这两区闪烁 30 万，同比例
CHOU_GUI = 1.5      # 往期柜的价格是生存一区的几倍，同比例
SHENYUAN = [10, 15, 20, 25, 30, 40]   # 空岛：深渊之塔这些首领层，每天第一次打过各给 1 颗未鉴定的宝石
SHOULING = 0.1      # 酸岛：4F、6F、8F、10F 首领掉 1 颗的概率（那边没有深渊、委托、野外）
DAZAI = {'1': 3, '2': 2, '3': 1, 'join': 1}   # 酸岛：钓鱼大赛名次给几颗，和生存一区一样
NPC = 'zhucheng 44.5 65 -2.5 0'

out = {}   # 相对 plugins 的路径 → 新内容（LF）


def die(m): sys.exit('停：' + m)
def P(rel): return os.path.join(BASE, rel)
def exists(rel): return os.path.exists(P(rel))
def sha(p): return hashlib.sha256(open(p, 'rb').read()).hexdigest()
def src(*a): return open(os.path.join(*a), encoding='utf-8').read().replace('\r\n', '\n')


def read(rel):
    if rel in out: return out[rel]
    b = open(P(rel), 'rb').read()
    if b'\r\n' in b: die(rel + ' 是 CRLF 换行，和准备时不一样')
    return b.decode('utf-8')


def one(t, a, b, what):
    if t.count(a) != 1: die(f'{what}：「{a.strip()[:60]}」应有 1 处，实际 {t.count(a)} 处')
    return t.replace(a, b)


def new(rel, text):
    if exists(rel): die(rel + ' 已经存在')
    yaml.safe_load(text)
    out[rel] = text


def same(rel, text, want):
    if yaml.safe_load(text) != want: die(rel + ' 别的内容变了')
    out[rel] = text


# ==================== 战斧、换大券：直接用生存一区的脚本，在副本上改 ====================
tmp = os.path.join(OUT, 'tmp')
os.makedirs(tmp)
for rel, script in (('SG-RPG/gear.yml', 'axe_1226/add_axe.py'), ('SG-RPG/skill-tickets.yml', 'core_tickets_1225/apply.py')):
    read(rel)
    f = os.path.join(tmp, os.path.basename(rel))
    shutil.copyfile(P(rel), f)
    subprocess.run([sys.executable, '-X', 'utf8', os.path.join(S1, script), f, '--write'], check=True)
    out[rel] = open(f, encoding='utf-8', newline='').read()
shutil.rmtree(tmp)
gear = yaml.safe_load(out['SG-RPG/gear.yml'])['pieces']
if gear['shenjian']['gold'] != 300000 or 'kaishan_gao' in gear or not {'famu_fu', 'xuanfeng'} <= set(gear): die('神器和准备时不一样')

# ==================== 宝石 ====================
t = src(S1, 'gems_1225/gems.yml')
t = one(t, 'disabled-worlds: [shenyuan, zhucheng]', 'disabled-worlds: [%spvp, zhucheng]' % ('shenyuan, ' if SKY else ''), 'gems')
t = one(t, '（深渊之塔；主城有演武场）', '', 'gems')
info = (['&7深渊之塔首领层，每天第一次打过各 1 颗', '&7每天做完全部委托，开幸运箱得自选宝石袋', '&7杀戮尖塔不出宝石，出合成要的材料'] if SKY else
        ['&7每晚 8 点钓鱼大赛：前三名 3、2、1 颗，参与 1 颗', '&7杀戮尖塔 4F、6F、8F、10F 首领，一成概率掉', '&7合成要的材料，9F、10F 小怪掉'])
info += ['', '&7宝石不绑定，可以上架拍卖', '&7镶上去的宝石，装备升级时跟着走，分解时退回来',
         '&7主城、PVP 区、深渊之塔里不生效，打世界 BOSS、打玩家不加伤害' if SKY else '&7主城、PVP 区里不生效，打玩家不加伤害']
t = t.rstrip('\n') + '\n\n# 宝石台里「宝石从哪来」的说明\ninfo-lore:\n' + ''.join(f"  - '{x}'\n" for x in info)
new('SG-RPG/gems.yml', t)
new('MythicMobs/Items/shengguang_baoshi.yml', src(S1, 'gems_1225/shengguang_baoshi.yml'))

if SKY:
    rel = 'SG-Abyss/config.yml'
    t = read(rel); want = yaml.safe_load(t)
    boss = want['rewards']['boss']
    if not set(SHENYUAN) <= set(boss): die('深渊首领层奖励和准备时不一样')
    a = re.search(r'^  boss:\n', t, re.M).end()
    for n in SHENYUAN:
        pat = re.compile(rf'^(    {n}:\n      text: "[^"\n]*)(")\n(      commands: \[[^\]\n]*)\]', re.M)
        t2, k = pat.subn(r'\1、未鉴定的宝石 ×1\2' + '\n' + r'\3, "dh givegem {player} suiji 1"]', t[a:], count=1)
        if k != 1: die(f'深渊 {n} 层奖励格式不对')
        t = t[:a] + t2
        boss[n]['text'] += '、未鉴定的宝石 ×1'
        boss[n]['commands'].append('dh givegem {player} suiji 1')
    same(rel, t, want)
    rel = 'SG-Quest/daily.yml'
    t = read(rel); want = yaml.safe_load(t)
    if 'chest-bonus' in want['daily']: die('daily.yml 已经加过')
    want['daily']['chest-bonus'] = {'commands': ['dh givegem {player} zixuan 1'], 'text': ['&6自选宝石袋 ×1']}
    t = one(t, '\n  chest:\n', "\n  # 开幸运箱时，抽奖之外必得的\n  chest-bonus: {commands: ['dh givegem {player} zixuan 1'], text: ['&6自选宝石袋 ×1']}\n  chest:\n", '幸运箱')
    day7 = want['daily']['streak']['rewards'][7]
    day7['commands'].append('sgchoujiang ticket {player} 1'); day7['text'].append('抽奖券 ×1')
    m = re.findall(r"^      7: \{.*commands: \['dh giveticket \{player\} zhong 1'\], text: \['技能经验券·中 ×1'\]\}$", t, re.M)
    if len(m) != 1: die('连续 7 天的奖励和准备时不一样')
    t = t.replace(m[0], m[0].replace("zhong 1']", "zhong 1', 'sgchoujiang ticket {player} 1']").replace("·中 ×1']", "·中 ×1', '抽奖券 ×1']"))
    same(rel, t, want)
else:
    fs = [f for f in glob.glob(P('MythicMobs/DropTables/*.yml')) if 'SG_T_Drop_Boss' in open(f, encoding='utf-8').read()]
    got = []
    for f in fs:
        rel = 'MythicMobs/DropTables/' + os.path.basename(f)
        t = read(rel); want = yaml.safe_load(t)
        for n in (4, 8, 10):
            k = f'SG_T_Drop_Boss{n}'
            if k not in want: continue
            t, c = re.subn(rf'^({k}:\n(?:  .*\n)*?  Drops:\n(?:  - .*\n)+)', lambda m: m[1] + f'  - SG_BaoShi_SuiJi 1 {SHOULING}\n', t, flags=re.M)
            if c != 1: die(k + ' 格式不对')
            want[k]['Drops'].append(f'SG_BaoShi_SuiJi 1 {SHOULING}'); got.append(n)
        same(rel, t, want)
    if sorted(got) != [4, 8, 10]: die(f'首领掉落表只找到 {got}')
    # 6F 首领用的掉落表和旧刷怪区的怪共用，所以只在这只怪自己的 Drops 里加
    rel, k = 'MythicMobs/Mobs/shengguang_ta.yml', 'SG_T6_Boss_ShenYuan'
    t = read(rel); want = yaml.safe_load(t)
    t, c = re.subn(rf'^({k}:\n(?:  .*\n)*?  Drops:\n(?:  - .*(?:\n|\Z))+)', lambda m: m[1].rstrip('\n') + f'\n  - SG_BaoShi_SuiJi 1 {SHOULING}\n', t, flags=re.M)
    if c != 1: die(k + ' 格式不对')
    want[k]['Drops'].append(f'SG_BaoShi_SuiJi 1 {SHOULING}')
    same(rel, t, want)
    rel = 'SG-Quest/config.yml'
    t = read(rel); want = yaml.safe_load(t)
    rw = want['fishing']['rewards']
    s = re.search(r'^fishing:\n(?:[ #].*\n|\n)+', t, re.M)
    if not s: die('找不到钓鱼大赛')
    seg = s[0]
    for k, n in DAZAI.items():
        if 'commands' in rw[k] or 'text' in rw[k]: die('钓鱼大赛奖励已经有 commands')
        rw[k]['commands'], rw[k]['text'] = [f'dh givegem {{player}} suiji {n}'], [f'&d未鉴定的宝石 ×{n}']
        q = k if k == 'join' else f'"{k}"'
        seg, c = re.subn(rf'^(    {q}: \{{money: .*)\}}$', lambda m: m[1] + f", commands: ['dh givegem {{player}} suiji {n}'], text: ['&d未鉴定的宝石 ×{n}']}}", seg, flags=re.M)
        if c != 1: die('钓鱼大赛奖励格式不对 ' + k)
    same(rel, t[:s.start()] + seg + t[s.end():], want)

# ==================== 装修工具、坐下 ====================
t = src(REPO, 'sg-zhuangxiu/src/main/resources/config.yml')
t = one(t, 'locked-worlds: [zhucheng, shuaguai, shenyuan]', 'locked-worlds: [zhucheng, shuaguai, %spvp]' % ('shenyuan, ' if SKY else ''), '装修')
t = one(t, '领地和地皮另外按主人、成员判断', '岛屿看「盔甲架」权限，公会地看是不是自己公会的' if SKY else '岛屿看「盔甲架」权限', '装修')
new('SG-Zhuangxiu/config.yml', one(t, 'npc: zhucheng 44.5 65 -3.5 0', 'npc: ' + NPC, '装修'))
t = src(S1, 'zhuangxiu_1226/plugins/GSit/config.yml')
new('GSit/config.yml', one(t, 'WorldBlacklist: [shuaguai, shenyuan]', 'WorldBlacklist: [shuaguai, %spvp]' % ('shenyuan, ' if SKY else ''), 'GSit'))

# ==================== 抽奖 ====================
t = src(REPO, 'sg-choujiang/src/main/resources/config.yml')
want = yaml.safe_load(t)
old = copy.deepcopy(want)
t = one(t, '\nprice: 5000\n', f'\nprice: {CHOU_PRICE}\n', '抽奖')
want['price'] = CHOU_PRICE
note = '&f每日委托连续做 7 天也送 1 张' if SKY else ''
t = one(t, "ticket-note: '&f每月主题订单交满也送'", f"ticket-note: '{note}'", '抽奖')
want['ticket-note'] = note
t = re.sub(r'(, price: )(\d+)', lambda m: m[1] + str(round(int(m[2]) * CHOU_GUI)), t)
for z in want['prizes'].values():
    if 'price' in z: z['price'] = round(z['price'] * CHOU_GUI)
# 开山镐岛区不卖（用户 12-23 定），第二期换成伐木斧，第三期旋风棒
t = one(t, "  kaishan: {kind: gear, id: kaishan_gao, name: '&6开山镐', icon: NETHERITE_PICKAXE, text: '3x3 范围挖掘，绑定本人'}\n",
        "  xuanfeng: {kind: gear, id: xuanfeng, name: '&b神器 · 旋风棒', icon: BREEZE_ROD, text: '左键箱子就能卖掉里面的东西，绑定本人'}\n", '抽奖')
del want['prizes']['kaishan']
want['prizes']['xuanfeng'] = dict(kind='gear', id='xuanfeng', name='&b神器 · 旋风棒', icon='BREEZE_ROD', text='左键箱子就能卖掉里面的东西，绑定本人')
for a, b in (("'&6第二期 · 开山'\n    jackpot: [t_jinli, kaishan]", "'&6第二期 · 伐木'\n    jackpot: [t_jinli, famu]"),
             ("'&b第三期 · 伐木'\n    jackpot: [t_tianxuan, famu]", "'&b第三期 · 旋风'\n    jackpot: [t_tianxuan, xuanfeng]")):
    t = one(t, a, b, '抽奖')
want['periods'][1].update(name='&6第二期 · 伐木', jackpot=['t_jinli', 'famu'])
want['periods'][2].update(name='&b第三期 · 旋风', jackpot=['t_tianxuan', 'xuanfeng'])
if yaml.safe_load(t) != want or want == old: die('抽奖配置和预期不一样')
new('SG-Choujiang/config.yml', t)

# ==================== 更新日志 ====================
for f in sorted(glob.glob(os.path.join(HERE, 'gengxin', ZONE, '*.yml'))):
    new('SG-Gengxin/updates/' + os.path.basename(f), src(f))

# ==================== 菜单 ====================
subprocess.run([sys.executable, '-X', 'utf8', os.path.join(HERE, 'menu.py'), ZONE, P('zMenu/inventories/caidan.yml'), os.path.join(OUT, 'zmenu')], check=True)
out['zMenu/inventories/caidan.yml'] = src(OUT, 'zmenu/caidan.yml')
if not SKY: new('zMenu/inventories/paihang.yml', src(OUT, 'zmenu/paihang.yml'))
shutil.rmtree(os.path.join(OUT, 'zmenu'))

# ==================== 过时的字：回收价早就固定了 ====================
for f in glob.glob(P('DecentHolograms/holograms/*.yml')):
    rel = 'DecentHolograms/holograms/' + os.path.basename(f)
    t = open(f, encoding='utf-8', newline='').read()
    if '卖得越多越便宜' in t:
        t = re.sub(r'卖得越多越便宜[^\'"\n]*', '回收价固定，卖多少都是原价', t)
        yaml.safe_load(t); out[rel] = t
        print('改了悬浮字', rel)

# ==================== 装包 ====================
lines = []
for rel, text in sorted(out.items()):
    yaml.safe_load(text)
    f = os.path.join(OUT, 'move/files/plugins', rel)
    os.makedirs(os.path.dirname(f), exist_ok=True)
    open(f, 'w', encoding='utf-8', newline='').write(text)
    old = sha(P(rel)) if exists(rel) else '-'
    if old == sha(f): die(rel + ' 没有变化')
    lines.append('\t'.join(('SET' if exists(rel) else 'NEW', old, sha(f), 'plugins/' + rel)))
open(os.path.join(OUT, 'move/list.txt'), 'w', encoding='utf-8', newline='\n').write('\n'.join(lines) + '\n')
BIN = os.path.join(HERE, 'bin')
for d in ('update', 'plugins'): os.makedirs(os.path.join(OUT, d))
for n in ('SG-RPG-1.14.2.jar', 'SG-Quest-1.7.1.jar'):
    live = [os.path.basename(f) for f in glob.glob(P(n.rsplit('-', 1)[0] + '-[0-9]*.jar'))]
    if len(live) != 1: die(f'{n} 线上是 {live}')
    shutil.copyfile(os.path.join(BIN, n), os.path.join(OUT, 'update', live[0]))
for n in ('SG-Choujiang-1.1.1.jar', 'SG-Zhuangxiu-1.0.3.jar', 'SG-Gengxin-1.0.0.jar'):
    if glob.glob(P(n.rsplit('-', 1)[0] + '-[0-9]*.jar')): die(n + ' 已经装了')
    shutil.copyfile(os.path.join(BIN, n), os.path.join(OUT, 'plugins', n))
if sha(GSIT) != '6e27c8624c822fcb438757f6f7081161b650d823d4f227979287a9c1d2b16799': die('GSit 校验值不对')
shutil.copyfile(GSIT, os.path.join(OUT, 'plugins/GSit-3.9.0.jar'))
print('做好了', len(lines), '个文件 →', OUT)
print('\n'.join('  ' + l.split('\t')[0] + ' ' + l.split('\t')[3] for l in lines))
