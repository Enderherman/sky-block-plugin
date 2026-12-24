"""mini1 跑酷 v2 部署（百屋警告/称号/通关房间、起点向导、选关）。
  python -X utf8 deploy_pk_v2.py config <mini1 目录>   停服前：SG-Mini config 给百屋加 warning/title/portal-to（先备份）
  python -X utf8 deploy_pk_v2.py post   <mini1 目录>   开服后：建通关房间 + 向导假人、写悬浮字、dh 重载、改 Ethan 成绩"""
import json, os, re, shutil, subprocess, sys, tempfile, time
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
HERE = os.path.dirname(os.path.abspath(__file__))
phase, SRV = sys.argv[1], sys.argv[2]
STAMP = time.strftime("%Y%m%d_%H%M")

if phase == "config":
    p = os.path.join(SRV, "plugins", "SG-Mini", "config.yml")
    s = open(p, encoding="utf-8").read()
    if "portal-to:" in s:
        print("百屋配置已有 portal-to，跳过"); sys.exit()
    m = re.search(r'(\n    entry: "-356 56 -69 -90 0"\n    point-type: sign\n)', s)
    assert m, "找不到百屋 entry/point-type"
    shutil.copy2(p, p + ".bak_" + STAMP + "_pkv2")
    add = ('    # 进图提示（第一行大标题，第二行小标题，全部也发聊天）\n    warning:\n'
           '      - "&c&l⚠ 极难挑战"\n      - "&f百屋跑酷难度很高，建议先通关 &a螺旋大树 &f再来"\n'
           '    # 通关发全服称号（SG-Title 里的 id）\n    title: baiwu\n'
           '    # 终点的地狱门传送到地图中心上空的通关房间\n    portal-to: "-305.5 150 -119.5 0 0"\n')
    s = s[:m.end()] + add + s[m.end():]
    open(p, "w", encoding="utf-8", newline="").write(s)
    print("百屋配置已加 warning/title/portal-to")
    sys.exit()

import rcon
props = dict(l.strip().split("=", 1) for l in open(os.path.join(SRV, "server.properties"), encoding="utf-8") if "=" in l and not l.startswith("#"))
rc = rcon.connect(int(props["rcon.port"]), props["rcon.password"])
tmp = tempfile.mkdtemp()
subprocess.check_call([sys.executable, "-X", "utf8", os.path.join(HERE, "gen_pk_extras.py"), tmp])
bad = 0
for c in open(os.path.join(tmp, "pk_extras_cmds.txt"), encoding="utf-8").read().splitlines():
    r = rc(c)
    ok = re.match(r"(Successfully|Changed the block|Summoned|Killed|No entity|Marked|Unmarked|No chunks|No blocks)", r)
    if not ok: bad += 1; print("  ?", c[:80], "->", r[:120])
print("通关房间+向导 命令执行完，异常", bad)
# 悬浮字：跑酷附加 5 个 + 主城百屋传送门（加了极难提示）
subprocess.check_call([sys.executable, "-X", "utf8", os.path.join(HERE, "gen_mini_hub.py"), tmp], stdout=subprocess.DEVNULL)
hub = json.load(open(os.path.join(tmp, "holo.json"), encoding="utf-8"))
extra = json.load(open(os.path.join(tmp, "pk_extras_holo.json"), encoding="utf-8"))
extra["pk_rooms"] = hub["pk_rooms"]
HD = os.path.join(SRV, "plugins", "DecentHolograms", "holograms")
bk = os.path.join(os.path.dirname(SRV), "_备份_mini1悬浮字_" + STAMP + "_pkv2"); os.makedirs(bk, exist_ok=True)
for n in extra:
    f = os.path.join(HD, n + ".yml")
    if os.path.exists(f): shutil.copy2(f, bk)
json.dump(extra, open(os.path.join(tmp, "x.json"), "w", encoding="utf-8"), ensure_ascii=False)
subprocess.check_call([sys.executable, "-X", "utf8", os.path.join(HERE, "write_holo.py"), os.path.join(tmp, "x.json"), HD])
print(rc("decentholograms reload")[:120])
print(rc("sgmini settime Ethan rooms 1:18:33.0")[:200])
print("完成。Ethan 的成绩和称号结果看服务器日志（异步执行）。")
