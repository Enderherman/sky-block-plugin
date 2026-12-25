"""由插件自带的英文文件生成我们这份 TheBrewingProject 配置。用法：python jiu.py <插件第一次启动生成的文件夹> <输出文件夹>"""
import json, os, re, sys
src, out = sys.argv[1], sys.argv[2]
rd = lambda p: open(os.path.join(src, p), encoding='utf-8').read()
def wr(p, s):
    p = os.path.join(out, p); os.makedirs(os.path.dirname(p), exist_ok=True); open(p, 'w', encoding='utf-8', newline='\n').write(s)

def sub(s, a, b, n=1):
    assert s.count(a) == n, (a, s.count(a))
    return s.replace(a, b)

# ---------- 总设置 ----------
c = rd('config.yml')
c = re.sub(r"^encryptionKey: .*\n", '', c, flags=re.M)      # 每个服自己生成，不进仓库
c = sub(c, 'language: en-US', 'language: zh-CN')
c = sub(c, 'migrateFromBreweryX: true', 'migrateFromBreweryX: false')
c = sub(c, 'brewers-display: NONE', 'brewers-display: LEAD_BREWER')
wr('config.yml', c)

# ---------- 酒量：只有酒精一项，腐肉、蜘蛛眼、面包不掺和 ----------
wr('modifiers.yml', '''# 酒量。喝酒涨，慢慢退；喝牛奶、吃面包解酒
drunken-modifiers:
- name: alcohol
  min-value: 0.0
  max-value: 100.0
  decrement-time: '200'
  increment-dependency: consumed_alcohol
  display-name: 酒意
# 自带的几个事件要用到这一项，不配就报错；没有东西会让它涨
- name: toxins
  min-value: 0.0
  max-value: 100.0
  decrement-time: '800'
  increment-dependency: consumed_toxins
  display-name: 反胃
drunken-displays:
- message: '<gray>酒意 <red>[<bars>]'
  filter: abs(consumed_alcohol)
  display-value: alcohol
  display-window: ACTION_BAR
drunken-tooltips:
- filter: alcohol
  brewing-tooltip: <lang:tbp.brew.tooltip.detailed-alcoholic:'<alcohol>'>
  default-tooltip: <lang:tbp.brew.tooltip.alcoholic>
  sealed-tooltip: <lang:tbp.brew.tooltip.alcoholic>
consumables:
- alcohol: -30.0
  type: milk_bucket
- alcohol: -10.0
  type: bread
''')

# ---------- 喝醉：只留走路摇晃和说话大舌头 ----------
e = rd('events.yml')
e = re.sub(r'(?m)^enabled-random-events:\n(?:- .*\n)+', 'enabled-random-events:\n- stumble\n- repeating_drunken_walk\n', e)
e = sub(e, 'drunken-join-deny-event:\n  enabled: true', 'drunken-join-deny-event:\n  enabled: false')
e = sub(e, 'stumble-with-elytra: true', 'stumble-with-elytra: false')
e = re.sub(r'(?m)^messages:\n(?:- .*\n)+', "messages:\n- 我没醉，再来一碗！\n", e)
e = re.sub(r'(?m)^teleport-destinations:\n(?:- .*\n)+', 'teleport-destinations: []\n', e)
# 用不到的自定义事件整段拿掉，只留摇晃走路
i = e.index('custom-events:\n'); j = e.index('# Change the properties of premade events')
blk = e[i:j]; k = blk.index('  repeating_drunken_walk:'); m = re.search(r'(?m)^  memory_loss:', blk).start()
walk = blk[k:m].replace('display-name: walk unsteadily', 'display-name: 走路摇晃')
e = e[:i] + 'custom-events:\n' + walk + e[j:]
wr('events.yml', e)

# ---------- 主城只摆样子；漏斗、投掷器自动酿造不开 ----------
f = rd('features.yml'); i = f.index('global:')
wr('features.yml', f[:i] + '''global:
  blacklist: [automation, hopper_listening]
worlds:
  zhucheng:
    blacklist: [brew_making, cauldrons, barrels, distilleries]
''')

# ---------- 酒单 ----------
R = '''    brew-difficulty: {d}
    potion-attributes:
      color: {c}
      name: {n}
      lore:
{l}
    steps:
{s}'''
def cook(m, *ing): return '      - type: cook\n        cauldron-type: water\n        cook-time: %s\n        ingredients: [%s]\n' % (m, ', '.join(ing))
dis = lambda n: '      - type: distill\n        runs: %d\n' % n
age = lambda y, w: '      - type: age\n        age-years: %s\n        barrel-type: %s\n' % (y, w)
D = {
 'taohua': (3, 'ffb7d5', '酸涩的桃花酿/桃花酿/陈年桃花酿', '樱花瓣泡在蜂蜜里，喝一口像过了一个春天', cook(3, 'pink_petals/8', 'honey_bottle/2') + dis(1) + age(1, 'cherry'), 12),
 'fengmi': (3, 'ffaa00', '寡淡的蜂蜜酒/蜂蜜酒/金黄蜂蜜酒', '脚步轻快，路也变短了', cook(4, 'honey_bottle/4') + dis(1) + age(1, 'birch'), 12),
 'jiangguo': (3, 'c2185b', '发酸的甜浆果酒/甜浆果酒/醇厚甜浆果酒', '微酸微甜，今天手气不错', cook(3, 'sweet_berries/12') + age(2, 'oak'), 10),
 'mijiu': (4, 'f5f0dc', '浑浊的米酒/米酒/清亮的米酒', '下矿前来一碗，抡镐不累', cook(5, 'wheat/8', 'sugar/3') + dis(2) + age(1, 'spruce'), 15),
 'lvcha': (1, '7cb342', '淡绿茶/绿茶/明前绿茶', '清心明目，夜里也看得见', cook(1, 'azalea_leaves/3'), 0),
 'kekao': (1, '6d3b1a', '稀热可可/热可可/浓香热可可', '暖乎乎的，不容易饿', cook(2, 'cocoa_beans/4', 'sugar/2', 'milk_bucket/1'), 0)}
s = 'enabled: true\nrecipes:\n'
for k, (d, c, n, l, st, al) in D.items():
    s += '  %s:\n' % k + R.format(d=d, c=c, n=n, l="        - '<gray>%s'" % l, s=st) + ('    modifiers:\n      alcohol: %d\n' % al if al else '')
wr('recipes/taoyuan.yml', s)
wr('recipes/groups.yml', "display-name:\n  taoyuan: <gradient:#ffb7d5:#ffffff>桃源酒单\n")

# ---------- 没酿成的 ----------
q = lambda name, l, cond='': "    name: '%s'\n    color: gray\n    lore: ['<gray>%s']\n%s" % (name, l, ('    condition:\n' + cond) if cond else '')
last = lambda **k: '      final-step:\n' + ''.join('        %s: %s\n' % (a.replace('_', '-'), b) for a, b in k.items())
I = {'ruined_brew': q('酿坏的酒', '不像是能喝的样子'),
 'overcooked_wash': q('煮过头的酒醅', '有股焦味', last(type='cook', cook_time='excessive')),
 'undercooked_wash': q('没煮透的酒醅', '还有生渣沉在底下', last(type='cook', cook_time='lacking')),
 'ruined_wash': q('煮坏的酒醅', '材料不对，看看酒单', last(type='cook')),
 'undermixed_brew': q('没搅匀的酒', '上头酸，底下甜', last(type='mix', mix_time='lacking')),
 'overmixed_brew': q('搅过头的酒', '什么味道都混在一起了', last(type='mix', mix_time='excessive')),
 'ruined_mix': q('搅坏的酒', '材料不对，看看酒单', last(type='mix')),
 'odorless_distillate': q('蒸过头的酒', '味道全蒸没了', last(type='distill', runs='excessive')),
 'ruined_distillate': q('蒸坏的酒', '有股怪味', last(type='distill')),
 'murky_vinegar': q('放成醋了', '放得太久，发酸了', last(type='age', age_years='excessive')),
 'aged_ruined_brew': q('陈年坏酒', '至少它放了很久', last(type='age'))}
wr('incomplete-recipes.yml', 'incomplete-recipes:\n' + ''.join('  %s:\n%s' % x for x in I.items()))

# ---------- 汉化 ----------
Z = dict(l.split('=', 1) for l in open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'jiu_zh.properties'), encoding='utf-8').read().splitlines() if l)
en = rd('locale/en-US.lang.properties').splitlines()
o = []; miss = []
for l in en:
    k, _, v = l.partition('=')
    if k in Z: o.append(k + '=' + Z.pop(k))
    else:
        if re.search('[a-z]{3}', re.sub(r'<[^>]*>', '', v)): miss.append(k)
        o.append(l)
assert not Z, Z
print('没翻的：', miss)
# 插件按玩家客户端的语言挑文件；客户端是英文的也给看中文
for lang in ('zh-CN', 'en-US'): wr(f'locale/{lang}.lang.properties', '\n'.join(o) + '\n')
t = '<if-days-total><days-total> 天 </if-days-total><if-hours><hours> 小时 </if-hours><minutes> 分 <seconds> 秒'
for lang in ('zh-CN', 'en-US'): wr(f'locale/{lang}.time.properties', 'aging-years=<years-total> 年\nclock-mechanic=%s\ncooking-time=%s\nmixing-time=%s\n' % (t, t, t))
wr('locale/zh-CN.drunk_text.json', json.dumps([
 {'from': '是', 'to': '四', 'alcohol': 20, 'percentage': 60}, {'from': '吃', 'to': '次', 'alcohol': 20, 'percentage': 60},
 {'from': '说', 'to': '梭', 'alcohol': 20, 'percentage': 60}, {'from': '这', 'to': '介', 'alcohol': 20, 'percentage': 50},
 {'from': '我', 'to': '我、我', 'alcohol': 30, 'percentage': 50}, {'from': '，', 'to': '……嗝，', 'alcohol': 30, 'percentage': 50},
 {'from': '$', 'to': '～嗝', 'alcohol': 40, 'percentage': 40}], ensure_ascii=False, indent=2) + '\n')
