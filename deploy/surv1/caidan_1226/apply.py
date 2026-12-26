"""主菜单：黄玻璃「交易」改名「金融」，「经济指南」的文字并进它的说明，去掉「经济指南」按钮，51 号格补灰玻璃。
用法：python -X utf8 -I apply.py <surv1 目录> [--write]
要用装了 PyYAML 的 Python。对不上就不改；写前备份成 caidan.yml.bak_20261226_jinrong。写完控制台 zm reload。
回退：还原备份，再 zm reload。"""
import os
import re
import shutil
import sys

import yaml

LORE = [
    '&f买、卖、兑换、拍卖',
    '',
    '&f货币：&e金币 &f（新人起步 666）',
    '&a赚钱：&f挖矿 · 砍树 · 种田 · 钓鱼 · 刷怪',
    '&f　　　用 &e/hs &f卖给系统，卖多少都是原价',
    '&b花钱：&f系统商店 &e/sd &f· 拍卖行 &e/pm &f· 地皮 · 兑换装备',
    '&d转账：&e/pay 玩家 金额 &f（收 2% 手续费）',
    '&f在主城买卖免手续费，在别处用 /sd、/hs 收 6%',
]

f = os.path.join(sys.argv[1], 'plugins/zMenu/inventories/caidan.yml')
raw = open(f, encoding='utf-8', newline='').read()
nl = '\r\n' if '\r\n' in raw else '\n'
text = raw.replace('\r\n', '\n')
want = yaml.safe_load(text)
items = want['items']
if 'jingji' not in items or items['jingji']['slot'] != 51 or 'actions' in items['label_jiaoyi']:
    sys.exit('主菜单和预想的不一样，停下')
del items['jingji']
items['label_jiaoyi']['item'].update(name='&e&l金融', lore=LORE)
items['background']['slots'] = sorted(items['background']['slots'] + [51])


def sub(pattern, new, s):
    s, n = re.subn(pattern, lambda m: new(m), s, flags=re.M)
    if n != 1:
        sys.exit('找不到要改的地方，停下：' + pattern)
    return s


lore = ''.join('        - "%s"\n' % x for x in LORE)
text = sub(r'^(  label_jiaoyi:\n(?:    .*\n)*?)      name: .*\n      lore:\n(?:        - .*\n)+',
           lambda m: m[1] + '      name: "&e&l金融"\n      lore:\n' + lore, text)
text = sub(r'^  jingji:\n(?:    .*\n)+', lambda m: '', text)
text = sub(r'^(  background:\n    slots: )\[.*\]$', lambda m: m[1] + '[' + ','.join(map(str, items['background']['slots'])) + ']', text)
if yaml.safe_load(text) != want:
    sys.exit('其他内容变了，停下')
used = [s for i in items.values() for s in (i.get('slots') or [i['slot']])]
if len(used) != len(set(used)):
    sys.exit('有两个按钮占了同一格，停下')
print('检查通过')
if '--write' in sys.argv:
    shutil.copy2(f, f + '.bak_20261226_jinrong')
    with open(f + '.tmp', 'w', encoding='utf-8', newline='') as fh:
        fh.write(text.replace('\n', nl))
    os.replace(f + '.tmp', f)
    print('已写入')
