"""按行把命令文件发到 mini1（RCON），先强加载台球厅区块。用法: python -X utf8 apply_cmds.py <服目录> <命令文件>"""
import sys, os
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import rcon
props = dict(l.strip().split("=", 1) for l in open(os.path.join(sys.argv[1], "server.properties"), encoding="utf-8") if "=" in l and not l.startswith("#"))
rc = rcon.connect(int(props["rcon.port"]), props["rcon.password"])
rc("execute in minecraft:zhucheng run forceload add 46 -22 76 22")
bad = 0
for c in open(sys.argv[2], encoding="utf-8").read().splitlines():
    if c.strip() and "Changed" not in rc(c): bad += 1
rc("execute in minecraft:zhucheng run forceload remove 46 -22 76 22")
print("失败行数", bad)
