"""全服称号 SG-Title 部署（不重启，重启后生效）。
用法: python -X utf8 deploy_title.py <dev 目录> <SG-Title jar>
对 lobby/sky1/acid1/surv1/mini1：
  1. 复制 SG-Title jar 到 plugins/
  2. 生成 plugins/SG-Title/config.yml（数据库段照抄本服 SG-Rank，mini1 照抄 sky1；库 sg_global）
  3. SG-Hub 聊天格式在玩家名前加 %sgtitle_display%
  4. zMenu caidan.yml「个人信息」(slot 4) 军衔下面加「称号：%sgtitle_name%」，点击 /chenghao（mini1 单独处理）
每个改动的文件先备份为 *.bak_<时间>_title。"""
import os, re, shutil, sys, time
DEV, JAR = sys.argv[1], sys.argv[2]
STAMP = time.strftime("%Y%m%d_%H%M") + "_title"
HERE = os.path.dirname(os.path.abspath(__file__))
SERVERS = ["lobby", "sky1", "acid1", "surv1", "mini1"]

def bak(p):
    if os.path.exists(p): shutil.copy2(p, p + ".bak_" + STAMP)

def rd(p): return open(p, encoding="utf-8").read()
def wr(p, s): open(p, "w", encoding="utf-8", newline="").write(s)

def db_section(srv):
    src = os.path.join(DEV, srv if srv != "mini1" else "sky1", "plugins", "SG-Rank", "config.yml")
    m = re.search(r"^database:\n(?:[ \t]+.*\n|\s*\n)+", rd(src).replace("\r\n", "\n"), re.M)
    sec = m.group(0).rstrip() + "\n"
    sec = re.sub(r"^  name: .*$", "  name: sg_global", sec, flags=re.M)
    return sec

def title_config(srv):
    tpl = rd(os.path.join(HERE, "SG-Title-config.yml")).replace("\r\n", "\n")
    tpl = re.sub(r"^database:\n(?:[ \t]+.*\n|[ \t]*#.*\n)+", db_section(srv), tpl, flags=re.M)
    d = os.path.join(DEV, srv, "plugins", "SG-Title"); os.makedirs(d, exist_ok=True)
    p = os.path.join(d, "config.yml")
    if os.path.exists(p): bak(p)
    wr(p, tpl)

def chat(srv):
    p = os.path.join(DEV, srv, "plugins", "SG-Hub", "config.yml")
    s = rd(p)
    if "%sgtitle_display%" in s: return "已有"
    n = s.count("&f%player_name%")
    m = re.search(r'^(\s*format: ".*)(&f%player_name%)', s, re.M)
    if not m: return "没找到 &f%player_name%，没改"
    bak(p)
    s = s[:m.start(2)] + "%sgtitle_display%" + s[m.start(2):]
    wr(p, s)
    return "已改"

LINE_TITLE = '        - "&f称号：%sgtitle_name%"'
ACTIONS = ['    actions:', '      - type: close', '      - type: player-command', '        commands:', '          - "chenghao"']

def menu_info(srv):
    p = os.path.join(DEV, srv, "plugins", "zMenu", "inventories", "caidan.yml")
    s = rd(p); crlf = "\r\n" in s
    L = s.replace("\r\n", "\n").split("\n")
    if any("%sgtitle_name%" in l for l in L): return "已有"
    i = next(i for i, l in enumerate(L) if l.rstrip() == "  info:")
    j = i + 1
    while j < len(L) and not re.match(r"^  \S", L[j]): j += 1
    blk = L[i:j]
    k = next(n for n, l in enumerate(blk) if "军衔：" in l)
    blk.insert(k + 1, LINE_TITLE)
    # lore 末尾加点击提示
    lo = next(n for n, l in enumerate(blk) if l.strip() == "lore:")
    e = lo + 1
    while e < len(blk) and blk[e].startswith("        - "): e += 1
    blk[e:e] = ['        - ""', '        - "&e点击更换称号"']
    if not any(l.strip() == "actions:" for l in blk):
        while blk and blk[-1].strip() == "": blk.pop()
        blk += ACTIONS + [""]
    L[i:j] = blk
    bak(p)
    out = "\n".join(L)
    wr(p, out.replace("\n", "\r\n") if crlf else out)
    return "已改"

def menu_mini1():
    p = os.path.join(DEV, "mini1", "plugins", "zMenu", "inventories", "caidan.yml")
    s = rd(p)
    if "%sgtitle_name%" in s: return "已有"
    bak(p)
    s = s.replace("  jilu:\n    slot: 4\n", "  jilu:\n    slot: 2\n", 1)
    info = """  info:
    slot: 4
    item:
      playerHead: "%player%"
      name: "&e&l个人信息"
      lore:
        - ""
        - "&f称号：%sgtitle_name%"
        - "&f台球胜场：&a%sgmini_poolwins%"
        - "&f圣诞彩蛋：&e%sgmini_eggs%"
        - ""
        - "&e点击更换称号"
    actions:
      - type: close
      - type: player-command
        commands:
          - "chenghao"
"""
    s = s.replace("  lobby:\n    slot: 8\n", info + "  lobby:\n    slot: 8\n", 1)
    s = s.replace('        - "&f100 关 · 原作者 Kornelkoma"\n', '        - "&f100 关 · 原作者 Kornelkoma"\n        - "&c⚠ 极难，建议先通关螺旋大树"\n        - "&6通关可得全服称号 &6&l[百屋传说]"\n', 1)
    s = s.replace('        - "&6台球&f：/dump cue get default 领球杆，副手拿着"\n        - "&f  站在球桌短边外按 Shift 加入"',
                  '        - "&6台球&f：进台球厅自动发球杆"\n        - "&f  右键球桌上方的字开局，左键和 AI 练习"\n        - "&f  对准白球右键蓄力，再左键出杆"', 1)
    s = s.replace("# 第一行：回主城 · 我的记录 · 回大厅", "# 第一行：回主城 · 我的记录 · 个人信息(称号) · 回大厅", 1)
    wr(p, s)
    return "已改"

for srv in SERVERS:
    pl = os.path.join(DEV, srv, "plugins")
    for f in os.listdir(pl):
        if f.startswith("SG-Title-") and f.endswith(".jar"): os.remove(os.path.join(pl, f))
    shutil.copy2(JAR, pl)
    title_config(srv)
    r1 = chat(srv)
    r2 = "大厅没有总菜单" if srv == "lobby" else (menu_mini1() if srv == "mini1" else menu_info(srv))
    print(f"{srv}: jar+config 好了；聊天 {r1}；菜单 {r2}")
