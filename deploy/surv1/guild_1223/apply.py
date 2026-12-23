"""生存一区公会增益（SG-Guild 1.2.0）配置合并。在线上文件上就地改，改前各备份一份；重复执行不会改第二遍。

用法：python -X utf8 apply.py <surv1 目录> [--check]
  --check 只检查能不能改，不写文件
改的文件：SG-Guild/config.yml、SG-Guild/messages_zh_CN.yml、zMenu/inventories/gonghui.yml、
        SG-RPG/config.yml（世界 BOSS 结算时给公会报一声）、DecentHolograms/holograms/dk_gonghui.yml
不碰 jar。SG-Title 的称号由 title.py 加。
"""
import os
import re
import shutil
import sys

SUFFIX = '.bak_20261223_guild'
HERE = os.path.dirname(os.path.abspath(__file__))
root = sys.argv[1]
check = '--check' in sys.argv
results = {}


def read(path):
    with open(path, encoding='utf-8-sig', newline='') as f:
        s = f.read()
    return s.replace('\r\n', '\n'), '\r\n' in s


def sub(s, pattern, new, what):
    """把唯一的一处换掉；已经是新内容就跳过；对不上就停。"""
    r, n = re.subn(pattern, lambda m: new, s, flags=re.M)
    if n != 1:
        raise SystemExit('停：%s 找到 %d 处，应为 1 处，什么都没写' % (what, n))
    return r


def edit(rel, fn):
    path = os.path.join(root, 'plugins', *rel.split('/'))
    old, crlf = read(path)
    new = fn(old)
    results[path] = (rel, old, new, crlf)


def guild_config(s):
    s = sub(s, r'^create-cost: .*$', 'create-cost: 38888', '创建费')
    s = sub(s, r'^  price-per-block: .*$', '  price-per-block: 5', '扩地价')
    for lv, cost, members, side in ((2, 50000, 15, 150), (3, 100000, 20, 200), (4, 150000, 25, 250), (5, 250000, 30, 300)):
        s = sub(s, r'^  - \{ level: %d,.*max-side.*$' % lv,
                '  - { level: %d, cost: %d, max-members: %d, max-side: %d }' % (lv, cost, members, side), '%d 级升级费' % lv)
    if '\nperks:' not in s:
        s = s.rstrip('\n') + '\n\n' + read(os.path.join(HERE, 'perks_weekly.yml'))[0]
    return s


def messages(s):
    return sub(s, r'（[\d,]+ 金币，送 100×100 公会地）', '（38,888 金币，送 100×100 公会地）', '帮助里的创建费')


def menu(s):
    s = sub(s, r'"&f花费 &6[\d,]+ &f金币，免费送 100×100 公会地"', '"&f花费 &638,888 &f金币，免费送 100×100 公会地"', '菜单创建费')
    s = sub(s, r'"&f每人每天一次，公会资金 &6\+[\d,]+"', '"&f每人每天一次，公会资金 &6+1,000"', '菜单签到')
    if 'guild zengyi' in s:
        return s
    if '在线满 20 分钟' not in s:
        s = sub(s, r'^( +- )"&f每人每天一次，公会资金 &6\+1,000"$',
                '        - "&f每人每天一次，公会资金 &6+1,000"\n        - "&7当天在线满 20 分钟才能签"', '签到说明')
    s = sub(s, r'"&f花公会资金升级：人数上限、公会地边长上限提高"', '"&f花公会资金升级，增益更强，公会地能扩得更大"', '升级说明')
    s = sub(s, r'slots: \[0, 1, 2, 3, 5, 6, 7, 8, 39, 41, 42, 43\]', 'slots: [0, 1, 2, 6, 7, 8, 39, 41, 42, 43]', '背景格子')
    return sub(s, r'^  home:\n    slot: 10$', read(os.path.join(HERE, 'menu_buttons.yml'))[0] + '  home:\n    slot: 10', '菜单按钮位置')


CMD = 'sgguild activity {player} worldboss 1'


def rpg(s):
    """world-boss 的 top 每一名和 join 都加一条指令。"""
    if CMD in s:
        return s
    m = re.search(r'^world-boss:\n(?:[ #].*\n|\n)*', s, re.M)
    if not m:
        raise SystemExit('停：SG-RPG 里找不到 world-boss 段，什么都没写')
    block = m.group(0)
    new, n = re.subn(r'^(    - \{ gold: .*commands: \[.*)\] \}$', lambda x: '%s, "%s"] }' % (x.group(1), CMD), block, flags=re.M)
    new, k = re.subn(r'^(  join:\n    gold: .*\n    rank-exp: .*\n)', lambda x: '%s    commands: ["%s"]\n' % (x.group(1), CMD), new, flags=re.M)
    if n != 3 or k != 1 or new.count('commands:') != 4:
        raise SystemExit('停：world-boss 奖励格式和预期不一样（前三名 %d、参与 %d），什么都没写' % (n, k))
    return s.replace(block, new)


def hologram(s):
    if 'sgguild_champion' in s:
        return s
    return sub(s, r"^  - content: '&f公会一起建城 · &e/g create 名字'$",
               "  - content: '&f公会一起建城 · &e/g create 名字'\n  - content: '&f上周最强公会：&6%sgguild_champion%'", '公会悬浮字')


edit('SG-Guild/config.yml', guild_config)
edit('SG-Guild/messages_zh_CN.yml', messages)
edit('zMenu/inventories/gonghui.yml', menu)
edit('SG-RPG/config.yml', rpg)
edit('DecentHolograms/holograms/dk_gonghui.yml', hologram)

for path, (rel, old, new, crlf) in results.items():
    if old == new:
        print('没变', rel)
        continue
    if check:
        print('要改', rel)
        continue
    if not os.path.exists(path + SUFFIX):
        shutil.copy2(path, path + SUFFIX)
    with open(path, 'w', encoding='utf-8', newline='') as f:
        f.write(new.replace('\n', '\r\n') if crlf else new)
    print('改好', rel)
