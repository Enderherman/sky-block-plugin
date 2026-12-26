# -*- coding: utf-8 -*-
"""9F、10F 材料回收价上调（用户 2026-12-26 定要调高）。

python -X utf8 apply.py <服务端>/plugins/SG-Shop/recycle.yml [--write]
只改霜魄、星辉碎片两行 price，别的一个字节不动；不带 --write 只看不写。
改完在控制台执行 sgshop reload，不用重启。
"""
import re
import sys

PRICES = {'loot_shuangpo': (20, 45), 'loot_xinghui': (25, 50)}

path = sys.argv[1]
with open(path, 'rb') as f:
    data = f.read()
for key, (old, new) in PRICES.items():
    pattern = rb'(?m)^(  %s:\r?\n(?:    [^\r\n]*\r?\n)*?    price: )%d(?=\r?\n)' % (key.encode(), old)
    data, count = re.subn(pattern, lambda m: m.group(1) + str(new).encode(), data)
    if count != 1:
        sys.exit(f'{key}：没找到旧价 {old}（{count} 处），什么都没改')
    print(f'{key}: {old} -> {new}')
if '--write' in sys.argv:
    with open(path, 'wb') as f:
        f.write(data)
    print('已写入')
