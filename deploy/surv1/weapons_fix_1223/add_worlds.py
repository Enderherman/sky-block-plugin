"""gear.yml 补上 weapon-ability-worlds（上次合并漏了）。用法：python -X utf8 add_worlds.py <gear.yml> [--write]，自动备份，只插入两行。"""
import os
import re
import shutil
import sys

ADD = ('# 重锤腾空、三叉戟落雷只在这些世界能用，改完 /sgrpg reload 生效\n'
       'weapon-ability-worlds: [shuaguai, shenyuan, ziyuan, ziyuan_nether, ziyuan_the_end, lingdi, lingdi_nether, lingdi_the_end, jianzhu, gonghui]\n')
path = sys.argv[1]
raw = open(path, 'rb').read()
nl = b'\r\n' if b'\r\n' in raw else b'\n'
if re.search(rb'^weapon-ability-worlds:', raw, re.M):
    sys.exit('已经有这一行，不用再改')
hits = list(re.finditer(rb'^shenqi-disabled-worlds:', raw, re.M))
if len(hits) != 1:
    sys.exit('找不到唯一的插入位置，停下，不要手改')
if '--write' not in sys.argv:
    sys.exit('检查通过，加 --write 写入')
bak = path + '.bak_20261223_worlds'
if not os.path.exists(bak):
    shutil.copy2(path, bak)
p = hits[0].start()
with open(path + '.tmp', 'wb') as f:
    f.write(raw[:p] + ADD.encode().replace(b'\n', nl) + raw[p:])
os.replace(path + '.tmp', path)
print('已写入，备份', bak)
