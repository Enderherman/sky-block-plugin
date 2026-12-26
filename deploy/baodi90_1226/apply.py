"""抽奖改成 90 次保底、80 次后头奖概率翻倍（SG-Choujiang 1.2.0），三个区一起。
用法：python -X utf8 -I apply.py <dev 目录> [--write]，要用装了 PyYAML 的 Python。对不上就不改，写前备份。
存档 state.yml 不动，抽过的次数照旧。写完控制台 zm reload；新概率要重启各区才生效。"""
import filecmp
import glob
import os
import shutil
import sys

import yaml

HERE = os.path.dirname(os.path.abspath(__file__))
DEV = sys.argv[1]
JAR = os.path.join(HERE, 'bin', 'SG-Choujiang-1.2.0.jar')
LOG = os.path.join(HERE, 'updates', '2026-12-26-baodi90.yml')
RULE = '# 抽满 rise-after 次还没出，后面每次的头奖概率乘 rise-times，到第 pity 次必出\nrise-after: 80\nrise-times: 2\npity: 90\n'
texts, copies = [], []


def edit(path, old, new, change):
    raw = open(path, encoding='utf-8', newline='').read()
    nl = '\r\n' if '\r\n' in raw else '\n'
    text = raw.replace('\r\n', '\n')
    want = yaml.safe_load(text)
    if text.count(old) != 1:
        sys.exit(path + ' 里找不到要改的地方，停下：' + old)
    change(want)
    text = text.replace(old, new)
    if yaml.safe_load(text) != want:
        sys.exit(path + ' 其他内容变了，停下')
    texts.append((path, text.replace('\n', nl)))


def swap(old, new):
    """整份 YAML 里把这句话换掉。"""
    def walk(o):
        for k, v in list(o.items() if isinstance(o, dict) else enumerate(o)):
            if isinstance(v, str):
                o[k] = v.replace(old, new)
            elif isinstance(v, (dict, list)):
                walk(v)
    return walk


for zone in ('surv1', 'sky1', 'acid1'):
    p = os.path.join(DEV, zone, 'plugins')
    jars = glob.glob(os.path.join(p, 'SG-Choujiang*.jar'))
    if len(jars) != 1:
        sys.exit(zone + ' 的 SG-Choujiang jar 不是正好一个，停下')
    for dst in (os.path.join(p, 'update', os.path.basename(jars[0])), os.path.join(p, 'SG-Gengxin', 'updates', os.path.basename(LOG))):
        if os.path.exists(dst):
            sys.exit(dst + ' 已经存在，停下')
        copies.append((JAR if dst.endswith('.jar') else LOG, dst))
    edit(os.path.join(p, 'SG-Choujiang', 'config.yml'), '\npity: 50\n', '\n' + RULE,
         lambda y: y.update({'pity': 90, 'rise-after': 80, 'rise-times': 2}))
    old, new = '&f头奖每次 &e1%&f，抽满 &e50 &f次必出', '&f头奖每次 &e1%&f，80 次后 &e2%&f，抽满 &e90 &f次必出'
    edit(os.path.join(p, 'zMenu', 'inventories', 'caidan.yml'), old, new, swap(old, new))
    # 以前的更新日志里写的 50 次也改掉，免得回来的玩家看到两种说法
    old, new = '每次 1%，抽满 50 次必出', '每次 1%，80 次后翻倍，抽满 90 次必出'
    logs = [f for f in glob.glob(os.path.join(p, 'SG-Gengxin', 'updates', '*.yml')) if old in open(f, encoding='utf-8').read()]
    if len(logs) != 1:
        sys.exit(zone + ' 写着 50 次的更新日志有 %d 份，应该 1 份，停下' % len(logs))
    edit(logs[0], old, new, swap(old, new))

print('检查通过，要改：', *[f for f, _ in texts], '要放：', *[d for _, d in copies], sep='\n  ')
if '--write' not in sys.argv:
    sys.exit()
bak = os.path.join(DEV, '_build', 'baodi90_1226', 'bak')
saves = [f for f, _ in texts] + [os.path.join(os.path.dirname(os.path.dirname(d)), os.path.basename(d)) for s, d in copies if s == JAR] \
    + glob.glob(os.path.join(DEV, '*', 'plugins', 'SG-Choujiang', 'state.yml'))
for f in saves:
    to = os.path.join(bak, os.path.relpath(f, DEV))
    os.makedirs(os.path.dirname(to), exist_ok=True)
    shutil.copy2(f, to)
for f, text in texts:
    with open(f + '.tmp', 'w', encoding='utf-8', newline='') as fh:
        fh.write(text)
    os.replace(f + '.tmp', f)
for src, dst in copies:
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    shutil.copyfile(src, dst)
    if not filecmp.cmp(src, dst, shallow=False):
        sys.exit(dst + ' 复制不完整')
print('已写入，备份在', bak)
