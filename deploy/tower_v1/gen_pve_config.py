# -*- coding: utf-8 -*-
"""生成 SG-PvE 的默认 config.yml（悬赏任务池、图鉴、哥布林掉落都按刷怪塔数据来）。
python3 gen_pve_config.py <输出 config.yml>
"""
import sys, os, tempfile, runpy
OUT = sys.argv[1]
here = os.path.dirname(os.path.abspath(__file__))
tmp = tempfile.mkdtemp()
sys.argv = ['gen_tower.py', tmp]
g = runpy.run_path(os.path.join(here, 'gen_tower.py'))
F, ITEM_NAME, RANKS, BOSS_TXT, FY = g['F'], g['ITEM_NAME'], g['RANKS'], g['BOSS_TXT'], g['FY']
strip = g['strip']; drop_desc = g['drop_desc']

def q(s): return '"' + s.replace('\\', '\\\\').replace('"', '\\"') + '"'
L = []
A = L.append
A('# SG-PvE 配置（gen_pve_config.py 生成）。改完 /sgpve reload。颜色用 & 代码。')
A('# 基础击杀奖励仍由 SG-RPG 发；这里的「额外经验」以 SG-RPG/config.yml 的 mob-rewards 为基数。')
A('world: shuaguai')
A('# 刷怪世界里怪物之间不互相伤害、不互相仇恨（女巫药水误伤等）')
A('mob-peace: true')
A('# 掉落加成只作用于这些刷怪战利品（MythicMobs 物品 ID）')
A('loot-items: [SG_YaChi, SG_GuPian, SG_XianNang, SG_HuoYaoHe, SG_HuiJi, SG_WangGuan, SG_CanRen, SG_YuJin, SG_YaoZha, SG_HuiZhang, SG_HuiJi_JJ, SG_ShenYuanHe]')
A('prefix: "&6&l[刷怪塔] &r"')
A('')
A('# 塔的范围（判断玩家在哪层、随机事件刷在哪）')
A('tower:')
A('  center: [0, 300]')
A('  radius: 60')
A('  rooms: {N: [0, 274], S: [0, 326], W: [-26, 300], E: [26, 300]}')
A('  floors:')
for n in range(1, 9):
    rk, fg = F[n]['gate'] or (0, 0)
    A(f'    {n}: {{ y: {FY(n)}, name: {F[n]["name"]}, rank: {rk}, fighting: {fg} }}')
A('')
A('# ---------- A 连杀 ----------')
A('streak:')
A('  enabled: true')
A('  # 两次击杀最多隔多少秒；换层换房间不断，倒下、出塔、下线会断')
A('  timeout-seconds: 60')
A('  # 达到 min 连杀后：每个刷怪战利品有 loot-chance 的概率多掉 1 个')
A('  tiers:')
A('    - { min: 10, loot-chance: 0.05 }')
A('    - { min: 25, loot-chance: 0.10 }')
A('    - { min: 50, loot-chance: 0.20 }')
A('  broadcast-every: 50')
A('  actionbar: "&c&l🔥 连杀 ×{n}{bonus}"')
A('  broadcast: "&6&l[刷怪塔] &e{player} &f达成了 &c&l{n} 连杀&f！"')
A('')
A('# ---------- H 组队加成 ----------')
A('party:')
A('  enabled: true')
A('  radius: 20')
A('  # 身边 radius 格内有别的玩家时，击杀者额外 +20% 军衔经验和战斗经验')
A('  exp-bonus: 0.2')
A('  # 精英和首领：两人以上一起打时，伤害不到 SG-RPG 门槛（10%）的人也给参与奖')
A('  assist: true')
A('  assist-threshold: 0.10')
A('')
A('# ---------- B+ 怪物词缀（变异怪） ----------')
A('affix:')
A('  enabled: true')
A('  chance: 0.08')
A('  # 只对塔里普通怪生效（MythicMobs 内部名正则）')
A('  pattern: "^SG_T\\\\d_(?!JY)[A-Za-z]+_[NSWE]$"')
A('  loot-mult: 2')
A('  exp-bonus: 1.0')
A('  types:')
A('    xunjie: { prefix: "&b迅捷的", desc: "移速 +40%", weight: 1 }')
A('    jianren: { prefix: "&a坚韧的", desc: "血量 ×2", weight: 1 }')
A('    baolie: { prefix: "&c爆裂的", desc: "死亡时爆炸", weight: 1 }')
A('    xixue: { prefix: "&4吸血的", desc: "攻击回血", weight: 1 }')
A('    fenlie: { prefix: "&d分裂的", desc: "死后分裂成 2 只小的", weight: 1 }')
A('')
A('# ---------- C 随机事件 ----------')
A('events:')
A('  enabled: true')
A('  interval-min: 40')
A('  interval-max: 60')
A('  duration-minutes: 5')
A('  # 在线人数达到这个数才触发')
A('  min-online: 1')
A('  types:')
A('    xueyue: { name: "&c&l血月", desc: "怪物伤害 ×2.5，刷怪战利品掉率 ×2", weight: 1, damage-mult: 2.5, loot-mult: 2 }')
A('    gebulin: { name: "&6&l宝藏哥布林", desc: "{floor}F {room}房出现宝藏哥布林，30 秒内打死掉一大堆战利品", weight: 1, seconds: 30, health-base: 5, health-per-floor: 25 }')
A('    ruqin: { name: "&5&l精英入侵", desc: "{floor}F {room}房同时出现 3 只精英", weight: 1, count: 3 }')
A('    kuangchao: { name: "&e&l狂潮", desc: "塔里所有刷怪点刷新快一倍", weight: 1, cooldown-mult: 0.5 }')
A('    jingyan: { name: "&a&l经验之夜", desc: "击杀的军衔经验、战斗经验 ×2", weight: 1, exp-bonus: 1.0 }')
A('  # 哥布林掉落：按所在层，每行「物品ID 最少-最多」')
A('  goblin-loot:')
def floor_loot(n):
    items = []
    for m in F[n]['mobs'].values():
        for d in m[9]:
            if d[0] == 'loot': items.append(d[1])
            elif d[0] == 'pick': items += g['PICKS'][d[1]]
            elif d[1] in ITEM_NAME and d[1] != 'SG_WangZheJingHua': items.append(d[1])
    out = []
    for it in dict.fromkeys(items):
        lo, hi = (3, 6) if it not in ('SG_HuiJi', 'SG_HuiJi_JJ', 'SG_ShenYuanHe') else (1, 2)
        out.append(f'{it} {lo}-{hi}')
    extra = 'SG_HuiJi 1-2' if n <= 3 else ('SG_HuiJi_JJ 1-2' if n <= 6 else 'SG_ShenYuanHe 1')
    if not any(x.split()[0] == extra.split()[0] for x in out): out.append(extra)  # 已有就不重复加
    return out
for n in range(1, 9):
    A(f'    {n}: [{", ".join(q(x) for x in floor_loot(n))}]')
A('')
A('# ---------- B 悬赏板 /xs ----------')
A('# 每天 0 点（上海时间）每人随机 daily-count 个日常，每周一 1 个周常。')
A('# 任务的 floor = 难度层：只抽 floor 在「你能进的最高层 -2 ~ 最高层」之间的任务（floor 0 = 不限）。')
A('# type: kill 击杀 mobs 里任一前缀的怪（exclude 排除）；streak 一次连杀达到 amount')
A('bounty:')
A('  enabled: true')
A('  daily-count: 3')
A('  timezone: Asia/Shanghai')
def items_for(n, weekly):
    if not weekly:
        return ['SG_HuiJi 1'] if n <= 3 else (['SG_HuiJi_JJ 1'] if n <= 6 else ['SG_HuiJi_JJ 2'])
    return ['SG_HuiJi 5'] if n <= 2 else (['SG_HuiJi_JJ 2'] if n <= 4 else ['SG_ShenYuanHe 1'])
A('  daily:')
for n in range(1, 9):
    f = F[n]
    for k, m in f['mobs'].items():
        amt = {1: 60, 2: 50, 3: 40, 4: 35, 5: 30, 6: 25, 7: 20, 8: 18}[n]
        A(f'    - {{ id: d{n}_{k.lower()}, floor: {n}, type: kill, name: {q("击杀 " + str(amt) + " 只" + strip(m[2]) + f"（{n}F）")}, mobs: [{m[0]}], amount: {amt},'
          f' reward: {{ gold: {800 + 500 * n}, rank-exp: {10 + 5 * n}, items: [{", ".join(q(x) for x in items_for(n, False))}] }} }}')
    A(f'    - {{ id: d{n}_jy, floor: {n}, type: kill, name: {q("击杀 3 只" + strip(f["elite"][2]) + f"（{n}F 精英）")}, mobs: [{f["elite"][0]}], amount: 3,'
      f' reward: {{ gold: {1200 + 700 * n}, rank-exp: {15 + 8 * n}, items: [{", ".join(q(x) for x in items_for(n, False))}] }} }}')
for amt, gold, rk in [(30, 2000, 20), (50, 4000, 40)]:
    A(f'    - {{ id: d_streak{amt}, floor: 0, type: streak, name: "一次连杀达到 {amt}", amount: {amt}, reward: {{ gold: {gold}, rank-exp: {rk}, items: [] }} }}')
A('  weekly:')
for n in range(1, 9):
    if n in BOSS_TXT:
        bname = BOSS_TXT[n][0]
        mobs = {2: 'SG_T2_Boss_', 4: 'SG_T4_Boss_RongYu', 6: 'SG_T6_Boss_ShenYuan', 8: 'SG_T8_Boss_WangZuo'}[n]
        A(f'    - {{ id: w{n}_boss, floor: {n}, type: kill, name: {q(f"击败 3 次 {n}F 首领（{bname}）")}, mobs: [{mobs}], exclude: [Summoner, Xiao], amount: 3,'
          f' reward: {{ gold: {10000 + 4000 * n}, rank-exp: {100 + 30 * n}, items: [{", ".join(q(x) for x in items_for(n, True))}] }} }}')
    A(f'    - {{ id: w{n}_jy, floor: {n}, type: kill, name: {q(f"击杀 20 只 {n}F 层精英")}, mobs: [SG_T{n}_JY], amount: 20,'
      f' reward: {{ gold: {8000 + 3500 * n}, rank-exp: {80 + 25 * n}, items: [{", ".join(q(x) for x in items_for(n, True))}] }} }}')
A('')
A('# ---------- F 图鉴 /tujian ----------')
A('# 首次击杀解锁；集齐一组给一次奖励，并在刷怪塔里永久 +health 点生命上限（2 点 = 1 颗心）')
A('codex:')
A('  enabled: true')
A('  groups:')
for n in range(1, 9):
    f = F[n]
    A(f'    f{n}:')
    A(f'      name: "{f["color"]}&l{n}F {f["name"]}"')
    A(f'      reward: {{ gold: {2000 * n}, rank-exp: {30 * n}, health: 1 }}')
    A('      entries:')
    for m in list(f['mobs'].values()) + [f['elite']]:
        dmg = m[4]
        A(f'        {m[0]}: {{ name: "{m[2]}", hp: {m[3]}, damage: {dmg}, drops: "{drop_desc(m[9])}" }}')
A('    boss:')
A('    ')
L.pop()
A('      name: "&4&l首领"')
A('      reward: { gold: 50000, rank-exp: 500, health: 2 }')
A('      entries:')
for mid, name, hp, dmg, drops in [('SG_T2_Boss_ShiWang', '&4&l腐化尸王', 2000, 25, '尸王王冠碎片、精英徽记'), ('SG_T2_Boss_JunZhu', '&4&l骸骨君主', 1000, 10, '尸王王冠碎片、精英徽记'),
                                  ('SG_T2_Boss_MuChao', '&4&l剧毒母巢', 1500, 8, '尸王王冠碎片、精英徽记'), ('SG_T4_Boss_RongYu', '&6&l熔狱之主', 3000, 14, '进阶徽记 ×4、熔火余烬、掠夺者徽章'),
                                  ('SG_T6_Boss_ShenYuan', '&5&l深渊领主', 4000, 16, '深渊之核 3~5、进阶徽记'), ('SG_T8_Boss_WangZuo', '&6&l王座之主', 6000, 24, '深渊之核 6~10、王者精华'),
                                  ('SG_World_DuoLuo', '&6&l堕落圣骑士（世界BOSS）', 10000, 15, '按伤害排名发金币和深渊之核')]:
    A(f'        {mid}: {{ name: "{name}", hp: {hp}, damage: {dmg}, drops: "{drops}" }}')
A('')
A('messages:')
A('  extra: "&7额外奖励：军衔经验 &a+{rank_exp} &7战斗经验 &b+{fxp} &8({why})"')
A('  codex-unlock: "&6[图鉴] &f解锁了 {mob}&f！输入 &e/tujian &f查看"')
A('  codex-group: "&6&l[图鉴] &e{player} &f集齐了 {group}&f！"')
A('  bounty-done: "&6[悬赏] &f任务完成：&e{task}&f，输入 &e/xs &f领奖"')
A('  bounty-claim: "&6[悬赏] &f领取了 &e{task} &f的奖励"')
open(OUT, 'w', encoding='utf-8', newline='\n').write('\n'.join(L) + '\n')
print('ok', len(L))
