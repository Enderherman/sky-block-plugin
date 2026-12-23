#!/usr/bin/env python3
"""生存一区整体检查（12-23）用户选中的几条：配置改动。只在线上文件上合并，不整份覆盖。

    python -X utf8 -I apply.py <surv1 目录> <备份目录> [--dry-run]

每处先认原文再改：改过的跳过，认不出的报「没找到」并且整个不写。要写的文件先备份。
"""
import shutil
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent

# 文件 → [(原文, 新文)]。原文必须正好出现一次
EDITS = {
    "SG-Surv/config.yml": [
        ("  max: [1031, 320, 31]\n",
         "  max: [1031, 320, 31]\n  # 在里面打人或被打后，这么多秒内不能用指令或菜单传送出去（0 = 不限）\n  no-teleport-seconds: 10\n"),
        ("bed-worlds: [jianzhu, gonghui]\n", "bed-worlds: [jianzhu, gonghui, lingdi, lingdi_nether, lingdi_the_end]\n"),
        ("  warn-minutes: [60, 30, 10, 5, 1]\n",
         "  warn-minutes: [60, 30, 10, 5, 1]\n  # 提前几天在 notice-hour 点全服公告一次；离重置不到 join-notice-days 天时，进服的人也单独提醒\n"
         "  notice-days: [3, 1]\n  notice-hour: 20\n  join-notice-days: 3\n"),
        ("  reset-done: ",
         '  reset-notice: "&e资源世界将在 &c{when}&e重置！里面的东西都会消失，请提前搬回家"\n'
         '  fight-no-teleport: "&c刚打过架，&e{s} &c秒后才能传送"\n  reset-done: '),
    ],
    "SG-Quest/quests.yml": [("远征悬赏、建筑评选、钓鱼大赛", "远征悬赏、地皮评选、钓鱼大赛")],
    "SG-Quest/config.yml": [("# ---------------- 每周建筑评选 ----------------", "# ---------------- 每周地皮评选 ----------------")],
    "SG-Quest/treasure.yml": [
        ("zone: Asia/Shanghai\n", "zone: Asia/Shanghai\n# 帮忙打守卫的人，至少打掉这么大比例的血才有帮手奖金（0.1 = 一成）\nhelper-min-share: 0.1\n")],
    "SG-Abyss/config.yml": [
        ("week:\n  solo:", "week:\n  # 单人榜第一拿的 SG-Title 称号，每周交接；空 = 不发\n  champion-title: shenyuan\n  solo:")],
    "SG-Title/config.yml": [
        ("  tuohuang:\n", '  shenyuan:\n    display: "&5&l[深渊之主]"\n    how: "生存一区深渊之塔上周单人榜第一（每周交接）"\n  tuohuang:\n')],
    "TAB/config.yml": [
        ("    lingdi_nether: 领地下届\n", "    lingdi_nether: 领地下界\n"),
        ("    gonghui: 公会领地\n", "    gonghui: 公会领地\n    shuaguai: 杀戮尖塔\n    shenyuan: 深渊之塔\n")],
    "zMenu/inventories/caidan.yml": [
        ("主城西边的竞技场", "主城南边的竞技场"), ("远征悬赏 · 建筑评选 · 钓鱼大赛", "远征悬赏 · 地皮评选 · 钓鱼大赛")],
    "zMenu/inventories/dipi.yml": [("每周建筑评选按综合分", "每周地皮评选按综合分")],
    "zMenu/inventories/paihang.yml": [("人数、公会岛面积排名", "人数、公会地面积排名")],
    "DecentHolograms/holograms/dk_shuaguai.yml": [("&f8 层 PvE", "&f9 层 PvE")],
    "DecentHolograms/holograms/xt_1.yml": [
        ("① 三个世界", "① 四个世界"),
        ("  - content: '&e公会世界&f：公会一起建城'\n", "  - content: '&e领地世界&f：野外自己圈地，永久保存'\n  - content: '&e公会世界&f：公会一起建城'\n")],
    "DecentHolograms/holograms/lingdi_help.yml": [("(英文, 数字, _)", "(中文, 英文, 数字都行)")],
    "SG-Hub/config.yml": [
        ("  interval-seconds: 60\n  stay-seconds: 5\n", "  interval-seconds: 180\n  stay-seconds: 5\n"),
        ('    - "&e小贴士：&f输入 &a/baltop &f看金币排行"\n',
         '    - "&e小贴士：&f输入 &a/baltop &f看金币排行"\n'
         '    - "&e小贴士：&f输入 &a/ta &f去杀戮尖塔，9 层怪一层比一层强，战利品用 &a/dh &f换装备"\n'
         '    - "&e小贴士：&f输入 &a/shenyuan &f爬深渊之塔，每周单人第一有专属称号"\n'
         '    - "&e小贴士：&f输入 &a/weituo &f接每日委托，每天都有新的"\n'
         '    - "&e小贴士：&f钓鱼和杀戮尖塔会掉藏宝图残片，凑齐四张去挖宝 &a/cangbaotu"\n'
         '    - "&e小贴士：&f在资源世界会遇到野外精英和突发事件，打赢有战利品"\n'
         '    - "&e小贴士：&f领地世界可以自己圈地，输入 &a/ldgl &f管理领地"\n'
         '    - "&e小贴士：&f想打广告或找人，用公告栏 &a/ggl"\n'
         '    - "&e小贴士：&f世界 BOSS 至少 2 人一起打，3 人以上更稳"\n')],
}


def main():
    root, bak, dry = Path(sys.argv[1]) / "plugins", Path(sys.argv[2]), "--dry-run" in sys.argv
    out, bad = {}, []
    guide = (HERE / "guide.yml").read_text(encoding="utf-8")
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
        if rel == "SG-Quest/config.yml" and "\nguide:" not in s:
            s = s.rstrip("\n") + "\n\n" + guide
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
