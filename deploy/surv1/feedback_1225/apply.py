"""生存一区 12-25 玩家反馈改动：只改这几个配置文件，找不到或不止一处就整个不动。
用法：python -X utf8 apply.py <surv1 目录> <备份目录> [--dry]
"""
import os, shutil, sys

S, BAK = sys.argv[1], sys.argv[2]
DRY = '--dry' in sys.argv
P = 'plugins/'
WORLD = 'zhucheng/dimensions/minecraft/%s/paper-world.yml'
REP = {
    # 2 拍卖行：/ah sell 不带价格时打开批量上架界面
    P + 'zAuctionHouse/config.yml': [
        ('    enable-sell-inventory: false\n', '    enable-sell-inventory: true\n', 1),
        ('        display-name: price\n        required: true\n', '        display-name: price\n        required: false\n', 1)],
    # 批量上架界面绕过 SG-RPG 的绑定检查（测试服里绑定的弓能打包上架），在拍卖行自己的黑名单里拦
    P + 'zAuctionHouse/rules.yml': [(
        '    - type: material\n      materials:\n        - BEDROCK\n',
        '    - type: material\n      materials:\n        - BEDROCK\n\n'
        '    # 兑换装备和神器：说明里有「绑定：玩家名」\n    - type: lore\n      mode: CONTAINS\n      values:\n        - "绑定："\n', 1)],
    # 界面里的按钮名字写错了（写 +1,000 实际点一下 +500），顺便说明怎么直接定价
    P + 'zAuctionHouse/inventories/sell-inventory.yml': [
        ('name: "#ff3333-1,000"', 'name: "#ff3333<bold>降价"', 1),
        ("name: '#00cc00+1,000'", "name: '#00cc00<bold>加价'", 1),
        ('#fff2b3左键#8c8c8c: +5000', '#fff2b3左键#8c8c8c: +500', 1),
        ('        - "#8c8c8c手里拿着要卖的物品"\n        - "#8c8c8c或从背包里点选物品"\n',
         '        - "#8c8c8c点背包里的物品放进来，可以放很多组"\n        - "#8c8c8c放进来的会打包成一份一起卖"\n        - "#8c8c8c想直接定价，输入 #ffd36b/ah sell 价格"\n', 1)],
    # 3 重锤冷却 8 → 5 秒；11 弓的名字
    P + 'SG-RPG/gear.yml': [
        ('leap-cooldown: 8 }', 'leap-cooldown: 5 }', 3),
        ('name: 王者长弓,', 'name: 射日,    ', 1),
        ('name: 圣光长弓,', 'name: 后羿,    ', 1)],
    # 4 凋灵骷髅头，售价 10000（回收 400 早就有）
    P + 'SG-Shop/shop.yml': [(
        "      - {id: creeper_head, group: tool,",
        "      - {id: wither_skeleton_skull, group: tool, material: WITHER_SKELETON_SKULL, amount: 1, price: 10000, bulk: false, name: '&f凋灵骷髅头颅'}\n"
        "      - {id: creeper_head, group: tool,", 1)],
    # 7 深渊之核：王座斧卫 8/11/14/16% → 10/13/16/18%
    P + 'MythicMobs/DropTables/shengguang_ta.yml': [
        ('  - SG_ShenYuanHe 1 0.16\n', '  - SG_ShenYuanHe 1 0.18\n', 1),
        ('  - SG_ShenYuanHe 1 0.14\n', '  - SG_ShenYuanHe 1 0.16\n', 1),
        ('  - SG_ShenYuanHe 1 0.11\n', '  - SG_ShenYuanHe 1 0.13\n', 1),
        ('  - SG_ShenYuanHe 1 0.08\n', '  - SG_ShenYuanHe 1 0.10\n', 1)],
    P + 'SG-PvE/config.yml': [('深渊之核 8%~16%（看抢夺）', '深渊之核 10%~18%（看抢夺，8F 小怪只有它掉）', 1)],
    P + 'zMenu/inventories/ta.yml': [('深渊之核 8%~16%（看抢夺）', '深渊之核 10%~18%（看抢夺，8F 小怪只有它掉）', 1)],
    # 1 /back 的世界名单（SG-Surv 1.2.0）
    P + 'SG-Surv/config.yml': [('# 资源世界定时重置', '''# /back：从这些世界用菜单或别的插件传走时，也记下返回点（Essentials 自己只记它自己的指令）
# 主城和各种塔不写进来：不会盖掉外面的返回点，也不能用 /back 钻回塔里
back:
  worlds: [ziyuan, ziyuan_nether, ziyuan_the_end, lingdi, lingdi_nether, lingdi_the_end, jianzhu, gonghui]
  # 同一个世界里传送不到这么远不记（闪现、电梯）
  min-distance: 100

# 资源世界定时重置''', 1)],
    # 8 反矿透：默认开（资源世界重置会重建文件夹，所以写在默认里），只把埋在石头里的矿换成石头
    'config/paper-world-defaults.yml': [
        ('  anti-xray:\n    enabled: false\n', '  anti-xray:\n    enabled: true\n', 1),
        ('    - ender_chest\n    lava-obscures: false\n    max-block-height: 64\n',
         '    - ender_chest\n    - ancient_debris\n    - nether_gold_ore\n    - nether_quartz_ore\n    lava-obscures: false\n    max-block-height: 320\n', 1)],
}
# 不挖矿的世界关掉
for w in ('overworld', 'jianzhu', 'gonghui', 'shuaguai', 'shenyuan'):
    REP[WORLD % w] = [('_version: 31\n', '_version: 31\nanticheat:\n  anti-xray:\n    enabled: false\n', 1)]

out, bad = {}, []
for rel, edits in REP.items():
    with open(os.path.join(S, rel), encoding='utf-8', newline='') as f:
        raw = f.read()
    crlf = '\r\n' in raw
    t = raw.replace('\r\n', '\n')
    for old, new, n in edits:
        if t.count(old) != n:
            bad.append(f'{rel}: 「{old.strip()[:40]}」要 {n} 处，实际 {t.count(old)} 处')
        t = t.replace(old, new)
    out[rel] = t.replace('\n', '\r\n') if crlf else t
if bad:
    sys.exit('什么都没改：\n' + '\n'.join(bad))
if DRY:
    sys.exit(print('检查通过，可以改', len(out), '个文件'))
for rel in out:
    b = os.path.join(BAK, rel)
    if os.path.exists(b):
        sys.exit('备份已存在，什么都没改：' + b)
    os.makedirs(os.path.dirname(b), exist_ok=True)
    shutil.copy2(os.path.join(S, rel), b)
for rel, t in out.items():
    with open(os.path.join(S, rel), 'w', encoding='utf-8', newline='') as f:
        f.write(t)
    print('已改', rel)
