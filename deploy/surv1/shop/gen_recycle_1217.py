#!/usr/bin/env python3
"""以 recycle-线上-1217.yml 为底生成 recycle.yml（价格按 挖矿探险定价方案-1217-用户改.md）。
纯文本改，保留原注释、顺序和格式。用法：python3 gen_recycle_1217.py 输入 输出"""
import re
import sys

src, dst = sys.argv[1], sys.argv[2]
text = open(src, encoding='utf-8', newline='').read()
nl = '\r\n' if '\r\n' in text else '\n'
lines = text.split(nl)

# ---------- 价格（组名 -> 新价） ----------
PRICE = {
    # 挂机降价
    'lodestone': 5, 'rotten_flesh': 0.4, 'bone': 0.5, 'string': 0.5, 'spider_eye': 1, 'gunpowder': 1,
    'arrow': 0.5, 'tipped_arrow': 1, 'slime_ball': 2, 'magma_cream': 2,
    'blaze_rod': 8, 'blaze_powder': 4, 'prismarine_shard': 2, 'prismarine_crystals': 2,
    'shulker_shell': 25, 'wither_skull': 400, 'nether_star': 1500, 'sniffer_egg': 20,
    'cobweb': 1, 'tnt': 12, 'froglight': 0.5, 'cod': 1, 'salmon': 1,
    'sugar_cane': 0.5, 'bamboo': 0.1, 'cactus': 0.3, 'kelp': 0.3,
    'pumpkin': 0.3, 'melon': 0.3, 'melon_slice': 0.05,
    'wheat': 0.4, 'beetroot': 0.4, 'carrot': 0.2, 'potato': 0.2,
    'chorus_fruit': 0.3, 'popped_chorus': 0.3, 'purpur': 0.3,
    'amethyst': 2, 'clay': 1, 'iron': 1, 'gold': 1, 'lapis': 2,
    # 石头
    'cobblestone': 0.1, 'stone': 0.2, 'smooth_stone': 0.3, 'basalt': 0.2, 'netherrack': 0.1,
    'sand': 0.1, 'flint': 0.2, 'stone_variants': 0.2, 'blackstone': 0.2, 'end_stone': 0.2,
    'soul_sand': 0.2, 'sandstone': 0.5, 'stone_bricks': 0.2, 'polished_stone': 0.2,
    'tuff_family': 0.2, 'stone_brick_variants': 0.2, 'chiseled_stone_bricks': 0.2,
    'mossy_cobblestone': 0.25, 'cobbled_deepslate': 0.3, 'deepslate': 0.4,
    # 防倒挂
    'nether_brick': 0.2, 'nether_bricks': 1, 'ender_eye': 3, 'fermented_spider_eye': 4,
    'end_rod': 2, 'golden_apple': 9, 'netherite': 1200,

    'ancient_debris': 300, 'netherite_scrap': 300,
    # 探险
    'saddle': 20, 'name_tag': 50, 'enchanted_golden_apple': 600,
    'horse_armor_iron': 500, 'horse_armor_gold': 750, 'horse_armor_diamond': 1000,
    'heart_of_the_sea': 800, 'echo_shard': 200, 'smithing_templates': 80,
    'pottery_sherds': 50, 'rare_discs': 150, 'netherite_upgrade_template': 140,
    'heavy_core': 400, 'elytra': 1000,
}
# 从原组里拿掉的物品（挪到新组）
REMOVE = {
    'iron': ['RAW_IRON', 'RAW_IRON_BLOCK'],
    'gold': ['RAW_GOLD', 'RAW_GOLD_BLOCK'],
    'blackstone': ['GILDED_BLACKSTONE'],
}
# 粗铜和铜锭同价：去掉 0.9 倍
MULT_TO_ONE = {'copper': ['RAW_COPPER', 'RAW_COPPER_BLOCK']}
# 往原组里加的物品
ADD = {'rare_discs': ['      MUSIC_DISC_BOUNCE: 1']}


def group(key, name, cat, price, mats, icon=None, quota=640):
    out = [f'  {key}:', f'    name: {name}', f'    category: {cat}', '    unit: 1',
           f'    price: {fmt(price)}', f'    quota: {quota}', '    decay: false']
    if icon:
        out.append(f'    icon: {icon}')
    out.append('    materials:')
    for m, c in mats:
        out.append(f'      {m}: {fmt(c)}')
    return out


def fmt(v):
    return str(int(v)) if float(v).is_integer() else repr(float(v))


ORES = []
ORES += group('coal_ore', '煤矿石', 'mineral', 4, [('COAL_ORE', 1)], 'COAL_ORE')
ORES += group('deepslate_coal_ore', '深层煤矿石', 'mineral', 80, [('DEEPSLATE_COAL_ORE', 1)], 'DEEPSLATE_COAL_ORE')
for key, name, p, base in [('iron_ore', '铁矿石', 9, 'IRON_ORE'), ('copper_ore', '铜矿石', 7, 'COPPER_ORE'),
                           ('gold_ore', '金矿石', 15, 'GOLD_ORE'), ('redstone_ore', '红石矿石', 10, 'REDSTONE_ORE'),
                           ('lapis_ore', '青金石矿石', 25, 'LAPIS_ORE'), ('diamond_ore', '钻石矿石', 60, 'DIAMOND_ORE'),
                           ('emerald_ore', '绿宝石矿石', 100, 'EMERALD_ORE')]:
    ORES += group(key, name, 'mineral', p, [(base, 1), ('DEEPSLATE_' + base, 1)], base)
ORES += group('nether_gold_ore', '下界金矿石', 'mineral', 3, [('NETHER_GOLD_ORE', 1)], 'NETHER_GOLD_ORE')
ORES += group('nether_quartz_ore', '下界石英矿石', 'mineral', 6, [('NETHER_QUARTZ_ORE', 1)], 'NETHER_QUARTZ_ORE')
ORES += group('raw_iron', '粗铁', 'mineral', 5, [('RAW_IRON', 1), ('RAW_IRON_BLOCK', 9)], 'RAW_IRON')
ORES += group('raw_gold', '粗金', 'mineral', 10, [('RAW_GOLD', 1), ('RAW_GOLD_BLOCK', 9)], 'RAW_GOLD')

EXTRA = []
EXTRA += group('gilded_blackstone', '镶金黑石', 'stone', 8, [('GILDED_BLACKSTONE', 1)], 'GILDED_BLACKSTONE')
EXTRA += group('horse_armor_copper', '铜马铠', 'mob', 300, [('COPPER_HORSE_ARMOR', 1)], 'COPPER_HORSE_ARMOR')
EXTRA += group('horse_armor_netherite', '下界合金马铠', 'mob', 2300, [('NETHERITE_HORSE_ARMOR', 1)], 'NETHERITE_HORSE_ARMOR')
for key, name, p, m in [('nautilus_armor_copper', '铜鹦鹉螺铠甲', 200, 'COPPER_NAUTILUS_ARMOR'),
                        ('nautilus_armor_iron', '铁鹦鹉螺铠甲', 400, 'IRON_NAUTILUS_ARMOR'),
                        ('nautilus_armor_gold', '金鹦鹉螺铠甲', 600, 'GOLDEN_NAUTILUS_ARMOR'),
                        ('nautilus_armor_diamond', '钻石鹦鹉螺铠甲', 800, 'DIAMOND_NAUTILUS_ARMOR'),
                        ('nautilus_armor_netherite', '下界合金鹦鹉螺铠甲', 2100, 'NETHERITE_NAUTILUS_ARMOR')]:
    EXTRA += group(key, name, 'animal', p, [(m, 1)], m)
EXTRA += group('sulfur', '硫磺', 'stone', 0.5,
               [('SULFUR', 1), ('POLISHED_SULFUR', 1), ('SULFUR_BRICKS', 1), ('CHISELED_SULFUR', 1),
                ('SULFUR_SPIKE', 0.25), ('POTENT_SULFUR', 9)])
EXTRA += group('cinnabar', '朱砂', 'stone', 0.5,
               [('CINNABAR', 1), ('POLISHED_CINNABAR', 1), ('CINNABAR_BRICKS', 1), ('CHISELED_CINNABAR', 1)])

HEADER = '# 2026-12-17 挖矿探险版'

# ---------- 找每个组的行范围 ----------
gi = lines.index('groups:')
starts = [i for i in range(gi + 1, len(lines)) if re.match(r'^  [A-Za-z0-9_]+:\s*$', lines[i])]
bounds = {}
for n, s in enumerate(starts):
    e = starts[n + 1] if n + 1 < len(starts) else len(lines)
    while e > s and lines[e - 1].strip() == '':
        e -= 1
    bounds[lines[s].strip()[:-1]] = (s, e)

missing = [k for k in list(PRICE) + list(REMOVE) + list(MULT_TO_ONE) + list(ADD) if k not in bounds]
if missing:
    sys.exit('找不到这些组：' + ', '.join(missing))

new_lines = list(lines)
edits = {}  # 行号 -> 替换内容（None 删掉，list 替换成多行）

for k, p in PRICE.items():
    s, e = bounds[k]
    for i in range(s, e):
        if re.match(r'^    price: ', lines[i]):
            edits[i] = [f'    price: {fmt(p)}']
            break
    else:
        sys.exit('组 ' + k + ' 没有 price 行')


def mat_span(s, e, mat):
    for i in range(s, e):
        if re.match(rf'^      {mat}:', lines[i]):
            j = i + 1
            while j < e and lines[j].startswith('        '):
                j += 1
            return i, j
    sys.exit(f'找不到物品 {mat}')


for k, mats in REMOVE.items():
    s, e = bounds[k]
    for m in mats:
        a, b = mat_span(s, e, m)
        for i in range(a, b):
            edits[i] = []
for k, mats in MULT_TO_ONE.items():
    s, e = bounds[k]
    for m in mats:
        a, b = mat_span(s, e, m)
        for i in range(a, b):
            if 'price-mult:' in lines[i]:
                edits[i] = [re.sub(r'price-mult: .*', 'price-mult: 1', lines[i])]
for k, add in ADD.items():
    s, e = bounds[k]
    last = e - 1
    edits[last] = edits.get(last, [lines[last]]) + add

# 新组：矿石接在下界合金碎片后面，其它接在虞美人后面（刷怪区战利品前）
s, e = bounds['netherite_scrap']
edits[e - 1] = edits.get(e - 1, [lines[e - 1]]) + ORES
s, e = bounds['poppy']
edits[e - 1] = edits.get(e - 1, [lines[e - 1]]) + EXTRA

out = []
for i, ln in enumerate(lines):
    if i == gi - 0 and False:
        pass
    out.extend(edits.get(i, [ln]))
# 表头注释加在第一段注释末尾（categories: 之前）
ci = out.index('categories:')
out.insert(ci, HEADER)
open(dst, 'w', encoding='utf-8', newline='').write(nl.join(out).replace('矿石（精准采集）', '矿石'))
print('ok', dst)
