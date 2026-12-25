"""主菜单 34 号格加「装修工具」按钮。
用法：python -X utf8 -I apply.py <surv1 目录> [--write]
要用装了 PyYAML 的 Python。对不上就不改；写前备份成 caidan.yml.bak_20261226_zhuangxiu。只在末尾加一段，不动别的。"""
import os
import shutil
import sys

import yaml

f = os.path.join(sys.argv[1], 'plugins/zMenu/inventories/caidan.yml')
new = open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'caidan_add.yml'), encoding='utf-8').read()
raw = open(f, encoding='utf-8', newline='').read()
nl = '\r\n' if '\r\n' in raw else '\n'
text = raw.replace('\r\n', '\n')
want = yaml.safe_load(text)
if 'zahuo' in want['items']:
    sys.exit('已经加过，停下')
if list(want)[-1] != 'items':
    sys.exit('主菜单和预想的不一样，停下')
if any(34 in (i.get('slots') or [i['slot']]) for i in want['items'].values()):
    sys.exit('34 号格已经有东西，停下')
want['items'].update(yaml.safe_load('x:\n' + new)['x'])
text = text.rstrip('\n') + '\n' + new
if yaml.safe_load(text) != want:
    sys.exit('其他内容变了，停下')
print('检查通过')
if '--write' in sys.argv:
    shutil.copy2(f, f + '.bak_20261226_zhuangxiu')
    with open(f + '.tmp', 'w', encoding='utf-8', newline='') as fh:
        fh.write(text.replace('\n', nl))
    os.replace(f + '.tmp', f)
    print('已写入')
