#!/usr/bin/env python3
"""生成 Residence 和 PlotSquared 的中文语言文件（在仓库里跑，结果放本目录 lang/）。

    python3 gen_lang.py <插件自带的 Residence Chinese.yml> <现在的 messages_zh.json> <messages_en.json>

Residence：补 72 处没翻的，权限名去掉前面的英文 id，圈地和报错的话说清楚下一步干什么。
PlotSquared：补玩家看得到的英文。setup、debug、condense 这类只有管理员用的保持英文。
"""
import json
import re
import sys
from pathlib import Path

import yaml

HERE = Path(__file__).resolve().parent
(HERE / "lang").mkdir(exist_ok=True)

# ---------------------------------------------------------------- Residence
RES = {
    "Select.AutoMoveDisabled": "&e移动自动选区已&6关闭",
    "Select.MoveExpand": "&6跟着移动扩大: %1", "Select.RangeInteract": "&6隔空选点: %1", "Select.MouseScroll": "&6滚轮调整: %1",
    "Select.SmartTool": "&6智能选区工具: %1", "Select.GroupLimits": "&6按大小上限限制: %1", "Select.ComboEnabled": "&6组合模式: %1",
    "Select.BossBar": "%1移动 &6| %2点选 &6| %3滚轮 &6| %4上限 &6| %5智能", "Select.Show": "&6显示选区",
    "Raid.cantStart": "&c现在不能发起袭击", "Raid.cantJoin": "&c现在不能加入袭击",
    "server.land": "系统领地", "command.PlacehlderResult": " &e结果: &6%1",
    "Schematic.NoSchematic": "&6没有找到这块领地的备份！", "Schematic.Saved": "&6领地备份已保存！",
    "Schematic.Restored": "&6领地备份已恢复！", "Schematic.Failed": "&6领地备份保存或恢复失败！",
    # 下面是原来有翻译但看不懂、或者没说下一步怎么办的
    "Invalid.Residence": "&c没有找到这块领地。&7站进领地里再试，或者输入 &6/ldgl &7看自己的领地",
    "Invalid.Player": "&c没有找到这个玩家，检查一下名字有没有打错。",
    "Invalid.NameCharacters": "&c名字里有不能用的符号，换成中文、字母或数字试试。",
    "Invalid.Flag": "&c没有这个权限。&7输入 &6/ldgl &7在菜单里点更方便",
    "Area.Collision": "&c选区和已有的领地 &6%1 &c重叠了，换个位置或者选小一点。",
    "Area.TooClose": "&c离别的领地太近，至少要隔 &e%1 &c格。",
    "Area.ToSmallX": "&c东西方向只有 &6%1 &c格，太窄了，&e至少要 &6%2 &e格。",
    "Area.ToSmallY": "&c高度只有 &6%1 &c格，太矮了，&e至少要 &6%2 &e格。",
    "Area.ToSmallZ": "&c南北方向只有 &6%1 &c格，太窄了，&e至少要 &6%2 &e格。",
    "Area.ToBigX": "&c东西方向有 &6%1 &c格，太长了，&e最多 &6%2 &e格。",
    "Area.ToBigY": "&c高度有 &6%1 &c格，太高了，&e最多 &6%2 &e格。",
    "Area.ToBigZ": "&c南北方向有 &6%1 &c格，太长了，&e最多 &6%2 &e格。",
    "Select.Points": "&e还没选好范围。&7拿木锄 &6左键 &7点一个角，&6右键 &7点对角",
    "Select.PrimaryPoint": "&a第一个角&e已选好 %1 &7再用右键点对角",
    "Select.SecondaryPoint": "&a第二个角&e已选好 %1 &7两个角都选好后输入 &6/res create 名字",
    "Residence.DontOwn": "&e还没有领地。&7输入 &6/ldgl &7看怎么圈地",
    "Residence.TooMany": "&c你的领地数量已经到上限了。&7可以在 &6/ldgl &7里删掉不用的，退一半钱",
    "Residence.Create": "&a领地 &6%1 &a圈好了！&7输入 &6/ldgl &7管理权限、成员和传送点",
    "Residence.AlreadyExists": "&c已经有叫 &6%1 &c的领地了，换个名字。",
    "Residence.NotOwner": "&c这不是你的领地。",
    "Residence.NotIn": "&c你现在没站在领地里。",
    "Residence.NonAdmin": "&c你没有管理这块领地的权限。",
    "Residence.MoveDeny": "&c领地 &6%1 &c的主人不让外人进去。",
    "Residence.TeleportNoFlag": "&c这块领地的主人没开放传送。",
    "Residence.FlagDeny": "&c这是别人的领地「&6%2&c」，主人没开放「&6%1&c」。",
    "Residence.BaseFlagDeny": "&c这里不能「&6%1&c」。",
    "Flag.Deny": "&c这里不能「&6%1&c」，领地主人没开放。",
    "Flag.SetDeny": "&c「&6%1&c」这一项本服不开放修改。", "Flag.SetFailed": "&c「&6%1&c」这一项你不能改。",
    "Flag.Set": "&e领地 &6%2&e：&6%1 &e已设为 &6%3",
    "Flag.Default": "&e权限已恢复成刚圈地时的样子。",
    "Economy.NotEnoughMoney": "&c金币不够。",
    "Economy.NotEnoughMoneyAmount": "&c金币不够，需要 &6%1&c。",
    "Economy.MoneyCharged": "&e花费 &6%1 &e金币。",
    "Economy.MoneyAdded": "&e退回 &6%1 &e金币。",
    "General.TeleportStarted": "&e正在传送到 &6%1&e，&6%2 &e秒内别动。",
    "General.NoPermission": "&c你不能这样做。",
    "General.NoCmdPermission": "&c这条指令没有对玩家开放。",
}
FLAG_NAMES = {
    "pvp": "玩家互相攻击", "animalfeeding": "喂养动物", "boarding": "生物坐船坐矿车", "coraldryup": "珊瑚干枯", "goathorn": "吹山羊角",
    "golemopenchest": "铜傀儡开箱子", "skulk": "幽匿蔓延", "visualizer": "进入时显示边界", "vehicleplacing": "放船和矿车",
    "animalgriefing": "动物破坏", "copperoxidation": "铜块氧化", "lunge": "突进附魔", "minecartsuction": "漏斗矿车吸物品",
    "mobgriefing": "怪物破坏", "potionthrowing": "扔药水", "push": "推动生物", "raid": "村庄袭击", "riptide": "激流附魔", "windexplode": "风弹爆炸",
    "damage": "玩家和宠物受伤", "creeper": "苦力怕爆炸", "container": "开箱子、熔炉等", "use": "用门、按钮、拉杆",
    "canimals": "插件生成动物", "cmonsters": "插件生成怪物", "sanimals": "刷怪蛋、刷怪笼出动物", "smonsters": "刷怪蛋、刷怪笼出怪",
    "coords": "显示领地坐标", "copper": "打蜡、刮铜", "decay": "树叶自然掉落", "destroy": "破坏方块", "place": "放置方块", "build": "放置和破坏",
    "diode": "红石中继器", "door": "开关门", "egg": "碰龙蛋", "fallinprotection": "挡住外面掉进来的沙子", "flowinprotection": "挡住外面流进来的水和岩浆",
    "pistonprotection": "挡住外面的活塞", "feed": "自动回饱食度", "healing": "自动回血", "hidden": "在列表里隐藏", "hook": "用鱼竿钩东西",
    "jump2": "跳两格高", "jump3": "跳三格高", "keepinv": "死亡不掉东西", "keepexp": "死亡不掉经验", "move": "走进来", "nofly": "禁止飞行", "fly": "飞行",
    "nomobs": "不让怪物进来", "nametag": "用命名牌", "friendlyfire": "队友伤害", "spread": "草、藤蔓蔓延", "sun": "一直晴天", "rain": "一直下雨",
    "day": "一直白天", "night": "一直夜晚", "table": "用工作台", "tp": "传送进来", "trample": "踩坏耕地", "trusted": "信任（成员）", "admin": "管理领地",
    "title": "进出提示", "respawn": "死后马上复活", "shop": "算作商店领地", "subzone": "划子领地", "wspeed1": "移动加速一档", "wspeed2": "移动加速二档",
    "overridepvp": "覆盖别的 PVP 保护", "backup": "领地备份", "safezone": "清除负面效果", "brush": "用刷子", "harvest": "收获作物",
}
FLAG_DESC = {
    "animalgriefing": "动物能不能破坏方块（羊吃草、兔子啃胡萝卜等）", "copperoxidation": "铜块会不会慢慢生锈", "lunge": "能不能用长矛的突进附魔",
    "minecartsuction": "脱轨的漏斗矿车能不能从容器里吸东西", "mobgriefing": "怪物能不能破坏方块（末影人搬方块等）", "potionthrowing": "能不能扔药水",
    "push": "能不能推动生物（不管玩家之间）", "raid": "能不能在这里触发村庄袭击", "riptide": "能不能用三叉戟的激流附魔", "windexplode": "风弹能不能炸开",
}
SELECT_CMDS = {
    "move": ("打开跟着移动的选区", "/res select move [玩家名]"), "considerlimits": ("开关：选区不超过你的大小上限", "/res select considerlimits [玩家名]"),
    "togglecombo": ("开关：组合选区", "/res select togglecombo [玩家名]"), "options": ("打开选区设置界面", "/res select options [玩家名]"),
    "outward": ("把选区往外扩指定格数", "/res select outward [玩家名]"), "aim": ("打开瞄准选点", "/res select aim [玩家名]"),
    "clear": ("清除选区", "/res select clear [玩家名]"), "quickbar": ("打开快捷栏选区工具", "/res select quickbar [玩家名]"),
}


def residence(src):
    d = yaml.safe_load(Path(src).read_text(encoding="utf-8"))
    lang = d["Language"]
    for k, v in RES.items():
        *path, last = k.split(".")
        cur = lang
        for x in path:
            cur = cur[x]
        assert last in cur, k
        ph = lambda s: set(re.findall(r"%\d", str(s)))
        assert ph(v) <= ph(cur[last]), (k, cur[last], v)
        cur[last] = v
    res = d["CommandHelp"]["SubCommands"]["res"]["SubCommands"]
    flags = res["flags"]["SubCommands"]
    for f, v in flags.items():
        t = FLAG_NAMES.get(f) or re.split(r" - ", str(v["Translated"]), maxsplit=1)[-1].replace("(待实测)", "").strip()
        assert re.search("[\u4e00-\u9fff]", t), (f, t)
        v["Translated"] = t
        if f in FLAG_DESC:
            v["Description"] = FLAG_DESC[f]
        v["Description"] = str(v["Description"]).replace(" (待实测)", "")
        if "Info" in v:
            v["Info"] = [str(x).replace("&eUsage:", "&e用法:").replace("<residence>", "<领地名>") for x in v["Info"]]
    for c, (desc, use) in SELECT_CMDS.items():
        x = res["select"]["SubCommands"][c]
        x["Description"], x["Info"] = desc, [f"&e用法: &6{use}"]
    head = "# Residence 中文（圣光之城整理版，由 deploy/surv1/lingdi_dipi_1223/gen_lang.py 生成）。改完 /res reload lang\n"
    (HERE / "lang/Chinese.yml").write_text(head + yaml.safe_dump(d, allow_unicode=True, sort_keys=False, width=100000), encoding="utf-8")


# ---------------------------------------------------------------- PlotSquared
P, OK, NO, HI, G = "<prefix>", "dark_aqua", "red", "gold", "gray"


def m(color, text):
    return f"{P}<{color}>{text}</{color}>"


PLOT = {
    "move.move_success": m(OK, "地皮已搬好：<gold><origin></gold> → <gold><target></gold>"),
    "move.move_merged": m(NO, "合并过的地皮不能搬，先拆开合并。"),
    "move.copy_success": m(OK, "地皮已复制：<gold><origin></gold> → <gold><target></gold>"),
    "move.requires_unowned": m(NO, "那块地皮已经有主人了。"),
    "debug.requires_unmerged": m(NO, "合并过的地皮不能这样做。"),
    "swap.swap_overlap": m(NO, "两块地皮不能重叠。"),
    "swap.swap_success": m(OK, "两块地皮已对调：<gold><origin></gold> ↔ <gold><target></gold>"),
    "swap.swap_merged": m(NO, "合并过的地皮不能对调，先拆开合并。"),
    "web.generating_link": m(OK, "正在处理地皮 <gold><plot></gold>…"),
    "web.plot_merged": m(NO, "合并过的地皮不能下载。"),
    "web.generating_link_failed": m(NO, "地皮 <plot> 的下载链接生成失败！"),
    "web.save_failed": m(NO, "保存失败。"), "web.save_success": m(HI, "保存成功！"), "web.load_failed": m(NO, "读取失败。"),
    "web.load_null": m(G, "输入 <dark_aqua><command></dark_aqua> 看保存过的地皮。"),
    "web.load_list": m(G, "输入 <gold><command></gold> 读取保存过的地皮。"),
    "schematics.schematic_too_large": m(NO, "地皮太大，做不了这个操作！"),
    "schematics.schematic_paste_failed": m(NO, "粘贴失败。"), "schematics.schematic_paste_success": m(OK, "粘贴成功。"),
    "schematics.schematic_paste_merged": m(NO, "合并过的地皮不能粘贴，先拆开合并。"),
    "error.task_in_process": m(HI, "上一个操作还没做完，等一下再试。"),
    "error.plot_size_negative": m(NO, "数字要大于 0。"),
    "error.command_went_wrong": m(NO, "执行出错了，请告诉管理员。"),
    "backups.backup_impossible": m(NO, "地皮 <plot> 没有开启备份。"),
    "backups.backup_save_success": m(HI, "备份已保存。"), "backups.backup_save_failed": m(NO, "备份失败：<gray><reason></gray>"),
    "backups.backup_load_success": m(HI, "备份已恢复。"), "backups.backup_load_failure": m(NO, "恢复备份失败：<gray><reason></gray>"),
    "backups.backup_list_header": m(HI, "地皮 <gray><plot></gray> 的备份："), "backups.backup_list_failed": m(NO, "读取备份列表失败：<gray><reason></gray>"),
    "backups.backup_automatic_started": m(HI, "正在自动备份地皮 <plot>…"), "backups.backup_automatic_finished": m(HI, "自动备份完成！"),
    "backups.backup_automatic_failure": m(NO, "自动备份失败，你刚才的操作已取消。原因：<gray><reason></gray>"),
    "preset.economy_disabled": m(NO, "「<preset>」要花钱，但经济没开。"),
}
DESC = {
    "backup": "管理地皮备份", "backup.save": "备份地皮", "backup.list": "看地皮的备份", "backup.load": "恢复地皮备份", "load": "读取保存过的地皮",
    "save": "保存地皮", "move": "把地皮搬到别处", "swap": "对调两块地皮", "schematic": "管理建筑文件", "toggle.chatspy": "开关：看所有地皮聊天",
    "toggle.worldedit": "开关：创世神范围限制", "toggle.debug": "开关：调试信息", "cluster": "管理地皮群", "area": "新建地皮区域", "setup": "地皮世界设置向导",
    "purge": "清掉一个世界的地皮", "trim": "清理没动过的区块", "weanywhere": "解除创世神范围限制", "debug": "查看调试信息", "database": "转换或备份数据",
    "template": "新建或使用世界模板", "condense": "把地皮挪紧凑", "regenallroads": "重新生成所有路", "createroadschematic": "把周围的路存成模板",
    "debugallowunsafe": "临时允许危险操作", "debugexec": "调试用", "debugimportworlds": "按玩家名导入世界", "debugloadtest": "重新读取所有地皮（调试用）",
    "debugpaste": "上传配置和日志（调试用）", "debugroadregen": "重新生成附近的路", "debugsavetest": "重新保存所有地皮（调试用）",
}


def plots(zh, en):
    z = json.loads(Path(zh).read_text(encoding="utf-8"))
    e = json.loads(Path(en).read_text(encoding="utf-8"))
    new = PLOT | {"commands.description." + k: f"<gray>{v}。</gray>" for k, v in DESC.items()}
    colors = {"prefix", "red", "gold", "gray", "dark_aqua", "dark_gray", "green"}
    tags = lambda s: set(re.findall(r"<([a-z_0-9]+)>", s)) - colors
    for k, v in new.items():
        assert k in z, k
        assert tags(v) == tags(e[k]), (k, e[k], v)
        z[k] = v
    # 线上的 messages_zh.json 另有改动，部署时只合并这一份
    (HERE / "lang/messages_zh_patch.json").write_text(json.dumps(new, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


residence(sys.argv[1])
plots(sys.argv[2], sys.argv[3])
