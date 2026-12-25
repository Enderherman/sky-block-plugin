# -*- coding: utf-8 -*-
"""尖塔小怪的掉落全部吃抢夺（用户 12-24 21:02）。
python -X utf8 looting.py <surv1 的 plugins 目录> [--write]
放完执行：mm reload、sgpve reload、zm reload、decentholograms reload

只动 1F~10F 小怪的掉落表里固定概率的行；精英、首领、经验不动，已经吃抢夺的行（SG_LT*）不动。
没有抢夺时概率不变；抢夺 I/II/III：原来 40% 以上的 +15/+30/+40 个百分点（和 1F~6F 专属战利品同一套），
低于 40% 的 ×1.4/×1.8/×2。重复跑不会再改。菜单、悬浮字、图鉴里写死的概率一起改。
"""
import glob, os, re, sys

CONDS = ['hasenchantment{e=LOOTING} false', 'hasenchantment{e=LOOTING;l=1to1} true',
         'hasenchantment{e=LOOTING;l=2to2} true', 'hasenchantment{e=LOOTING;l=>2} true']
FILES = ['shengguang_ta.yml', 'shengguang_ta910.yml']
MARK = '# ---------- 固定概率改吃抢夺的子表（looting.py 生成） ----------\n'


def tiers(p):
    if p >= 0.4:
        r = [p, p + .15, p + .30, p + .40]
    else:
        r = [p, p * 1.4, p * 1.8, p * 2]
    return [min(1, round(x + 1e-9, 2)) for x in r]


def patch(text, tag):
    out, need, table = [], {}, None
    for line in text.splitlines(keepends=True):
        m = re.match(r'(\S+):\s*$', line)
        if m:
            table = m.group(1)
        small = table and re.match(r'SG_T_Drop_SG_T\d+_(?!JY$)', table)
        d = re.match(r'  - ([A-Z]\w+) (\d+(?:-\d+)?) (0?\.\d+)\s*$', line)
        if small and d and not d.group(1).startswith('SG_LT'):
            item, amount, p = d.group(1), d.group(2), float(d.group(3))
            name = f"SG_LT_{tag}_{item}_{amount.replace('-', 'to')}_{round(p * 100)}"
            need[name] = (item, amount, p)
            out += [f'  - {name}_{i} 1 1\n' for i in range(4)]
        else:
            out.append(line)
    if not need:
        return text, {}
    s = ''.join(out).rstrip('\n') + '\n\n' + MARK
    for name, (item, amount, p) in need.items():
        for i, x in enumerate(tiers(p)):
            s += f'{name}_{i}:\n  TriggerConditions:\n  - {CONDS[i]}\n  Drops:\n  - {item} {amount} {x:g}\n\n'
    return s.replace('概率固定，不吃抢夺', '小怪吃抢夺，精英和首领固定'), need


TEXT = {'进阶徽记 15%': '30%', '进阶徽记 25%': '50%', '深渊之核 8%': '16%',
        '霜魄 50%': '90%', '星辉碎片 50%': '90%', '圣光徽记 5%': '10%'}


def patch_text(text):
    out, n = [], 0
    for line in text.splitlines(keepends=True):
        new = line
        for old, top in TEXT.items():
            new = re.sub(re.escape(old) + r'(?!~)', f'{old}~{top}', new)
        if new != line:  # 说明加在这一段文字的末尾（引号前）
            new = re.sub(r'(~\d+%)(?=["\'])', r'\1（看抢夺）', new)
            n += 1
        out.append(new)
    return ''.join(out), n


def save(path, text):
    if '--write' in sys.argv:
        with open(path, 'w', encoding='utf-8', newline='') as h:
            h.write(text)


def load(path):
    return open(path, encoding='utf-8', newline='').read()


if __name__ == '__main__':
    root = sys.argv[1]
    for f, tag in zip(FILES, 'AB'):
        path = os.path.join(root, 'MythicMobs', 'DropTables', f)
        new, need = patch(load(path).replace('\r\n', '\n'), tag)
        for item, amount, p in need.values():
            print(f, item, amount, ' / '.join(f'{x:.0%}' for x in tiers(p)))
        print(f, f'改 {len(need)} 种')
        if need:
            save(path, new)
    texts = [os.path.join(root, 'zMenu', 'inventories', 'ta.yml'), os.path.join(root, 'SG-PvE', 'config.yml')]
    texts += sorted(glob.glob(os.path.join(root, 'DecentHolograms', 'holograms', 'shuaguai_ta*.yml')))
    for path in texts:
        new, n = patch_text(load(path))
        if n:
            print(os.path.basename(path), f'改 {n} 行文字')
            save(path, new)
    print('已写' if '--write' in sys.argv else '只看，没写')
