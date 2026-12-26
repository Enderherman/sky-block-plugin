"""生存一区 12-26：把漏写的条件、地点、时间和上限补进说明。只改文字，不改数值。
用法：python -X utf8 -I apply.py <dev 目录> [--write]，要用装了 PyYAML 的 Python。对不上就整个不动，写前备份。
"""
import datetime
import filecmp
import glob
import os
import shutil
import sys

import yaml

HERE = os.path.dirname(os.path.abspath(__file__))
DEV = sys.argv[1]
P = os.path.join(DEV, 'surv1', 'plugins')
# 说明：文件 -> [(原文, 新文)]，每处都必须正好出现一次
TEXT = {
    'SG-Yu/config.yml': [(
        "    text: ['地下深处、看不到天的水。', '鱼钩会带上矿物，极少数时候有宝石。']\n",
        "    text: ['鱼钩落在 Y 50 以下、完全照不到天光的水里才算。', '鱼钩会带上矿物，极少数时候有宝石，', '宝石每人每天最多 2 颗。']\n")],
    'SG-Quest/config.yml': [(
        '      - "&f掉的是杀戮尖塔战利品，&e/dh &f能换装备"\n      - ""\n      - "&e左键：看野外图鉴，集齐一行有奖励"\n      - "&e右键：传到正在发生的陨石或空投附近"\n',
        '      - "&f掉的是杀戮尖塔战利品，&e/dh &f能换装备"\n      - ""\n'
        '      - "&f精英：在资源世界走动，每 5~8 分钟遇到一只"\n      - "&7白天地面上少一半，三分钟没挪动就不来"\n'
        '      - "&f随机事件：每 35~55 分钟一次"\n      - "&f陨石、空投：每 1~2 小时一次，全服报坐标"\n'
        '      - "&7打精英和随机事件，伤害占到一成以上才有份"\n      - ""\n'
        '      - "&e左键：看野外图鉴，集齐一行有奖励"\n      - "&e右键：传到正在发生的陨石或空投附近，每次只能传一回"\n')],
    'SG-Yewai/config.yml': [
        ('（有的只在雪原、沼泽、黑森林出现）', '（霜骨射手只在雪地、针叶林；瘟疫女巫只在沼泽、丛林、黑森林、苍白之园）'),
        ('（有的只在 0 层以下出现）', '（幽影剑客、幽匿猎手只在 Y 0 以下）')],
    'zMenu/inventories/caidan.yml': [
        ('        - "&f每 5 层一个首领，倒下就结束，按层数发奖"\n',
         '        - "&f每 5 层一个首领，倒下就结束，按层数发奖"\n        - "&f同一层每天第一次打过才给全奖，凌晨 4 点重新算"\n'),
        ('        - "&f连续签到越久奖励越多（最多 30 天）"\n',
         '        - "&f连续签到越久奖励越多（最多 30 天）"\n        - "&f每天 0 点换日，断一天从第 1 天重新算"\n'),
        ('        - "&f书院里的满级附魔台，无需青金石"\n', '        - "&f书院里的满级附魔台，无需青金石，经验照常扣"\n'),
        ('        - "&f接任务，打指定的怪拿额外奖励"\n',
         '        - "&f接任务，打指定的怪拿额外奖励"\n        - "&f每天 3 个日常，0 点刷新；每周 1 个周常，周一刷新"\n'),
        ('        - "&f主城南边的竞技场，只有场内能 PVP"\n',
         '        - "&f主城南边的竞技场，只有场内能 PVP"\n        - "&f打过架要等 10 秒才能传送走"\n'),
        ('        - "&f挖矿、砍树、钓鱼、打怪都会涨技能等级"\n',
         '        - "&f挖矿、砍树、钓鱼、打怪都会涨技能等级"\n        - "&f能升到几级看军衔，输入 /rank 查看"\n'),
        ('        - "&f在不同的水里钓，好处不一样"\n',
         '        - "&f在不同的水里钓，好处不一样"\n        - "&f资源世界加成给满，领地、地皮、主城减半"\n'),
        ('每周一起能领 1 张券"\n', '每周一起能领 1 张券（要在本区玩满 5 小时）"\n')],
}
# 以前的更新日志：按原句找文件
LOGS = [
    ('地下溶洞能带上矿物。资源世界加成给满，别的世界减半。', '地下溶洞（Y 50 以下、照不到天光）能带上矿物，偶尔有宝石。资源世界加成给满，别的世界减半；三格内连钓 30 分钟加成会停，挪几步就恢复。'),
    ('每周送一张券，还有', '每周送一张券（要玩满 5 小时），还有'),
    ('每日委托和钓鱼大赛。', '每日委托和钓鱼大赛。主城、深渊之塔里不生效，对世界 BOSS 和玩家不加伤害。'),
]
JARS = {'SG-Quest': 'SG-Quest-1.7.3.jar', 'SG-Abyss': 'SG-Abyss-1.0.10.jar', 'SG-Choujiang': 'SG-Choujiang-1.2.1.jar'}


def stop(s):
    sys.exit(s + '，停下，什么都没改')


for old, new in LOGS:
    hit = [f for f in glob.glob(os.path.join(P, 'SG-Gengxin', 'updates', '*.yml')) if old in open(f, encoding='utf-8').read()]
    if len(hit) != 1:
        stop('更新日志里「%s」有 %d 份，应该 1 份' % (old, len(hit)))
    TEXT.setdefault(os.path.relpath(hit[0], P), []).append((old, new))


def shape(o, path=()):
    """除了文字，其余都要和原来一样：把字符串和纯文字列表换成占位。"""
    if isinstance(o, dict):
        return {k: shape(v, path + (k,)) for k, v in o.items()}
    if isinstance(o, list):
        return 'TEXT' if o and all(isinstance(x, str) for x in o) and path[-1] in ('lore', 'text') else [shape(x, path + (i,)) for i, x in enumerate(o)]
    return 'TEXT' if isinstance(o, str) and path[-1] in ('hint', 'text') else o


out = {}
for rel, reps in TEXT.items():
    f = os.path.join(P, rel)
    raw = open(f, encoding='utf-8', newline='').read()
    text = old_text = raw.replace('\r\n', '\n')
    for old, new in reps:
        if text.count(old) != 1:
            stop('%s 里这句有 %d 处，应该 1 处：%s' % (rel, text.count(old), old))
        text = text.replace(old, new)
    if shape(yaml.safe_load(text)) != shape(yaml.safe_load(old_text)):
        stop(rel + ' 除了文字还有别的变了')
    out[f] = text.replace('\n', '\r\n') if '\r\n' in raw else text

copies = []
for name, jar in JARS.items():
    live = glob.glob(os.path.join(P, name + '-*.jar'))
    if len(live) != 1:
        stop(name + ' 的 jar 不是正好一个')
    dst = os.path.join(P, 'update', os.path.basename(live[0]))
    if os.path.exists(dst):
        stop(dst + ' 已经存在')
    copies.append((os.path.join(HERE, 'bin', jar), live[0], dst))
note = os.path.join(P, 'SG-Gengxin', 'updates', '2026-12-26-rongdong.yml')
if os.path.exists(note):
    stop(note + ' 已经存在')

print('检查通过，要改：', *out, '要放：', *[d for _, _, d in copies], note, sep='\n  ')
if '--write' not in sys.argv:
    sys.exit()
bak = os.path.join(DEV, '_build', 'shuoming_1226', 'bak')
for f in list(out) + [live for _, live, _ in copies]:
    to = os.path.join(bak, os.path.relpath(f, DEV))
    os.makedirs(os.path.dirname(to), exist_ok=True)
    shutil.copy2(f, to)
for f, text in out.items():
    with open(f + '.tmp', 'w', encoding='utf-8', newline='') as fh:
        fh.write(text)
    os.replace(f + '.tmp', f)
for src, _, dst in copies:
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    shutil.copyfile(src, dst)
    if not filecmp.cmp(src, dst, shallow=False):
        sys.exit(dst + ' 复制不完整')
now = datetime.datetime.now(datetime.timezone(datetime.timedelta(hours=8))).strftime('%Y-%m-%d %H:%M')
with open(os.path.join(HERE, 'updates', os.path.basename(note)), encoding='utf-8') as fh:
    text = fh.read().replace('@TIME@', now)
with open(note, 'w', encoding='utf-8', newline='') as fh:
    fh.write(text)
print('已写入，备份在', bak)
