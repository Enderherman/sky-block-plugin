# -*- coding: utf-8 -*-
"""系统商店 v4 部署（sky1）。在用户电脑上跑：
  python -X utf8 -I deploy_shop_v4.py <dev目录> build   # 服务器开着：备份 → 拆旧大厅建花园市集 → 悬浮字
  python -X utf8 -I deploy_shop_v4.py <dev目录> swap    # 服务器开着：换 shop.yml/recycle.yml、改菜单 → RCON stop → 换 jar
  （然后照常用 start.bat 拉起 sky1）
  python -X utf8 -I deploy_shop_v4.py <dev目录> check   # 开服后：查 SG-Shop 启动日志和报错
本目录要有：SG-Shop-1.3.0.jar shop.yml recycle.yml 商店命令.txt holo.json holo_remove.json
"""
import os, sys, socket, struct, shutil, json, re, time, glob

DEV = sys.argv[1]
STEP = sys.argv[2]
HERE = os.path.dirname(os.path.abspath(__file__))
SKY = os.path.join(DEV, "sky1")
PL = os.path.join(SKY, "plugins")
BK = os.path.join(DEV, "_备份_商店v4_20261205")
os.makedirs(BK, exist_ok=True)
props = {}
for line in open(os.path.join(SKY, "server.properties"), encoding="utf-8"):
    if "=" in line and not line.startswith("#"):
        k, v = line.rstrip("\n").split("=", 1); props[k] = v

def pkt(rid, typ, body):
    data = struct.pack("<ii", rid, typ) + body.encode("utf-8") + b"\x00\x00"
    return struct.pack("<i", len(data)) + data
def recv(s):
    raw = b""
    while len(raw) < 4:
        r = s.recv(4 - len(raw))
        if not r: raise ConnectionError("RCON 断开")
        raw += r
    n = struct.unpack("<i", raw)[0]; data = b""
    while len(data) < n: data += s.recv(n - len(data))
    return struct.unpack("<ii", data[:8])[0], data[8:-2].decode("utf-8", "replace")
class Rcon:
    def __init__(self):
        self.s = socket.create_connection(("127.0.0.1", int(props.get("rcon.port", "25575"))), timeout=60)
        self.s.sendall(pkt(1, 3, props.get("rcon.password", "")))
        if recv(self.s)[0] == -1: sys.exit("RCON 密码错误")
        self.rid = 100
    def __call__(self, c):
        self.rid += 1; self.s.sendall(pkt(self.rid, 2, c)); return recv(self.s)[1]

def backup_file(p):
    if os.path.exists(p):
        dst = os.path.join(BK, os.path.relpath(p, SKY))
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        if not os.path.exists(dst): shutil.copy2(p, dst)

if STEP == "build":
    rc = Rcon()
    print("在线：", rc("list"))
    print(rc("save-off")); print(rc("save-all flush")); time.sleep(3)
    reg = os.path.join(SKY, "zhucheng", "dimensions", "minecraft", "overworld")
    for sub in ("region", "entities", "poi"):
        p = os.path.join(reg, sub); d = os.path.join(BK, "zhucheng_overworld_" + sub)
        if os.path.isdir(p) and not os.path.exists(d): shutil.copytree(p, d)
    hd = os.path.join(PL, "DecentHolograms", "holograms"); d = os.path.join(BK, "holograms")
    if not os.path.exists(d): shutil.copytree(hd, d)
    sd = os.path.join(PL, "SG-Shop"); d = os.path.join(BK, "SG-Shop")
    if not os.path.exists(d): shutil.copytree(sd, d)
    backup_file(os.path.join(PL, "zMenu", "inventories", "caidan.yml"))
    print(rc("save-on")); print("备份完成：", BK)
    cmds = [l.strip() for l in open(os.path.join(HERE, "商店命令.txt"), encoding="utf-8") if l.strip()]
    st = {}; bad = []; t0 = time.time()
    for i, c in enumerate(cmds, 1):
        r = rc(c)
        k = ("ok" if re.match(r"(Successfully|Changed the block|Added|Removed|Marked|Unmarked|Summoned|Killed|No entity|成功|已)", r) else
             "same" if ("No blocks were filled" in r or "Could not set the block" in r) else "ERR")
        st[k] = st.get(k, 0) + 1
        if k == "ERR": bad.append(f"[{i}] {c}\n    -> {r}")
    open(os.path.join(HERE, "商店命令_结果.txt"), "w", encoding="utf-8").write("\n".join(bad) + "\n")
    print("搭建完成", st, round(time.time() - t0), "秒；出错的见 商店命令_结果.txt")
    # 悬浮字：删旧的 8 块，写新的
    for name in json.load(open(os.path.join(HERE, "holo_remove.json"), encoding="utf-8"))["remove"]:
        p = os.path.join(hd, name + ".yml")
        if os.path.exists(p): os.remove(p); print("删悬浮字", name)
    def yq(t): return "'" + t.replace("'", "''") + "'"
    for name, (x, y, z, lines, acts) in json.load(open(os.path.join(HERE, "holo.json"), encoding="utf-8")).items():
        t = [f"location: zhucheng:{x}:{y}:{z}", "enabled: true", "display-range: 48", "update-range: 48", "update-interval: 20",
             "facing: 0.0", "down-origin: false", "pages:", "- lines:"]
        t += ["  - content: " + yq(l) for l in lines]
        if acts:
            t += ["  actions:", "    RIGHT:"] + ["    - " + yq(a) for a in acts] + ["    LEFT:"] + ["    - " + yq(a) for a in acts]
        open(os.path.join(hd, name + ".yml"), "w", encoding="utf-8").write("\n".join(t) + "\n")
    print(rc("decentholograms reload"))
    print("build 完成")

elif STEP == "swap":
    sd = os.path.join(PL, "SG-Shop")
    for f in ("shop.yml", "recycle.yml"):
        backup_file(os.path.join(sd, f))
        shutil.copy2(os.path.join(HERE, f), os.path.join(sd, f)); print("已换", f)
    cd = os.path.join(PL, "zMenu", "inventories", "caidan.yml")
    backup_file(cd)
    t = open(cd, encoding="utf-8").read()
    t2 = t.replace('        - "&f在哪都能买：方块、种子、工具、飞行卡……"\n        - "&f也可以输入 /sd"',
                   '        - "&f9 大类：种子、方块、石材、彩色、木头、材料……"\n        - "&f输入 &e/sd 名字 &f直接搜索，比如 &e/sd 陶瓦"')
    t2 = re.sub(r'(  huishou:\n(?:.*\n)*?      - type: player-command\n        commands:\n          - )"hs"', r'\1"hs list"', t2, count=1)
    if t2 != t: open(cd, "w", encoding="utf-8").write(t2); print("菜单已改（商店说明、回收按钮打开价目表）")
    else: print("菜单没找到要改的行，跳过")
    try:
        rc = Rcon(); print("在线：", rc("list")); print(rc("save-all")); time.sleep(2)
        try: print(rc("stop"))
        except Exception: pass
    except Exception as e:
        print("RCON 连不上（服务器可能已经关了）：", e)
    old = [p for p in glob.glob(os.path.join(PL, "SG-Shop-*.jar")) if not p.endswith("1.3.0.jar")]
    t0 = time.time()
    while old and time.time() - t0 < 240:
        try:
            for p in list(old):
                shutil.move(p, os.path.join(BK, os.path.basename(p))); old.remove(p); print("旧 jar 已移到备份：", os.path.basename(p))
        except (PermissionError, OSError):
            time.sleep(3)
    if old: sys.exit("4 分钟了旧 jar 还被占用，服务器可能没关掉：" + str(old))
    shutil.copy2(os.path.join(HERE, "SG-Shop-1.3.0.jar"), os.path.join(PL, "SG-Shop-1.3.0.jar"))
    print("swap 完成：SG-Shop-1.3.0.jar 已放好，可以开服")

elif STEP == "check":
    log = open(os.path.join(SKY, "logs", "latest.log"), encoding="utf-8", errors="replace").read().splitlines()
    for l in log:
        if "SG-Shop" in l or ("ERROR" in l and "shop" in l.lower()) or "shop.yml" in l or "recycle.yml" in l:
            print(l)
    print("Done 行：", [l for l in log if "Done (" in l][-1:])
    try:
        rc = Rcon(); print(rc("sgshop status"))
    except Exception as e:
        print("RCON：", e)
