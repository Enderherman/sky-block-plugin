"""线上 gear.yml 的圣光档（6）加一行 armor-look: chainmail，别的不动。
用法：python -X utf8 add_look.py <线上 gear.yml> [--write]
要用装了 PyYAML 的 Python。写前备份成 gear.yml.bak_20261224_look。旧版插件不认识这行，会忽略。"""
import os
import re
import shutil
import sys

import yaml

f = sys.argv[1]
raw = open(f, encoding='utf-8', newline='').read()
nl = '\r\n' if '\r\n' in raw else '\n'
text = raw.replace('\r\n', '\n')
before = yaml.safe_load(text)
if 'armor-look' in before['tiers'][6]:
    sys.exit('已经有 armor-look，没有改动')
m = list(re.finditer(r'^    guard-seconds: .*\n', text, re.M))
if len(m) != 1:
    sys.exit(f'guard-seconds 找到 {len(m)} 处，应为 1 处，停下，不要手改')
line = ('    # 护甲只换外观：看起来是锁链甲，护甲值、韧性、抗击退、不怕火烧仍是下界合金的。去掉这行只对新兑换的有效\n'
        '    armor-look: chainmail\n')
text = text[:m[0].end()] + line + text[m[0].end():]
after = yaml.safe_load(text)
assert after['tiers'][6].pop('armor-look') == 'chainmail'
assert after == before, '其他内容变了，没有改动'
if '--write' not in sys.argv:
    sys.exit('检查通过，加 --write 写入')
if not os.path.exists(f + '.bak_20261224_look'):
    shutil.copy2(f, f + '.bak_20261224_look')
with open(f + '.tmp', 'w', encoding='utf-8', newline='') as o:
    o.write(text.replace('\n', nl))
os.replace(f + '.tmp', f)
print('已写入', f)
