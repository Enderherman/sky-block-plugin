"""冰雪城堡 v2：按 castle_v2_cmds.txt 改方块 + 更新悬浮字 isle_castle。
用法: python -X utf8 apply_castle.py <mini1 目录> [命令文件，默认 castle_v2_cmds.txt]
（castle_v2b_cmds.txt = 城堡下岛底座补齐）"""
import json, os, re, shutil, subprocess, sys, tempfile, time
HERE = os.path.dirname(os.path.abspath(__file__)); sys.path.insert(0, HERE)
import rcon
SRV = sys.argv[1]
props = dict(l.strip().split("=", 1) for l in open(os.path.join(SRV, "server.properties"), encoding="utf-8") if "=" in l and not l.startswith("#"))
rc = rcon.connect(int(props["rcon.port"]), props["rcon.password"])
rc("execute in minecraft:zhucheng run forceload add 30 -70 66 -36")
time.sleep(2)
bad = 0
for c in open(os.path.join(HERE, sys.argv[2] if len(sys.argv) > 2 else "castle_v2_cmds.txt"), encoding="utf-8").read().splitlines():
    if not c: continue
    r = rc(c)
    if "Changed" not in r and "Could not set" not in r:
        bad += 1
        if bad < 5: print("  ?", c, "->", r[:100])
rc("execute in minecraft:zhucheng run forceload remove 30 -70 66 -36")
print("城堡方块完成，异常", bad)
tmp = tempfile.mkdtemp()
subprocess.check_call([sys.executable, "-X", "utf8", os.path.join(HERE, "gen_mini_hub.py"), tmp], stdout=subprocess.DEVNULL)
hub = json.load(open(os.path.join(tmp, "holo.json"), encoding="utf-8"))
HD = os.path.join(SRV, "plugins", "DecentHolograms", "holograms")
f = os.path.join(HD, "isle_castle.yml")
if os.path.exists(f): shutil.copy2(f, f + ".bak_" + time.strftime("%Y%m%d_%H%M"))
json.dump({"isle_castle": hub["isle_castle"]}, open(os.path.join(tmp, "x.json"), "w", encoding="utf-8"), ensure_ascii=False)
subprocess.check_call([sys.executable, "-X", "utf8", os.path.join(HERE, "write_holo.py"), os.path.join(tmp, "x.json"), HD])
print(rc("decentholograms reload")[:100])
