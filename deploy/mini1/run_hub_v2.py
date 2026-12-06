# -*- coding: utf-8 -*-
"""在 Windows 上把主城 v2 部署到运行中的 mini1（走 RCON）。
用法（在本脚本所在目录）：python run_hub_v2.py D:\\data\\claude\\shengguang\\dev\\mini1
同目录需要：主城命令.txt holo.json hub.json write_holo.py apply_hub.py rcon.py
步骤：save-all → 备份主城世界/悬浮字/SG-Mini 配置 → 执行建造命令 → 写悬浮字 → 改 SG-Mini hub 段 → 重载
"""
import os, re, shutil, subprocess, sys, time
HERE = os.path.dirname(os.path.abspath(__file__)); sys.path.insert(0, HERE)
import rcon
SRV = sys.argv[1]
props = dict(l.strip().split("=", 1) for l in open(os.path.join(SRV, "server.properties"), encoding="utf-8") if "=" in l and not l.startswith("#"))
rc = rcon.connect(int(props["rcon.port"]), props["rcon.password"])
print(rc("save-all flush"))
time.sleep(3)
stamp = time.strftime("%Y%m%d_%H%M")
bak = os.path.join(os.path.dirname(SRV), f"_备份_mini1主城v1_{stamp}")
os.makedirs(bak, exist_ok=True)
lvl = props.get("level-name", "pk_spiral")
shutil.copytree(os.path.join(SRV, lvl, "dimensions", "minecraft", "zhucheng"), os.path.join(bak, "zhucheng"),
                ignore=shutil.ignore_patterns("session.lock"))
shutil.copytree(os.path.join(SRV, "plugins", "DecentHolograms", "holograms"), os.path.join(bak, "holograms"))
shutil.copy2(os.path.join(SRV, "plugins", "SG-Mini", "config.yml"), os.path.join(bak, "SG-Mini-config.yml"))
print("备份到", bak)

cmds = [l.strip() for l in open(os.path.join(HERE, "主城命令.txt"), encoding="utf-8") if l.strip()]
cmds.append("execute in minecraft:zhucheng run setworldspawn 0 65 -65")
stat = {}; errs = []; t0 = time.time()
for i, c in enumerate(cmds, 1):
    r = rc(c)
    k = "ok" if re.match(r"(Successfully|Changed the block|Added|Removed|Marked|Unmarked|Set the world spawn|\d+ blocks? (have|has) had)", r) else \
        "same" if ("No blocks were filled" in r or "Could not set the block" in r or "No biome" in r) else "ERR"
    stat[k] = stat.get(k, 0) + 1
    if k == "ERR" and len(errs) < 30: errs.append(f"[{i}] {c}\n   -> {r[:200]}")
print(stat, round(time.time() - t0), "s"); print("\n".join(errs))

subprocess.check_call([sys.executable, os.path.join(HERE, "write_holo.py"), os.path.join(HERE, "holo.json"),
                       os.path.join(SRV, "plugins", "DecentHolograms", "holograms")])
subprocess.check_call([sys.executable, os.path.join(HERE, "apply_hub.py"), os.path.join(HERE, "hub.json"),
                       os.path.join(SRV, "plugins", "SG-Mini", "config.yml")])
print(rc("decentholograms reload"))
print(rc("sgmini reload"))
