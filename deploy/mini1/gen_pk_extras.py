"""跑酷图附加内容：起点向导假人 + 悬浮字、百屋通关房间（屏障墙 32×32）。
用法: python3 gen_pk_extras.py <输出目录>  → pk_extras_cmds.txt（RCON 逐行执行）、pk_extras_holo.json（write_holo.py）"""
import json, os, sys
OUT = sys.argv[1]; os.makedirs(OUT, exist_ok=True)
cmds, holo = [], {}
def H(name, world, x, y, z, lines, acts=None): holo[name] = [x, y, z, lines, acts, world]

# ---------- 起点向导（mannequin 假人，冒险模式打不动、推不动）----------
GUIDES = [
    ("minecraft:overworld", "pk_spiral", 0.5, -60, -20.5, 180, "sg_guide_spiral", "螺旋大树向导", [
        "&a&l欢迎来到 螺旋大树", "&f共 &e72 &f关 · 往前走，踩到第 1 关压力板开始计时",
        "&f掉下去会回到本关起点 · &e/back &f回记录点", "&e/pk &f选关 · &e/pk leave &f回主城",
        "&6通关后再去挑战 &c&l百屋跑酷 &6吧！"]),
    ("minecraft:pk_rooms", "pk_rooms", -352.5, 56, -71.5, 90, "sg_guide_rooms", "百屋向导", [
        "&c&l⚠ 极难挑战 · 百屋跑酷", "&f共 &e100 &f个房间 · 碰到第 1 个房间的告示牌开始计时",
        "&f建议先通关 &a螺旋大树 &f再来", "&e/pk &f选关 · &e/back &f回记录点 · &e/pk leave &f回主城",
        "&6通关可得全服称号 &6&l[百屋传说]"]),
]
for dim, world, x, y, z, yaw, tag, nm, lines in GUIDES:
    bx, bz = int(x // 1), int(z // 1)
    cmds.append(f"execute in {dim} run forceload add {bx} {bz}")
    cmds.append(f"execute in {dim} run kill @e[type=minecraft:mannequin,tag={tag}]")
    cmds.append(f"execute in {dim} run summon minecraft:mannequin {x} {y} {z} "
                f'{{Tags:["{tag}","sg_guide"],Rotation:[{yaw}f,0f],immovable:1b,Invulnerable:1b,PersistenceRequired:1b,'
                f'hide_description:1b,profile:{{texture:"entity/player/wide/steve"}},'
                f'CustomName:{{text:"{nm}",color:"gold",bold:true}},CustomNameVisible:1b}}')
    cmds.append(f"execute in {dim} run forceload remove {bx} {bz}")
    H("guide_" + tag[9:], world, x, y + 3.9, z, lines)

# ---------- 百屋通关房间：地图中心上空，屏障地板 + 屏障墙（32×32），中间金台 ----------
D = "minecraft:pk_rooms"
X0, X1, Z0, Z1, FY = -321, -290, -135, -104, 149   # 中心 -305.5 / -119.5
cmds.append(f"execute in {D} run forceload add {X0} {Z0} {X1} {Z1}")
cmds.append(f"execute in {D} run fill {X0} {FY} {Z0} {X1} {FY + 10} {Z1} minecraft:air")
cmds.append(f"execute in {D} run fill {X0} {FY} {Z0} {X1} {FY} {Z1} minecraft:barrier")
for (a, b, c, d) in ((X0, Z0, X1, Z0), (X0, Z1, X1, Z1), (X0, Z0, X0, Z1), (X1, Z0, X1, Z1)):
    cmds.append(f"execute in {D} run fill {a} {FY + 1} {b} {c} {FY + 10} {d} minecraft:barrier")
cmds.append(f"execute in {D} run fill {X0} {FY + 11} {Z0} {X1} {FY + 11} {Z1} minecraft:barrier")
cx, cz = -306, -120
cmds.append(f"execute in {D} run fill {cx - 1} {FY} {cz - 1} {cx + 1} {FY} {cz + 1} minecraft:gold_block")
cmds.append(f"execute in {D} run setblock {cx} {FY} {cz} minecraft:sea_lantern")
for dx, dz in ((-1, -1), (1, -1), (-1, 1), (1, 1)):
    cmds.append(f"execute in {D} run setblock {cx + dx * 6} {FY + 1} {cz + dz * 6} minecraft:end_rod")
cmds.append(f"execute in {D} run forceload remove {X0} {Z0} {X1} {Z1}")
W = "pk_rooms"
H("bw_win", W, -305.5, FY + 6.2, -119.5, [
    "&6&l✦ 恭喜通关 · 百屋跑酷 ✦", "&f你闯过了全部 &e100 &f个房间，真正的跑酷大师！",
    "&f获得全服称号 &6&l[百屋传说]", "&f输入 &e/chenghao &f或在菜单「个人信息」里佩戴",
    "&b脚下就是整张百屋地图，看看你走过的路吧"])
H("bw_top", W, -305.5, FY + 5.2, -130.5, ["&d&l百屋跑酷 · 通关耗时榜"] + [f"%sgmini_toptime_rooms_{k}%" for k in range(1, 11)])
H("bw_back", W, -305.5, FY + 2.6, -113.5, ["&a&l▶ 点我回主城 ◀", "&f(左键右键都行)"],
  {"LEFT": ["COMMAND:/pk leave"], "RIGHT": ["COMMAND:/pk leave"]})

open(os.path.join(OUT, "pk_extras_cmds.txt"), "w", encoding="utf-8").write("\n".join(cmds) + "\n")
json.dump(holo, open(os.path.join(OUT, "pk_extras_holo.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
print(len(cmds), "commands,", len(holo), "holograms")
