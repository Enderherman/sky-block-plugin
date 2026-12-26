"""第一期头奖加武器外观（SG-Choujiang 1.1.0、SG-RPG 1.14.1）。
用法：python -X utf8 -I apply.py <dev 目录> [--write]，要用装了 PyYAML 的 Python。对不上就不改，写前备份。
重启生存一区生效。重启前不要 sgchoujiang reload：旧 jar 不认识新奖品，会读不进去（还用原来的，不会坏）。"""
import filecmp
import os
import shutil
import sys

import yaml

HERE = os.path.dirname(os.path.abspath(__file__))
PLUGINS = os.path.join(sys.argv[1], 'surv1', 'plugins')
SKINS = """  w_yingren: {kind: skin, name: '&d武器外观 · 樱刃', icon: COPPER_SWORD, text: '兑换来的剑和斧都能用，挥动时飘樱花瓣',
          fits: {sword: copper_sword, axe: copper_axe}, particle: CHERRY_LEAVES}
  w_changqiang: {kind: skin, name: '&d闪烁外观 · 樱花长枪', icon: COPPER_SPEAR, text: '闪烁专用，挥动时飘樱花瓣',
          fits: {shenjian: copper_spear}, particle: CHERRY_LEAVES}
"""
HELP = '#   skin  武器外观，在「我的外观」里换。fits 写什么能套、套上变成哪种原版物品的样子：装备 id，或 sword、axe；particle 是挥动时飘的，不写就不飘\n'

f = os.path.join(PLUGINS, 'SG-Choujiang', 'config.yml')
raw = open(f, encoding='utf-8', newline='').read()
nl = '\r\n' if '\r\n' in raw else '\n'
text = raw.replace('\r\n', '\n')
want = yaml.safe_load(text)
if want['periods'][0]['jackpot'] != ['t_ouhuang', 'shanshuo'] or 'w_yingren' in want['prizes']:
    sys.exit('第一期头奖和预想的不一样，停下')
want['prizes'].update(yaml.safe_load(SKINS))
want['periods'][0]['jackpot'] = ['t_ouhuang', 'w_yingren', 'w_changqiang', 'shanshuo']
for old, new in [('\nprizes:\n', '\nprizes:\n' + SKINS), ('#   items 物品', HELP + '#   items 物品'),
                 ('jackpot: [t_ouhuang, shanshuo]', 'jackpot: [t_ouhuang, w_yingren, w_changqiang, shanshuo]')]:
    if text.count(old) != 1:
        sys.exit('找不到要改的地方，停下：' + old)
    text = text.replace(old, new)
if yaml.safe_load(text) != want:
    sys.exit('其他内容变了，停下')

JARS = ['SG-Choujiang-1.0.0.jar', 'SG-RPG-1.6.3.jar']
copies = [('bin/' + j, 'update/' + j) for j in JARS] + [('updates/2026-12-26-waiguan.yml', 'SG-Gengxin/updates/2026-12-26-waiguan.yml')]
for j in JARS:
    if not os.path.exists(os.path.join(PLUGINS, j)):
        sys.exit('线上没有 ' + j + '，停下')
for _, dst in copies:
    if os.path.exists(os.path.join(PLUGINS, dst)):
        sys.exit(dst + ' 已经存在，停下')
print('检查通过')
if '--write' not in sys.argv:
    sys.exit()
bak = os.path.join(sys.argv[1], '_build', 'waiguan_1226', 'bak')
os.makedirs(bak, exist_ok=True)
for name in JARS + ['SG-Choujiang/config.yml', 'SG-Choujiang/state.yml']:
    shutil.copy2(os.path.join(PLUGINS, name), os.path.join(bak, os.path.basename(name)))
with open(f + '.tmp', 'w', encoding='utf-8', newline='') as fh:
    fh.write(text.replace('\n', nl))
os.replace(f + '.tmp', f)
for src, dst in copies:
    d = os.path.join(PLUGINS, dst)
    os.makedirs(os.path.dirname(d), exist_ok=True)
    shutil.copyfile(os.path.join(HERE, src), d)
    if not filecmp.cmp(os.path.join(HERE, src), d, shallow=False):
        sys.exit(dst + ' 复制不完整')
print('已写入')
