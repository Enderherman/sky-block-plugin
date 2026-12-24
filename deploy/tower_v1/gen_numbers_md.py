import runpy, sys, re
sys.argv = ['gen_tower.py', '/tmp/mdgen/out']
G = runpy.run_path('/home/user/sky-block-plugin/deploy/tower_v1/gen_tower.py')
F, PICKS, ITEM, BOSS, LOOT_P, RANKS = G['F'], G['PICKS'], G['ITEM_NAME'], G['BOSS'], G['LOOT_P'], G['RANKS']
strip = G['strip']; FY = G['FY']
PRICE = {'SG_YaChi': 20, 'SG_GuPian': 40, 'SG_XianNang': 20, 'SG_HuoYaoHe': 30, 'SG_HuiJi': 200, 'SG_WangGuan': 300, 'SG_CanRen': 80,
         'SG_YuJin': 120, 'SG_YaoZha': 150, 'SG_HuiZhang': 100, 'SG_HuiJi_JJ': 500, 'SG_ShenYuanHe': 1000}
DECAY = {'SG_CanRen', 'SG_YaoZha', 'SG_ShenYuanHe'}
VAN = {'ROTTEN_FLESH': '腐肉', 'STRING': '线', 'BONE': '骨头', 'ARROW': '箭', 'GUNPOWDER': '火药', 'IRON_INGOT': '铁锭', 'EMERALD': '绿宝石',
       'GLASS_BOTTLE': '玻璃瓶', 'DIAMOND': '钻石'}
TYP = {'ZOMBIE': '僵尸', 'SPIDER': '蜘蛛', 'SKELETON': '骷髅', 'CREEPER': '苦力怕', 'WITHER_SKELETON': '凋灵骷髅', 'HUSK': '尸壳', 'CAVE_SPIDER': '洞穴蜘蛛',
       'STRAY': '流浪者', 'BLAZE': '烈焰人', 'VINDICATOR': '卫道士', 'WITCH': '女巫', 'ZOGLIN': '僵尸疣猪兽', 'BREEZE': '旋风人', 'RAVAGER': '劫掠兽',
       'ILLUSIONER': '幻术师', 'RABBIT': '兔子'}
WEAPN = {'STONE_SWORD': '石剑', 'IRON_SWORD': '铁剑', 'NETHERITE_SWORD': '下界合金剑', 'GOLDEN_AXE': '金斧', 'BOW': '弓', 'SG_T_Gong_1': '力量I弓', 'SG_T_Gong_3': '力量III弓'}
ARM = {'IRON_HELMET': '铁头盔', 'IRON_CHESTPLATE': '铁胸甲', 'CHAINMAIL_HELMET': '锁链头盔', 'NETHERITE_HELMET': '下界合金头盔', 'NETHERITE_CHESTPLATE': '下界合金胸甲', 'NETHERITE_LEGGINGS': '下界合金护腿', 'NETHERITE_BOOTS': '下界合金靴子', 'GOLDEN_HELMET': '金头盔', 'GOLDEN_CHESTPLATE': '金胸甲'}
def nm(i): return ITEM.get(i, VAN.get(i, i))
def pct(p): return f'{p*100:g}%'
def loot_rows(drops):
    rows = []; ev = 0
    for d in drops:
        if d[0] == 'loot':
            _, it, a = d
            rows.append((f'{nm(it)} ×{a}', '40% / 55% / 70% / 80%', '吃抢夺')); ev += 0.4 * a * PRICE[it]
        elif d[0] == 'pick':
            _, g, a = d
            rows.append(('、'.join(nm(x) for x in PICKS[g]) + f' 随机一种 ×{a}', '40% / 55% / 70% / 80%', '吃抢夺'))
            ev += 0.4 * a * sum(PRICE[x] for x in PICKS[g]) / len(PICKS[g])
        else:
            _, it, a, p = d
            rows.append((f'{nm(it)} ×{a}', pct(p), '不吃抢夺'))
            if it in PRICE:
                lo, hi = (map(int, str(a).split('-')) if '-' in str(a) else (int(a), int(a)))
                ev += p * (lo + hi) / 2 * PRICE[it]
    return rows, ev
def dmg_txt(typ, dmg, weap, equip):
    hand = [e.split()[0] for e in equip if e.endswith('HAND')]
    if typ == 'CREEPER': return '爆炸（原版）'
    if typ == 'WITCH': return '药水（原版）'
    if typ in ('SKELETON', 'STRAY', 'ILLUSIONER') or 'BOW' in hand or any(h.startswith('SG_T_Gong') for h in hand):
        return f'弓箭（{WEAPN.get(hand[0], hand[0]) if hand else "弓"}）'
    if typ == 'BLAZE': return f'{dmg}（近战）+ 火球'
    if typ == 'BREEZE': return f'{dmg}（近战）+ 风弹'
    return str(dmg)
out = []
A = out.append
A('# 分层刷怪塔 · 全部数值表')
A('')
A('> 数据直接取自线上 sky1 的配置（刷怪塔生成脚本 gen_tower.py、SG-PvE config.yml、SG-Shop recycle.yml），2026-12-06 导出。')
A('> 伤害是**玩家不穿甲时**每下受到的伤害（2 点 = 1 颗心），穿甲会按原版护甲减免。')
A('')
A('## 一、通用规则')
A('')
A('- **位置**：shuaguai 世界，塔心 (0, 300)。1F 在 y64，每层 +24（8F 在 y232）。每层 4 个房间（东南西北）+ 中央大厅；2/4/6/8F 北房东边多一个首领房。')
A('- **普通怪刷新**：每个房间 4 个刷怪点。有玩家在刷怪点 22 格内才刷，每个点每次刷 1 只。')
A('- **层精英**：按各层设定的间隔检查，本层精英不够时随机在一个房间刷 1 只（需有玩家在大厅 45 格内）。每个房间的冷却和上限见下面「各层刷新一览」，逐房间单独配置在 设计/刷怪塔-逐房间配置表.md。')
A('- **首领**：被打死后开始倒计时，到点再刷（见第三节）。首领 48 格连续 5 分钟没人会自动消失。')
A('- **拉回**：怪离开自己房间中心超过 17 格（首领房 21 格）就被传回中心，并回复约 50% 已损失的血量。')
A('- **抢夺**：带「吃抢夺」的战利品，按击杀者手上武器的抢夺等级判定：**无 40% / 抢夺I 55% / 抢夺II 70% / 抢夺III 80%**。数量固定，抢夺只提高概率，不加数量。标「不吃抢夺」的按固定概率。')
A('- **怪物互不伤害**：刷怪世界里怪之间的伤害、药水和仇恨全部取消（SG-PvE mob-peace）。')
A('- **死亡不掉落**。')
A('')
A('### 进入门槛（满足一个即可）')
A('')
A('| 层 | 名称 | 推荐装备 | 军衔 | 或 战斗等级 |')
A('|---|---|---|---|---|')
for n in range(1, 9):
    f = F[n]; g = f['gate']
    A(f'| {n}F | {f["name"]} | {f["gear"]} | {RANKS[g[0]] if g else "无"} | {("Lv." + str(g[1])) if g else "无"} |')
A('')
A('### 各层刷新一览')
A('')
A('普通怪：每个房间 4 个刷怪点，每个点每次刷 1 只，到「每点上限」就不再刷，打掉一只后等冷却再补。有玩家在刷怪点 22 格内才会刷。')
A('')
A('| 层 | 普通怪冷却（每点，北/南/西/东） | 每房上限（北/南/西/东） | 整层普通怪上限 | 每房满速补怪（北/南/西/东） | 层精英 | 首领 |')
A('|---|---|---|---|---|---|---|')
BOSS_T = {2: '10 分钟', 4: '15 分钟', 6: '15 分钟', 8: '30 分钟'}
for n in range(1, 9):
    rc = {r: G['room_cfg'](n, r) for r in 'NSWE'}; ec = G['elite_cfg'](n)
    cds = '/'.join(str(rc[r]['cooldown']) for r in 'NSWE'); mxs = '/'.join(str(rc[r]['max']) for r in 'NSWE')
    tot = sum(rc[r]['max'] for r in 'NSWE'); pm = '/'.join(f"{4 * rc[r]['per-spawn'] * 60 / rc[r]['cooldown']:g}" for r in 'NSWE')
    bt = f"{G['boss_cd'](n) / 60:g} 分钟" if n in BOSS else '无'
    A(f"| {n}F | {cds} 秒 | {mxs} 只 | {tot} 只 | {pm} 只/分钟 | 每 {ec['check'] / 60:g} 分钟检查，最多 {ec['max']} 只 | {bt} |")
A('')
A('- 「每房满速补怪」= 4 个点各自冷却好就补 1 只，杀得够快时每房每分钟最多补这么多只。')
A('- 层精英：按表里的间隔检查，本层（大厅 60 格内）精英达到上限就不刷；有玩家在大厅 45 格内才触发。')
A('- 首领：被打死后开始倒计时，到点刷 1 只；首领房里同时只有 1 只。首领 48 格内连续 5 分钟没人会自动消失，之后重新倒计时。')
A('- 狂潮事件期间，普通怪冷却减半，精英和首领不变。')
A('')
A('## 二、每层怪物')
A('')
A('「期望价值」= 无抢夺时每杀一只、按系统回收价算的战利品平均收入（不含原版物品、经验和军衔奖励）。')
A('')
for n in range(1, 9):
    f = F[n]
    A(f'### {n}F {f["name"]}')
    A('')
    room_of = {}
    for r, k in f['rooms'].items(): room_of.setdefault(k, []).append({'N': '北', 'S': '南', 'W': '西', 'E': '东'}[r])
    A('| 怪物 | 房间 | 刷新间隔 | 同时最多 | 原型 | 血量 | 伤害 | 军衔经验 / 战斗经验 | 原版经验 | 期望价值 |')
    A('|---|---|---|---|---|---|---|---|---|---|')
    allm = [(k, m) for k, m in f['mobs'].items()] + [('JY', f['elite'])]
    for k, m in allm:
        mid, typ, disp, hp, dmg, weap, equip, opts, skills, drops, xp = m
        if k == 'JY': hp, dmg = G['elite_cfg'](n)['hp'], G['elite_cfg'](n)['damage']
        else:
            _r0 = [r for r, kk in f['rooms'].items() if kk == k][0]; hp, dmg = G['room_cfg'](n, _r0)['hp'], G['room_cfg'](n, _r0)['damage']
        eq = ([f'{weap} HAND'] if weap else []) + list(equip)
        rw = f['ereward'] if k == 'JY' else f['reward']
        _, ev = loot_rows(drops)
        rooms = '随机一房（精英）' if k == 'JY' else '、'.join(room_of[k]) + '房'
        if k == 'JY':
            cdt, mx = f"每 {G['elite_cfg'](n)['check']} 秒检查", f"整层 {G['elite_cfg'](n)['max']} 只"
        else:
            rs = [r for r, kk in f['rooms'].items() if kk == k]
            cdt = '、'.join(f"每点 {G['room_cfg'](n, r)['cooldown']} 秒" for r in rs[:1])
            mx = '、'.join(f"{ {'N': '北', 'S': '南', 'W': '西', 'E': '东'}[r]}房 {G['room_cfg'](n, r)['max']} 只" for r in rs)
        A(f'| {strip(disp)} | {rooms} | {cdt} | {mx} | {TYP.get(typ, typ)} | {hp} | {dmg_txt(typ, dmg, weap, eq)} | {rw[0]} / {rw[1]} | {xp} | {ev:.0f} 金 |')
    A('')
    A('| 怪物 | 掉落 | 概率（无/I/II/III 抢夺） | 抢夺 |')
    A('|---|---|---|---|')
    for k, m in allm:
        rows, _ = loot_rows(m[9])
        for i, (a, b, c) in enumerate(rows):
            A(f'| {strip(m[2]) if i == 0 else ""} | {a} | {b} | {c} |')
    notes = []
    for k, m in allm:
        mid, typ, disp, hp, dmg, weap, equip, opts, skills, drops, xp = m
        s = []
        if weap: s.append('手持' + WEAPN.get(weap, weap))
        arm = [e.split()[0] for e in equip if not e.endswith('HAND')]
        if arm: s.append('穿' + '、'.join(ARM.get(a, a) for a in arm))
        for sk in skills:
            if 'POISON' in sk: s.append('攻击 50% 概率中毒 3 秒')
            elif 'ignite' in sk: s.append('攻击 40% 概率点燃 3 秒')
            elif 'WITHER' in sk: s.append('每 6 秒给 5 格内玩家凋零 3 秒')
            elif 'XuKongDan' in sk: s.append('每 5 秒对目标打一发虚空弹（8 伤害，吃护甲）')
        for kk, v in opts.items():
            if kk == 'MovementSpeed': s.append(f'移速 {v}')
            if kk == 'KnockbackResistance': s.append(f'击退抗性 {v}')
        if s: notes.append(f'- {strip(disp)}：' + '，'.join(s))
    if notes:
        A(''); A('特点：'); A(''); out.extend(notes)
    A('')
A('## 三、首领')
A('')
A('| 层 | 首领 | 原型 | 血量 | 近战伤害 | 刷新 | 军衔经验 / 战斗经验 | 原版经验 |')
A('|---|---|---|---|---|---|---|---|')
_b = G['boss_cfg'](2, 'SG_T2_Boss_ShiWang', 2000, 25); A(f'| 2F | 腐化尸王（三选一） | 僵尸，下界合金剑 | {_b['hp']} | {_b['damage']} | {G['boss_cd'](2) / 60:g} 分钟 | 50 / 300 | 200 |')
_b = G['boss_cfg'](2, 'SG_T2_Boss_JunZhu', 1000, 10); A(f'| 2F | 骸骨君主（三选一） | 骷髅，弓 | {_b['hp']} | 弓箭 | {G['boss_cd'](2) / 60:g} 分钟 | 50 / 300 | 200 |')
_b = G['boss_cfg'](2, 'SG_T2_Boss_MuChao', 1500, 8); A(f'| 2F | 剧毒母巢（三选一） | 蜘蛛 | {_b['hp']} | {_b['damage']} | {G['boss_cd'](2) / 60:g} 分钟 | 50 / 300 | 200 |')
_b = G['boss_cfg'](4, 'SG_T4_Boss_RongYu', 3000, 14); A(f'| 4F | 熔狱之主 | 凋灵骷髅，下界合金剑 | {_b['hp']} | {_b['damage']} | {G['boss_cd'](4) / 60:g} 分钟 | 80 / 450 | 300 |')
_b = G['boss_cfg'](6, 'SG_T6_Boss_ShenYuan', 4000, 16); A(f'| 6F | 深渊领主 | 劫掠兽 | {_b['hp']} | {_b['damage']} | {G['boss_cd'](6) / 60:g} 分钟 | 100 / 600 | 400 |')
_b = G['boss_cfg'](8, 'SG_T8_Boss_WangZuo', 6000, 24); A(f'| 8F | 王座之主 | 凋灵骷髅，下界合金剑，全身金甲 | {_b['hp']} | {_b['damage']} | {G['boss_cd'](8) / 60:g} 分钟 | 200 / 1000 | 800 |')
A('')
A('首领掉落（打出伤害 ≥10% 的人才拿 SG-RPG 的军衔和战斗奖励，物品掉在地上）：')
A('')
A('| 首领 | 掉落 | 概率 | 抢夺 |')
A('|---|---|---|---|')
A('| 2F 三只（同一张表） | 尸王王冠碎片 ×3~5 | 100% | 不吃 |')
A('|  | 精英徽记 ×1，判定 2 次 | 每次 40% / 55% / 70% / 80% | 吃抢夺 |')
A('|  | 钻石 ×1 | 80% | 不吃 |')
A('| 4F 熔狱之主 | 进阶徽记 ×4 | 100% | 不吃 |')
A('|  | 熔火余烬 ×5~8 | 100% | 不吃 |')
A('|  | 掠夺者徽章 ×5~8 | 100% | 不吃 |')
A('|  | 钻石 ×1 | 50% | 不吃 |')
A('| 6F 深渊领主 | 深渊之核 ×3~5 | 100% | 不吃 |')
A('|  | 进阶徽记 ×1，判定 2 次 | 每次 40% / 55% / 70% / 80% | 吃抢夺 |')
A('|  | 钻石 ×1~2 | 50% | 不吃 |')
A('| 8F 王座之主 | 深渊之核 ×6~10 | 100% | 不吃 |')
A('|  | 王者精华 ×1（不能回收，留作以后强化） | 100% | 不吃 |')
A('|  | 钻石 ×2~3 | 100% | 不吃 |')
A('')
A('首领技能：')
A('')
A('- **腐化尸王**：挨打 8% 概率召唤尸王仆从（20 血，房里最多 3 只）；攻击 25% 概率把人击飞。移速 0.27，击退抗性 0.8。')
A('- **骸骨君主**：每 8 秒箭雨；挨打 8% 概率召唤君主侍从（20 血，弓）。')
A('- **剧毒母巢**：攻击 50% 概率中毒 3 秒；每 10 秒毒雾；挨打 8% 概率孵化母巢幼蛛（12 血）。移速 0.33。')
A('- **熔狱之主**：每 10 秒烈焰新星（6 格内 6 伤害 + 点燃 4 秒）；攻击 50% 点燃、20% 击飞；挨打 6% 召唤熔狱火灵（30 血，最多 3 只）。不会被击退。')
A('- **深渊领主**：每 10 秒震地；挨打 6% 召唤 2 只深渊影卫（60 血，伤害 10）。不会被击退。')
A('- **王座之主**：每 15 秒王之审判（12 格内雷击 8 伤害）；每 10 秒震地（7 格内 10 伤害并击飞）；挨打 5% 召唤 2 只王座侍卫（80 血，伤害 12）。不会被击退。')
A('- 首领小怪只掉原版经验，不掉战利品。')
A('')
A('## 四、战利品回收价（/hs）')
A('')
A('| 战利品 | 来源 | 回收价 | 每日满价个数 | 超出后递减 |')
A('|---|---|---|---|---|')
SRC = {'SG_YaChi': '1F 僵尸、3F 尸壳', 'SG_GuPian': '2F 射手、3F 射手', 'SG_XianNang': '1F 毒蛛、3F 蛛群', 'SG_HuoYaoHe': '2F 苦力怕',
       'SG_HuiJi': '1~3F 精英、2F 首领', 'SG_WangGuan': '2F 首领', 'SG_CanRen': '5F 剑士、6F 影卫、7F 行者', 'SG_YuJin': '4F 术士、6F 术士、7F 行者',
       'SG_YaoZha': '5F 巫师、6F 术士、7F 行者', 'SG_HuiZhang': '4F 掠夺者、6F 影卫、7F 行者', 'SG_HuiJi_JJ': '3~8F 精英、7~8F 怪、首领',
       'SG_ShenYuanHe': '5~8F 精英、8F 卫士、6/8F 首领'}
Q = {'SG_HuiJi': 20, 'SG_WangGuan': 15, 'SG_HuiJi_JJ': 20, 'SG_ShenYuanHe': 15}
for it, p in PRICE.items():
    A(f'| {nm(it)} | {SRC[it]} | {p} | {Q.get(it, 100)} | {"是" if it in DECAY else "否"} |')
A('')
A('递减的三种（暗影残刃、瘟疫药渣、深渊之核）超过每日满价个数后，按 SG-Shop 的个人递减档位降价，24 小时恢复。')
A('')
A('## 五、SG-PvE 玩法加成')
A('')
A('- **连杀**：60 秒内没杀下一只就断，倒下、出塔、下线也会断，换层换房间不断。达到 10 / 25 / 50 连杀后，每个刷怪战利品分别有 5% / 10% / 20% 概率多掉 1 个；每满 50 连杀全服播报。')
A('- **组队**：20 格内有别的玩家时，击杀者军衔经验和战斗经验 +20%。打精英和首领时，伤害不到 10% 的队友也给参与奖。')
A('- **变异怪**：普通怪 8% 概率变异（精英、首领不会）。变异后战利品 ×2、经验多 100%。五种词缀等概率：迅捷（移速 +40%）、坚韧（血 ×2）、爆裂（死亡爆炸，不破坏方块）、吸血（攻击回血）、分裂（死后分裂成 2 只小怪，小怪不掉战利品）。')
A('- **随机事件**：每 40~60 分钟一次，持续 5 分钟，五种等概率：')
A('  - 血月：怪物对玩家伤害 ×2.5，战利品 ×2')
A('  - 宝藏哥布林：随机一层一房出现兔子哥布林，血量 1F 30、每高一层 +25（8F 205），30 秒内不打死就逃走；掉落按层（见下）')
A('  - 精英入侵：随机一层一房同时刷 3 只本层精英')
A('  - 狂潮：普通怪刷怪点冷却减半（精英、首领不受影响）')
A('  - 经验之夜：击杀的军衔经验、战斗经验 ×2')
A('')
A('宝藏哥布林掉落（每行独立，数量在范围内随机）：')
A('')
A('| 层 | 掉落 |')
A('|---|---|')
import yaml
pv = yaml.safe_load(open('/home/user/sky-block-plugin/sg-pve/src/main/resources/config.yml', encoding='utf-8'))
for n, lst in pv['events']['goblin-loot'].items():
    A(f'| {n}F | ' + '、'.join(nm(x.split()[0]) + ' ×' + x.split()[1] for x in lst) + ' |')
A('')
A('- **悬赏板 /xs**：每天 0 点（北京时间）发 3 个日常，每周一发 1 个周常，从「你能进的最高层 -2 ~ 最高层」的任务里抽。日常奖励 1300~6800 金 + 军衔经验 + 徽记；周常 11500~42000 金。')
A('- **图鉴 /tujian**：首次击杀解锁。集齐一层送 2000×层数 金、30×层数 军衔经验、塔内生命上限 +1（半颗心）；集齐首领一组送 50000 金、500 军衔经验、+2（一颗心）。全部集齐塔内共 +5 颗心。')
A('')
A('## 六、注意到的问题')
A('')
A('- 远程怪（射手、骸骨君主、虚空法师）的箭伤由原版弓决定，表里没有固定数字；虚空法师另有虚空弹 8 伤害。')
open('/mnt/project-files/设计/分层刷怪塔-数值总表.md', 'w', encoding='utf-8').write('\n'.join(out) + '\n')
print(len(out))
