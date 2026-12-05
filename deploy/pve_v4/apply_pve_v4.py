# 圣光之城 PvE 数值 v4（2026-12-05 用户改的 PvE配置总表）。停服后在 D:\data\claude\shengguang 下运行：
#   python -X utf8 -I dev\_build\pve_v4\apply_pve_v4.py
# 会先把要改的文件备份到 dev\_备份_PvE数值v4_20261205\，再改；最后把 SG-RPG 换成 1.2.0。
import os, re, shutil, sys
ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..")
DEV = os.path.normpath(ROOT)
PL = os.path.join(DEV, "sky1", "plugins")
BK = os.path.join(DEV, "_备份_PvE数值v4_20261205")
HERE = os.path.dirname(os.path.abspath(__file__))
done = []

def path(rel): return os.path.join(PL, *rel.split("/"))
def backup(rel):
    dst = os.path.join(BK, *rel.split("/"))
    if not os.path.exists(dst):
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        shutil.copy2(path(rel), dst)
def read(rel): return open(path(rel), encoding="utf-8").read()
def write(rel, s):
    backup(rel)
    open(path(rel), "w", encoding="utf-8", newline="\n").write(s)

def block(s, key):
    """顶层键 key 的整段 (start, end)。"""
    m = re.search(r"(?m)^" + re.escape(key) + r":\s*$", s)
    if not m: sys.exit(f"找不到 {key}")
    n = re.search(r"(?m)^\S", s[m.end():])
    return m.start(), (m.end() + n.start()) if n else len(s)

def setf(s, key, field, value, indent="  "):
    a, b = block(s, key)
    seg = s[a:b]
    pat = r"(?m)^(" + indent + re.escape(field) + r":)\s*.*$"
    if not re.search(pat, seg): sys.exit(f"{key} 里没有 {field}")
    seg2 = re.sub(pat, r"\g<1> " + str(value), seg, count=1)
    done.append(f"{key}.{field} = {value}")
    return s[:a] + seg2 + s[b:]

def rep(s, old, new, rel):
    if s.count(old) != 1: sys.exit(f"{rel}: 「{old}」出现 {s.count(old)} 次，停止")
    done.append(f"{rel}: {old} -> {new}")
    return s.replace(old, new)

# ---------- 1. 怪物 ----------
r = "MythicMobs/Mobs/shengguang.yml"; s = read(r)
s = setf(s, "SG_JiangShi", "Health", 20)
s = setf(s, "SG_KuLou_JY", "Health", 60)
s = setf(s, "SG_ZhiZhu_JY", "Health", 80)
write(r, s)

r = "MythicMobs/Mobs/shengguang_jinjie.yml"; s = read(r)
for k, v in {"SG_AnYing": 40, "SG_RongHuo": 35, "SG_WenYi": 30, "SG_LueDuo": 40,
             "SG_AnYing_JY": 120, "SG_RongHuo_JY": 100, "SG_WenYi_JY": 100, "SG_LueDuo_JY": 160,
             "SG_Boss_JunZhu": 1000, "SG_Boss_MuChao": 1500, "SG_Boss_ShenYuan": 2000,
             "SG_World_DuoLuo": 10000, "SG_World_QiShi": 20}.items():
    s = setf(s, k, "Health", v)
for k, v in {"SG_LueDuo_JY": 10, "SG_Boss_JunZhu": 10, "SG_Boss_MuChao": 8,
             "SG_Boss_ShenYuan": 10, "SG_World_DuoLuo": 15}.items():
    s = setf(s, k, "Damage", v)
s = setf(s, "SG_Boss_JunZhu", "KnockbackResistance", 0.6, "    ")
s = setf(s, "SG_Boss_MuChao", "KnockbackResistance", 0.4, "    ")
# 熔火术士不飞：每 2 tick 往下压
s = rep(s, "  - skill{s=SG_HuiFang_JE1} @self ~onTimer:20\n  Drops:\n  - SG_Drop_RongHuo",
        "  - skill{s=SG_HuiFang_JE1} @self ~onTimer:20\n  - velocity{m=add;x=0;y=-0.3;z=0} @self ~onTimer:2\n  Drops:\n  - SG_Drop_RongHuo", r)
write(r, s)

# ---------- 2. 技能 ----------
r = "MythicMobs/skills/shengguang.yml"; s = read(r)
for room, (x, z) in {"N": (0, -35), "E": (35, 0), "S": (0, 35), "W": (-35, 0)}.items():
    s = rep(s, f"distanceFromLocation{{w=shuaguai;x={x};y=64;z={z};d=>17}}",
            f"distanceFromLocation{{w=shuaguai;x={x};y=64;z={z};d=>21}}", r)
write(r, s)
r = "MythicMobs/skills/shengguang_jinjie.yml"; s = read(r)
s = rep(s, "mobsinradius{types=SG_Boss_XiaoGu;amount=0to2;radius=25}", "mobsinradius{types=SG_Boss_XiaoGu;amount=0to1;radius=25}", r)
s = rep(s, "mobsinradius{types=SG_Boss_XiaoZhu;amount=0to3;radius=25}", "mobsinradius{types=SG_Boss_XiaoZhu;amount=0to2;radius=25}", r)
write(r, s)

# ---------- 3. 掉落 ----------
r = "MythicMobs/DropTables/shengguang.yml"; s = read(r)
a, b = block(s, "SG_Drop_Boss")
seg = s[a:b]
if seg.count("  - DIAMOND 1 0.3") != 1: sys.exit("SG_Drop_Boss 钻石行不对")
s = s[:a] + seg.replace("  - DIAMOND 1 0.3", "  - DIAMOND 1 0.8") + s[b:]
done.append("SG_Drop_Boss 钻石 30% -> 80%")
write(r, s)

# ---------- 4. 刷怪点 ----------
def spawner(name, **kv):
    r = f"MythicMobs/Spawners/{name}.yml"; s = read(r)
    for k, v in kv.items():
        s = setf(s, name, k, v)
    write(r, s)
for n in ("sg_n_jy", "sg_e_jy", "sg_s_jy", "sg_w_jy"):
    spawner(n, Cooldown=180)
for i in range(1, 5):
    spawner(f"sg_e{i}", Cooldown=20, MaxMobs=1)     # 骷髅房
    spawner(f"sg_je1{i}", Cooldown=25, MaxMobs=1)   # 熔火房
    spawner(f"sg_jw2{i}", Cooldown=20, MaxMobs=1)   # 瘟疫房
    spawner(f"sg_je2{i}", Cooldown=20, MaxMobs=2)   # 掠夺房

# ---------- 5. 回收价 ----------
r = "SG-Shop/recycle.yml"; s = read(r)
for g, p in {"loot_wangguan": 300, "loot_canren": 80, "loot_yujin": 120, "loot_yaozha": 150,
             "loot_huizhang": 100, "loot_huiji_jj": 500, "loot_shenyuanhe": 1000}.items():
    m = re.search(r"(?m)^  " + g + r":\s*\n((?:    .*\n|\s*\n)*?)    price: \d+", s)
    if not m: sys.exit(f"recycle.yml 找不到 {g}")
    s = s[:m.start()] + re.sub(r"price: \d+$", f"price: {p}", m.group(0)) + s[m.end():]
    done.append(f"{g} price = {p}")
write(r, s)

# ---------- 6. SG-RPG 配置 ----------
r = "SG-RPG/config.yml"; s = read(r)
MOBS = """  mobs:
    # notify: chat 聊天栏 / actionbar 动作栏（小怪用，不刷屏）/ none 不提示
    # 新手区 BOSS 房轮换 BOSS（三只奖励一样）
    SG_Boss_ShiWang:     { name: 腐化尸王,       rank-exp: 50, fighting-xp: 300, broadcast: true }
    SG_Boss_JunZhu:      { name: 骸骨君主,       rank-exp: 50, fighting-xp: 300, broadcast: true }
    SG_Boss_MuChao:      { name: 剧毒母巢,       rank-exp: 50, fighting-xp: 300, broadcast: true }
    # 新手区精英
    SG_JiangShi_JY:      { name: 精英·僵尸统领,  rank-exp: 10, fighting-xp: 100 }
    SG_KuLou_JY:         { name: 精英·骷髅神射手, rank-exp: 10, fighting-xp: 100 }
    SG_ZhiZhu_JY:        { name: 精英·剧毒蛛后,  rank-exp: 10, fighting-xp: 100 }
    SG_KuLiPa_JY:        { name: 精英·闪电苦力怕, rank-exp: 10, fighting-xp: 100 }
    # 新手区小怪
    SG_JiangShi:         { name: 游荡僵尸,       rank-exp: 1,  fighting-xp: 5,  notify: actionbar }
    SG_KuLou:            { name: 枯骨射手,       rank-exp: 1,  fighting-xp: 5,  notify: actionbar }
    SG_ZhiZhu:           { name: 洞穴毒蛛,       rank-exp: 1,  fighting-xp: 5,  notify: actionbar }
    SG_KuLiPa:           { name: 躁动苦力怕,     rank-exp: 1,  fighting-xp: 5,  notify: actionbar }
    # 暗影地窟（进阶区）
    SG_Boss_ShenYuan:    { name: 深渊领主,       rank-exp: 100, fighting-xp: 600, broadcast: true }
    SG_AnYing_JY:        { name: 暗影督军,       rank-exp: 30, fighting-xp: 200 }
    SG_RongHuo_JY:       { name: 熔火之心,       rank-exp: 30, fighting-xp: 200 }
    SG_WenYi_JY:         { name: 瘟疫大祭司,     rank-exp: 30, fighting-xp: 200 }
    SG_LueDuo_JY:        { name: 掠夺头目,       rank-exp: 30, fighting-xp: 200 }
    SG_AnYing:           { name: 暗影剑士,       rank-exp: 3,  fighting-xp: 10, notify: actionbar }
    SG_RongHuo:          { name: 熔火术士,       rank-exp: 3,  fighting-xp: 10, notify: actionbar }
    SG_WenYi:            { name: 瘟疫巫师,       rank-exp: 3,  fighting-xp: 10, notify: actionbar }
    SG_LueDuo:           { name: 地窟掠夺者,     rank-exp: 3,  fighting-xp: 10, notify: actionbar }
"""
m = re.search(r"(?ms)^  mobs:\n.*?(?=^\n?# ---------- 区域门槛)", s)
if not m: sys.exit("SG-RPG config 找不到 mob-rewards.mobs")
s = s[:m.start()] + MOBS + "\n" + s[m.end():].lstrip("\n")
done.append("SG-RPG mob-rewards.mobs 重写（20 种）")
s = rep(s, 'times: ["13:00", "20:00", "22:00"]', 'times: ["10:00", "13:00", "16:00", "20:00", "22:00"]', r)
s = rep(s, "lifetime-minutes: 15", "lifetime-minutes: 30", r)
s = rep(s, "top-min-share: 0.05", "top-min-share: 0.03", r)
s = rep(s, "- { gold: 10000, rank-exp: 60 }", "- { gold: 20000, rank-exp: 800 }", r)
s = rep(s, "- { gold: 6000,  rank-exp: 45 }", "- { gold: 12000, rank-exp: 400 }", r)
s = rep(s, "- { gold: 4000,  rank-exp: 30 }", "- { gold: 8000,  rank-exp: 200 }", r)
s = rep(s, "    gold: 1000\n", "    gold: 2000\n", r)
s = rep(s, "已经降临！20000 血，15 分钟内击败它", "已经降临！10000 血，30 分钟内击败它", r)
s = rep(s, "伤害前三还要 >5%", "伤害前三还要 >3%", r) if "伤害前三还要 >5%" in s else s
write(r, s)

# ---------- 7. 全息字 ----------
r = "DecentHolograms/holograms/shuaguai_world.yml"; s = read(r)
s = rep(s, "每天 13:00 / 20:00 / 22:00", "每天 10/13/16/20/22 点", r)
write(r, s)

# ---------- 8. 换 SG-RPG jar ----------
new = os.path.join(HERE, "SG-RPG-1.2.0.jar")
old = path("SG-RPG-1.1.0.jar")
if os.path.exists(old):
    os.makedirs(BK, exist_ok=True)
    shutil.move(old, os.path.join(BK, "SG-RPG-1.1.0.jar"))
shutil.copy2(new, path("SG-RPG-1.2.0.jar"))
done.append("SG-RPG 1.1.0 -> 1.2.0（旧 jar 挪到备份目录）")

print("\n".join(done))
print(f"共 {len(done)} 项，备份在 {BK}")
