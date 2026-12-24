# 用法：python3 改插件配置.py <SG-RPG config.yml> <SG-PvE config.yml>
# 不覆盖原文件，在旁边写出 *-新.yml，并打印改了哪些行。
import re, sys

NAMES = {'SG_T5_AnYing': '苍白窥伺者', 'SG_T5_WenYi': '腐沼弓手', 'SG_T6_YingWei': '深渊矛兵', 'SG_T6_ShuShi': '焦骸射手',
         'SG_T6_JY': '深渊骑兵长', 'SG_T7_XingZhe': '裂隙铁傀儡', 'SG_T7_JY': '风暴之眼', 'SG_T8_WeiShi': '王座斧卫'}
COLOR = {'SG_T5_AnYing': '&8', 'SG_T5_WenYi': '&2', 'SG_T6_YingWei': '&5', 'SG_T6_ShuShi': '&6', 'SG_T6_JY': '&d&l', 'SG_T7_XingZhe': '&d',
         'SG_T7_JY': '&d&l', 'SG_T8_WeiShi': '&6'}
CODEX = {
    'SG_T5_AnYing': (80, 12, '暗影残刃、进阶徽记 3%'), 'SG_T5_WenYi': (70, 0, '瘟疫药渣、进阶徽记 3%'), 'SG_T5_JY': (300, 0, '进阶徽记 ×2、深渊之核 10%'),
    'SG_T6_YingWei': (100, 12, '暗影残刃/掠夺者徽章 任一 ×2、进阶徽记 4%'), 'SG_T6_ShuShi': (95, 0, '熔火余烬/瘟疫药渣 任一 ×2、进阶徽记 4%'),
    'SG_T6_JY': (250, 20, '进阶徽记 ×3、深渊之核 20%'),
    'SG_T7_XingZhe': (120, 14, '暗影残刃/熔火余烬/瘟疫药渣/掠夺者徽章 任一 ×3、进阶徽记 6%'), 'SG_T7_LieXi': (130, 0, '进阶徽记 15%'),
    'SG_T7_JY': (600, 0, '进阶徽记 ×3、深渊之核 50%'),
    'SG_T8_WeiShi': (175, 18, '深渊之核 8%、进阶徽记 8%'), 'SG_T8_FaShi': (175, 0, '进阶徽记 25%'), 'SG_T8_JY': (700, 32, '深渊之核、进阶徽记 ×2'),
    'SG_T4_Boss_RongYu': (None, None, '进阶徽记 ×6、熔火余烬、掠夺者徽章'),
    'SG_T6_Boss_ShenYuan': (4000, 22, '深渊之核 3~5、进阶徽记 ×4 起'), 'SG_T8_Boss_WangZuo': (6000, 40, '深渊之核 6~10、王者精华、进阶徽记 ×5'),
    'SG_World_DuoLuo': (10000, 30, '按伤害排名发金币、深渊之核和进阶徽记'),
}
GOBLIN = {4: '["SG_YuJin 3-6", "SG_HuiZhang 3-6", "SG_HuiJi_JJ 2-4"]',
          5: '["SG_CanRen 3-6", "SG_YaoZha 3-6", "SG_HuiJi_JJ 2-4"]',
          6: '["SG_CanRen 3-6", "SG_HuiZhang 3-6", "SG_YuJin 3-6", "SG_YaoZha 3-6", "SG_HuiJi_JJ 2-4"]',
          7: '["SG_CanRen 3-6", "SG_YuJin 3-6", "SG_YaoZha 3-6", "SG_HuiZhang 3-6", "SG_HuiJi_JJ 2-4", "SG_ShenYuanHe 1"]',
          8: '["SG_ShenYuanHe 1-2", "SG_HuiJi_JJ 2-4"]'}


def edit(path, fn):
    lines = open(path, encoding='utf-8').read().split('\n')
    out = []
    for i, l in enumerate(lines):
        n = fn(l)
        if n != l: print(f'  第 {i + 1} 行\n    - {l.strip()}\n    + {n.strip()}')
        out.append(n)
    newp = re.sub(r'\.ya?ml$', '', path) + '-新.yml'
    open(newp, 'w', encoding='utf-8').write('\n'.join(out))
    print(f'写出 {newp}\n')
    return out

def rpg(l):
    m = re.match(r'(\s+)(SG_T\d_\w+?)_([NSWE]): \{ name: [^,]+,(.*)$', l)
    if m and m.group(2) in NAMES:
        return f'{m.group(1)}{m.group(2)}_{m.group(3)}: {{ name: {NAMES[m.group(2)]},{m.group(4)}'
    m = re.match(r'(\s+- \{ gold: (\d+), rank-exp: \d+, commands: \["mm items give \{player\} SG_ShenYuanHe (\d)")\] \}$', l)
    if m:
        jj = {'4': 6, '2': 4, '1': 3}.get(m.group(3))
        if jj: return f'{m.group(1)}, "mm items give {{player}} SG_HuiJi_JJ {jj}"] }}'
    if re.match(r'\s+rank-exp: 100$', l) and rpg.after_join:
        rpg.after_join = False
        ind = re.match(r'(\s+)', l).group(1)
        return l + f'\n{ind}commands: ["mm items give {{player}} SG_HuiJi_JJ 1"]'
    if re.match(r'\s+join:\s*$', l): rpg.after_join = True
    return l
rpg.after_join = False

def pve(l):
    m = re.match(r'(\s+)(\d): \[.*\]\s*$', l)
    if m and pve.in_goblin and int(m.group(2)) in GOBLIN:
        return f'{m.group(1)}{m.group(2)}: {GOBLIN[int(m.group(2))]}'
    if re.match(r'\s+goblin-loot:', l): pve.in_goblin = True
    elif re.match(r'\S', l) or re.match(r'  \S', l): pve.in_goblin = False
    m = re.match(r'(.*name: ")击杀 (\d+) 只([^（"]+)(（\dF[^"]*"), mobs: \[(\w+)\](.*)$', l)
    if m and m.group(5) in NAMES:
        return f'{m.group(1)}击杀 {m.group(2)} 只{NAMES[m.group(5)]}{m.group(4)}, mobs: [{m.group(5)}]{m.group(6)}'
    m = re.match(r'(\s+)(\w+): \{ name: "([^"]*)", hp: (\d+), damage: (\d+), drops: "[^"]*" \}(.*)$', l)
    if m and m.group(2) in CODEX:
        hp, dmg, dr = CODEX[m.group(2)]
        name = COLOR[m.group(2)] + NAMES[m.group(2)] if m.group(2) in NAMES else m.group(3)
        return f'{m.group(1)}{m.group(2)}: {{ name: "{name}", hp: {hp if hp else m.group(4)}, damage: {dmg if dmg is not None else m.group(5)}, drops: "{dr}" }}{m.group(6)}'
    return l
pve.in_goblin = False

if __name__ == '__main__':
    print('== SG-RPG =='); edit(sys.argv[1], rpg)
    print('== SG-PvE =='); edit(sys.argv[2], pve)
