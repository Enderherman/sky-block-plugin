#!/usr/bin/env python3
"""生存一区第二次整体检查（12-25）用户选中的几条：配置改动。只在线上文件上合并，不整份覆盖。

    python -X utf8 -I apply.py <surv1 目录> <备份目录> [--dry-run]

每处先认原文再改：改过的跳过，认不出的报「没找到」并且整个不写。要写的文件先备份。
"""
import shutil
import sys
from pathlib import Path

LINKS = '''  # 别的玩法的入口，slot 别和已有图标重；command 左键，right-command 右键，都是玩家自己执行
  links:
    yewai:
      slot: 40
      icon: SPYGLASS
      name: "&6&l野外奇遇"
      lore:
      - "&f在资源世界能碰到的好东西："
      - "&f野外精英、遗迹宝箱、陨石、空投、随机事件"
      - "&f掉的是杀戮尖塔战利品，&e/dh &f能换装备"
      - ""
      - "&e左键：看野外图鉴，集齐一行有奖励"
      - "&e右键：传到正在发生的陨石或空投附近"
      command: "yewai tujian"
      right-command: "yewai go"
'''
DUIHUAN = '''  duihuan:
    slot: 29
    item:
      material: NETHERITE_CHESTPLATE
      name: "&5&l战利品兑换"
      lore:
        - "&f用塔里掉的战利品换武器、护甲、工具、道具"
        - "&f也可以输入 &e/dh"
        - ""
        - "&e点击打开兑换界面"
    actions:
      - type: close
      - type: player-command
        commands:
          - "dh"
'''
RUKOU = ("在大厅中央降临'\n", "在大厅中央降临'\n  - content: '&c很难打，建议组队来 &f· 前三名 &620,000 / 12,000 / 6,000 金币'\n")
# 文件 → [(原文, 新文)]。原文必须正好出现一次
EDITS = {
    "DecentHolograms/holograms/zc_shop_door.yml": [
        ("'&a北边&f：农业种子 · 基础方块 · 建筑石材 · 彩色方块'", "'&a北边&f：商店总目录 · 工具与药水 · 基础方块 · 建筑石材'"),
        ("'&b南边&f：稀缺材料 · 导购台 · 功能与增益 · 生物'", "'&b南边&f：农业种子 · 生物刷怪蛋 · 染色方块 · 稀缺材料'")],
    "DecentHolograms/holograms/shuaguai_ta9_rukou.yml": [RUKOU],
    "SG-PvE/config.yml": [
        ('hp: 20000, damage: 23, drops: "按伤害排名发金币和深渊之核" }',
         'hp: 55000, damage: 358, drops: "按伤害排名发金币和深渊之核（建议组队，3 人起每多一人血更厚）" }')],
    "SG-RPG/config.yml": [
        ("    - { gold: 10000, rank-exp: 800, ", "    - { gold: 20000, rank-exp: 800, "),
        ("    - { gold: 6000, rank-exp: 400, ", "    - { gold: 12000, rank-exp: 400, "),
        ("    - { gold: 3000, rank-exp: 200, ", "    - { gold: 6000, rank-exp: 200, "),
        ("已经降临！要多人配合，至少 2 人，30 分钟内", "已经降临！很难打，建议组队，30 分钟内")],
    "SG-Quest/config.yml": [
        ('    4: {pane: ORANGE_STAINED_GLASS_PANE, name: "&6&l活动", lore: []}\n',
         '    4: {pane: ORANGE_STAINED_GLASS_PANE, name: "&6&l活动", lore: []}\n' + LINKS)],
    "zMenu/inventories/caidan.yml": [
        ('        - "&f挖矿、砍树、打怪、探险"\n',
         '        - "&f挖矿、砍树、打怪、探险"\n'
         '        - "&f野外有遗迹宝箱、陨石、空投：生存任务里点「野外奇遇」"\n'),
        ("远征悬赏 · 地皮评选 · 钓鱼大赛 · 藏宝图也在里面", "远征悬赏 · 地皮评选 · 野外奇遇 · 钓鱼大赛 · 藏宝图也在里面")],
    "zMenu/inventories/ta.yml": [
        ("slots: [0,1,2,4,6,7,8,9,11,13,15,17,18,20,22,24,26,28,29,30,32,33,34]",
         "slots: [0,1,2,4,6,7,8,9,11,13,15,17,18,20,22,24,26,28,30,32,33,34]"),
        ('        - "&f按伤害排名发奖：前三需伤害 >3%，伤害 ≥2% 有参与奖"\n',
         '        - "&c很难打，建议组队来"\n'
         '        - "&f前三名 &620,000 / 12,000 / 6,000 金币&f，另有深渊之核"\n'
         '        - "&f前三需伤害 >3%，伤害 ≥2% 有参与奖"\n'),
        ("  back:\n    slot: 27\n", DUIHUAN + "  back:\n    slot: 27\n")],
}

def main():
    root, bak, dry = Path(sys.argv[1]) / "plugins", Path(sys.argv[2]), "--dry-run" in sys.argv
    out, bad = {}, []
    for rel, edits in EDITS.items():
        raw = (root / rel).read_bytes().decode("utf-8")
        crlf = "\r\n" in raw
        s = raw.replace("\r\n", "\n")
        for a, b in edits:
            if b in s:
                print("已改过", rel, "|", b.strip().splitlines()[0][:40])
            elif s.count(a) != 1:
                bad.append(f"没找到（{s.count(a)} 处）{rel} | {a.strip()[:60]}")
            else:
                s = s.replace(a, b)
        new = s.replace("\n", "\r\n") if crlf else s
        if new != raw:
            out[rel] = new
    if bad:
        print("\n".join(bad))
        sys.exit("有认不出的地方，什么都没写")
    try:
        import yaml
        for rel, s in out.items():
            yaml.safe_load(s)
        print("YAML 都能读")
    except ImportError:
        print("没有 PyYAML，跳过语法检查")
    for rel, s in out.items():
        print("改", rel)
        if not dry:
            to = bak / "plugins" / rel
            if not to.exists():
                to.parent.mkdir(parents=True, exist_ok=True)
                shutil.copy2(root / rel, to)
            (root / rel).write_bytes(s.encode("utf-8"))
    print("预演，没写" if dry else "写好了", len(out), "个文件")


main()
