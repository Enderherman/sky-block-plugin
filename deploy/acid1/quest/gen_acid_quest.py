# 生成酸岛一区 SG-Quest 的 quests.yml（只有新手引导一章）。python3 gen_acid_quest.py <输出 quests.yml>
import sys, yaml

PURIFIED = ('minecraft:give {player} minecraft:potion[minecraft:potion_contents={potion:"minecraft:water"},'
            'minecraft:custom_data={PublicBukkitValues:{"acidisland:water_type":"purified"}},'
            'minecraft:item_name="净化水"] 3')
BREATH = 'minecraft:give {player} minecraft:potion[minecraft:potion_contents={potion:"minecraft:long_water_breathing"}] 2'

def q(name, icon, desc, conds, money=0, items=None, commands=None, text=None):
    r = {}
    if money: r["money"] = money
    if items: r["items"] = items
    if commands: r["commands"] = commands
    if text: r["text"] = text
    return {"name": name, "icon": icon, "desc": desc, "conditions": conds, "reward": r}

ch = {"xinshou": {
    "name": "&b&l新手引导 · 酸海求生", "icon": "WATER_BUCKET", "slot": 22, "ordered": True,
    "desc": ["&f跟着做 10 步，学会在酸岛活下去", "&f大约 30~40 分钟"],
    "reward": {"money": 1000, "items": ["GOLDEN_APPLE 1"]},
    "broadcast": "&b[新手引导] &e{player} &f学会了在酸海里求生，欢迎新居民！",
    "quests": {
        "dao": q("&e① 建你的第一座岛", "GRASS_BLOCK",
                 ["&f按 &eShift+F &f打开菜单 → &a我的岛屿", "&f挑一个起始岛，岛上箱子里有开局物资"],
                 [{"type": "placeholder", "placeholder": "%acidisland_has_island%", "value": "true", "text": "拥有一座岛"}],
                 commands=[PURIFIED], text=["&b净化水 ×3"]),
        "heshui": q("&e② 喝一瓶净化水", "POTION",
                    ["&f看屏幕下方的 &b水分&f，掉到 0 会脱水掉血", "&f右键喝下净化水，一瓶补 8 点"],
                    [{"type": "placeholder", "placeholder": "%sgthirst_purified%", "min": 1, "text": "喝净化水"}], 100),
        "shaoshui": q("&e③ 自己做净化水", "FURNACE",
                      ["&f海水是酸的！用玻璃瓶装海水，放进 &e熔炉 &f烧一下就变成净化水",
                       "&f下雨时在露天放炼药锅也能接到净化水", "&f主城学堂第 2 站有演示"],
                      [{"type": "placeholder", "placeholder": "%sgthirst_purified%", "min": 3, "text": "累计喝净化水"}],
                      items=["GLASS_BOTTLE 8"]),
        "shuashi": q("&e④ 刷石机", "COBBLESTONE",
                     ["&f岩浆流到水旁边会生成圆石，搭一台刷石机", "&f挖 64 个圆石（学堂第 1 站有教程）"],
                     [{"type": "stat", "statistic": "MINE_BLOCK", "materials": ["COBBLESTONE"], "min": 64, "text": "挖圆石"}],
                     items=["IRON_PICKAXE 1"]),
        "zhongtian": q("&e⑤ 种田", "WHEAT",
                       ["&f用锄头翻土、种下种子，收 16 个小麦", "&f记得水源别用酸水浇到自己"],
                       [{"type": "stat", "statistic": "MINE_BLOCK", "materials": ["WHEAT"], "min": 16, "text": "收小麦"}],
                       items=["BONE_MEAL 16"]),
        "huishou": q("&e⑥ 卖东西换钱", "HOPPER",
                     ["&f输入 &e/hs &f打开系统回收，把多余的东西卖给系统", "&f在主城商店回收免手续费"],
                     [{"type": "command", "keys": ["hs", "huishou"], "text": "打开过系统回收 /hs"}], 200),
        "diaoyu": q("&e⑦ 钓上一条鱼", "FISHING_ROD",
                    ["&f酸海里也能钓鱼，鱼能吃也能卖", "&f每晚 &e20:00~22:00 &f还有钓鱼大赛（&e/dy&f）"],
                    [{"type": "stat", "statistic": "FISH_CAUGHT", "min": 1, "text": "钓到鱼"}], 300),
        "dengji": q("&e⑧ 岛屿等级 5 级", "EXPERIENCE_BOTTLE",
                    ["&f在岛上放方块就能涨岛屿等级", "&f菜单 → 酸岛设置 → 查看等级（&e/ai level&f）"],
                    [{"type": "placeholder", "placeholder": "%level_acidisland_island_level%", "min": 5, "text": "岛屿等级"}], 500),
        "kuodao": q("&e⑨ 扩建岛屿", "MAP",
                    ["&f菜单 → 酸岛设置 → &a扩展范围&f，升一档", "&f地盘大了才能建得开"],
                    [{"type": "placeholder", "placeholder": "%acidisland_island_protection_range%", "min": 51, "text": "岛屿保护半径超过 50"}], 1000),
        "shuaguai": q("&e⑩ 去刷怪塔看看", "IRON_SWORD",
                      ["&f菜单 → 传送 → &c刷怪塔&f（或 &e/ta&f）", "&f打怪掉战利品，能卖钱也能换装备（&e/dh&f）"],
                      [{"type": "world", "world": "shuaguai", "text": "去过刷怪塔"}], 1000,
                      commands=[BREATH], text=["&b水下呼吸药水 ×2"]),
    }}}

out = {"chapters": ch}
with open(sys.argv[1], "w", encoding="utf-8") as f:
    f.write("# 酸岛一区 SG-Quest：新手引导（由 deploy/acid1/quest/gen_acid_quest.py 生成）。改完 /sgquest reload\n")
    yaml.safe_dump(out, f, allow_unicode=True, sort_keys=False, width=200)
