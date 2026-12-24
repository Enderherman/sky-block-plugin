"""给地图数据包的 @a 加守卫 tag=<tag>：只作用于在这张图里的玩家（SG-Mini 打的标签）。"""
import os, re, sys
root, tag = sys.argv[1], sys.argv[2]
n = 0
for dp, _, fs in os.walk(root):
    for f in fs:
        if not f.endswith('.mcfunction'): continue
        p = os.path.join(dp, f); s = open(p, encoding='utf-8').read()
        t = re.sub(r'@a\[', f'@a[tag={tag},', s)
        t = re.sub(r'@a(?![\[\w])', f'@a[tag={tag}]', t)
        if t != s:
            open(p, 'w', encoding='utf-8').write(t); n += 1
print('patched files', n)
# @e 不带坐标条件会选中所有世界的实体：加 distance=0.. 限制在当前世界
m = 0
for dp, _, fs in os.walk(root):
    for f in fs:
        if not f.endswith('.mcfunction'): continue
        p = os.path.join(dp, f); s = open(p, encoding='utf-8').read()
        def fix(mo):
            inner = mo.group(1)
            if re.search(r'(^|,)\s*(distance|x|y|z|dx|dy|dz)\s*=', inner): return mo.group(0)
            return '@e[' + inner + ',distance=0..]'
        t = re.sub(r'@e\[([^\]]*)\]', fix, s)
        t = re.sub(r'@e(?![\[\w])', '@e[distance=0..]', t)
        if t != s: open(p, 'w', encoding='utf-8').write(t); m += 1
print('patched @e files', m)
# 地图菜单里切换原版侧边栏会和 TAB 侧边栏打架：去掉 setdisplay sidebar
k = 0
for dp, _, fs in os.walk(root):
    for f in fs:
        if not f.endswith('.mcfunction'): continue
        p = os.path.join(dp, f); s = open(p, encoding='utf-8').read()
        t = '\n'.join(('#sg ' + l) if 'setdisplay sidebar' in l else l for l in s.split('\n'))
        if t != s: open(p, 'w', encoding='utf-8').write(t); k += 1
print('sidebar files', k)
