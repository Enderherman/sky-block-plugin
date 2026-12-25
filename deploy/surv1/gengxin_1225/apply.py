"""主菜单 50 号格加「更新日志」按钮。
用法：python -X utf8 -I apply.py <surv1 目录> [--write]
要用装了 PyYAML 的 Python。对不上就不改；写前备份成 caidan.yml.bak_20261225_gengxin。只插入，不动别的。"""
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
if 'gengxin' in want['items']:
    sys.exit('已经加过，停下')
old = 'slots: [1,2,3,5,6,7,45,46,50,52]'
if text.count(old) != 1 or list(want)[-1] != 'items':
    sys.exit('主菜单和预想的不一样，停下')
want['items']['background']['slots'].remove(50)
if any(50 in (i.get('slots') or [i['slot']]) for i in want['items'].values()):
    sys.exit('50 号格已经有东西，停下')
want['items'].update(yaml.safe_load('x:\n' + new)['x'])
text = text.replace(old, old.replace('50,', '')).rstrip('\n') + '\n' + new
if yaml.safe_load(text) != want:
    sys.exit('其他内容变了，停下')
print('检查通过')
if '--write' in sys.argv:
    shutil.copy2(f, f + '.bak_20261225_gengxin')
    with open(f + '.tmp', 'w', encoding='utf-8', newline='') as fh:
        fh.write(text.replace('\n', nl))
    os.replace(f + '.tmp', f)
    print('已写入')
