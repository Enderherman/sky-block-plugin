"""空岛一区：公会增益、公会周目标、每日委托、每周大单的配置合并。就地改，改前各备份一份；重复执行不会改第二遍。

用法：python -X utf8 apply.py <sky1 目录> [--check] [--menu]
  --check 只检查能不能改，不写文件
  --menu  连菜单一起改（zMenu 的 gonghui.yml、caidan.yml）。用户同意菜单排布以后才带这个参数
要在停服时执行：Challenges 的 config.yml 关服时会被插件写回。
不碰 jar 和数据库：关掉旧每日委托用 close_old_daily.sql；称号用 title.py。
"""
import os
import re
import shutil
import sys

SUFFIX = '.bak_20261223_guild_daily'
HERE = os.path.dirname(os.path.abspath(__file__))
args = [a for a in sys.argv[1:] if not a.startswith('--')]
if len(args) != 1:
    raise SystemExit(__doc__)
root = args[0]
check = '--check' in sys.argv
results = {}


def read(path):
    with open(path, encoding='utf-8-sig', newline='') as f:
        s = f.read()
    return s.replace('\r\n', '\n'), '\r\n' in s


def part(name):
    return read(os.path.join(HERE, name))[0]


def sub(s, pattern, new, what):
    """把唯一的一处换掉；对不上就停。"""
    r, n = re.subn(pattern, lambda m: new, s, flags=re.M)
    if n != 1:
        raise SystemExit('停：%s 找到 %d 处，应为 1 处，什么都没写' % (what, n))
    return r


def edit(rel, fn):
    path = os.path.join(root, 'plugins', *rel.split('/'))
    old, crlf = read(path)
    results[path] = (rel, old, fn(old), crlf)


def copy_new(name):
    """SG-Quest 的三个文件：空岛原来没装，直接放新的；已经有就不覆盖。"""
    path = os.path.join(root, 'plugins', 'SG-Quest', name)
    if not os.path.exists(path):
        results[path] = ('SG-Quest/' + name, None, part('SG-Quest/' + name), False)


def guild_config(s):
    s = sub(s, r'^create-cost: .*$', 'create-cost: 68888', '创建费')
    s = sub(s, r'^  price-per-block: .*$', '  price-per-block: 8', '扩地价')
    for lv, cost, members, side in ((2, 80000, 15, 200), (3, 160000, 20, 300), (4, 250000, 25, 400), (5, 400000, 30, 500)):
        s = sub(s, r'^  - \{ level: %d,.*max-side.*$' % lv,
                '  - { level: %d, cost: %d, max-members: %d, max-side: %d }' % (lv, cost, members, side), '%d 级升级费' % lv)
    if '\nperks:' not in s:
        s = s.rstrip('\n') + '\n\n' + part('perks_weekly.yml')
    return s


def messages(s):
    s = sub(s, r'<gray>创建公会（[^）]*）', '<gray>创建公会（68,888 金币，送 50×50 公会岛）', '帮助里的创建费')
    if '/g zengyi' in s:
        return s
    line = '  <yellow>/g notice <内容></yellow>'
    if s.count(line) != 1:
        raise SystemExit('停：公会帮助里找不到公告那一行，什么都没写')
    return s.replace(line, '  <yellow>/g zengyi</yellow> <gray>公会增益 · <yellow>/g zhou</yellow> <gray>本周公会目标 · '
                           '<yellow>/g yan</yellow> <gray>摆公会宴\n' + line)


CMD = 'sgguild activity {player} worldboss 1'


def rpg(s):
    """世界 BOSS 结算时给公会报一声：top 每一名和 join 都加一条指令。"""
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


def challenges(s):
    """不然停用的旧每日委托还会照样显示给玩家。"""
    return sub(s, r'^  undeployed-view-mode: .*$', '  undeployed-view-mode: HIDDEN', 'Challenges 停用任务的显示方式')


def menu_guild(s):
    s = sub(s, r'"&f花费 &6[\d,]+ &f金币，免费送 50×50 公会岛"', '"&f花费 &668,888 &f金币，免费送 50×50 公会岛"', '菜单创建费')
    if 'guild zengyi' in s:
        return s
    s = sub(s, r'^        - "&f每人每天一次，公会资金 &6\+1,?000"$',
            '        - "&f每人每天一次，公会资金 &6+1,000"\n        - "&7当天在线满 20 分钟才能签"', '菜单签到')
    s = sub(s, r'"&f花公会资金升级：人数上限、公会岛边长上限提高"', '"&f花公会资金升级，增益更强，公会岛能扩得更大"', '升级说明')
    s = sub(s, r'slots: \[0, 1, 2, 3, 5, 6, 7, 8, 39, 41, 42, 43\]', 'slots: [0, 1, 2, 6, 7, 8, 39, 41, 42, 43]', '背景格子')
    return sub(s, r'^  home:\n    slot: 10$', part('menu_gonghui.yml') + '  home:\n    slot: 10', '菜单按钮位置')


def menu_main(s):
    if '"weituo zhou"' in s:
        return s
    m = re.search(r'^  background:\n    slots: \[([\d, ]+)\]$', s, re.M)
    slots = [int(x) for x in m.group(1).split(',')] if m else []
    if 46 not in slots or 47 not in slots:
        raise SystemExit('停：主菜单 46、47 格不是空的，什么都没写')
    s = s.replace(m.group(0), '  background:\n    slots: [%s]' % ','.join(str(x) for x in slots if x not in (46, 47)))
    return sub(s, r'^  close:\n    slot: 53$', part('menu_caidan.yml') + '  close:\n    slot: 53', '主菜单按钮位置')


edit('SG-Guild/config.yml', guild_config)
edit('SG-Guild/messages_zh_CN.yml', messages)
edit('SG-RPG/config.yml', rpg)
edit('BentoBox/addons/Challenges/config.yml', challenges)
for name in ('config.yml', 'daily.yml', 'quests.yml'):
    copy_new(name)
if '--menu' in sys.argv:
    edit('zMenu/inventories/gonghui.yml', menu_guild)
    edit('zMenu/inventories/caidan.yml', menu_main)

for path, (rel, old, new, crlf) in results.items():
    if old == new:
        print('没变', rel)
        continue
    if check:
        print('要放' if old is None else '要改', rel)
        continue
    if old is None:
        os.makedirs(os.path.dirname(path), exist_ok=True)
    elif not os.path.exists(path + SUFFIX):
        shutil.copy2(path, path + SUFFIX)
    with open(path, 'w', encoding='utf-8', newline='') as f:
        f.write(new.replace('\n', '\r\n') if crlf else new)
    print('放好' if old is None else '改好', rel)
