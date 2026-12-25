"""圣光徽记、圣光之心换技能经验券，王者之核改成 2 个换 1 张大券。只改 SG-RPG/skill-tickets.yml，sgrpg reload 生效，不用新 jar。
用法：python -X utf8 apply.py <skill-tickets.yml> [--write]
要用装了 PyYAML 的 Python。对不上就不写；写前备份成 *.bak_20261225_shenghui。"""
import os
import shutil
import sys

import yaml

F = sys.argv[1]
OLD = '  zhong_wangzhe: { ticket: zhong, slot: 32, amount: 2, weekly-limit: 5, cost: { SG_WangZheJingHua: 1 } }\n'
NEW = '''  da_wangzhe:    { ticket: da,    slot: 32, weekly-limit: 5, cost: { SG_WangZheJingHua: 2 } }
  da_shenghui:   { ticket: da,    slot: 39, weekly-limit: 3, cost: { SG_ShengHui: 20 } }
  da_shengxin:   { ticket: da,    slot: 41, weekly-limit: 3, cost: { SG_ShengXin: 2 } }
'''
raw = open(F, encoding='utf-8', newline='').read()
nl = '\r\n' if '\r\n' in raw else '\n'
text = raw.replace('\r\n', '\n')
if text.count(OLD) != 1:
    sys.exit(f'什么都没改：zhong_wangzhe 那一行应有 1 处，实际 {text.count(OLD)} 处')
want = yaml.safe_load(text)
rec = want['recipes']
del rec['zhong_wangzhe']
rec['da_wangzhe'] = {'ticket': 'da', 'slot': 32, 'weekly-limit': 5, 'cost': {'SG_WangZheJingHua': 2}}
rec['da_shenghui'] = {'ticket': 'da', 'slot': 39, 'weekly-limit': 3, 'cost': {'SG_ShengHui': 20}}
rec['da_shengxin'] = {'ticket': 'da', 'slot': 41, 'weekly-limit': 3, 'cost': {'SG_ShengXin': 2}}
text = text.replace(OLD, NEW)
if yaml.safe_load(text) != want or len({r['slot'] for r in rec.values()}) != len(rec):
    sys.exit('什么都没改：改完和预期不一样，或者有两条配方占同一格')
print(f'检查通过，配方 {len(rec)} 条')
if '--write' not in sys.argv:
    sys.exit('加 --write 写入')
if not os.path.exists(F + '.bak_20261225_shenghui'):
    shutil.copy2(F, F + '.bak_20261225_shenghui')
with open(F + '.tmp', 'w', encoding='utf-8', newline='') as o:
    o.write(text.replace('\n', nl))
os.replace(F + '.tmp', F)
print('已写入', F)
