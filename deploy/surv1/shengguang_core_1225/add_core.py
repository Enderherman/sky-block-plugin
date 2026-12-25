"""线上 gear.yml：圣光档（6）每件升级多要 1 个王者精华（玩家叫它王者之核），别的不动。
用法：python -X utf8 add_core.py <线上 gear.yml> [--write]
要用装了 PyYAML 的 Python。写前备份成 gear.yml.bak_20261225_core。写完 sgrpg reload 生效，不用重启。"""
import copy
import os
import re
import shutil
import sys

import yaml

CORE = 'SG_WangZheJingHua'
f = sys.argv[1]
raw = open(f, encoding='utf-8', newline='').read()
nl = '\r\n' if '\r\n' in raw else '\n'
text = raw.replace('\r\n', '\n')
before = yaml.safe_load(text)
ids = [k for k, p in before['pieces'].items() if p['tier'] == 6]
if len(ids) != 10:
    sys.exit(f'圣光档有 {len(ids)} 件，应为 10 件，停下')
if any(CORE in before['pieces'][k]['cost'] for k in ids):
    sys.exit('圣光档已经要王者精华了，没有改动')
if CORE not in before['materials']:
    sys.exit('materials 里没有王者精华，停下')
for k in ids:
    text, n = re.subn(rf'^(  {k}: .*?cost: \{{ [^}}]*?)( \}})', rf'\g<1>, {CORE}: 1\2', text, flags=re.M)
    if n != 1:
        sys.exit(f'{k} 找到 {n} 处，应为 1 处，停下，不要手改')
after = yaml.safe_load(text)
want = copy.deepcopy(before)
for k in ids:
    want['pieces'][k]['cost'][CORE] = 1
assert after == want, '其他内容变了，没有改动'
print('圣光', len(ids), '件各加 1 个王者精华：', ids)
if '--write' not in sys.argv:
    sys.exit('检查通过，加 --write 写入')
if not os.path.exists(f + '.bak_20261225_core'):
    shutil.copy2(f, f + '.bak_20261225_core')
with open(f + '.tmp', 'w', encoding='utf-8', newline='') as o:
    o.write(text.replace('\n', nl))
os.replace(f + '.tmp', f)
print('已写入', f)
