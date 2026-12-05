# 精英怪拉回 29 格 + 不进传送大厅。sky1 开着也能跑，跑完 mm reload。
import os, re, shutil, sys
HERE = os.path.dirname(os.path.abspath(__file__))
MM = os.path.normpath(os.path.join(HERE, "..", "..", "sky1", "plugins", "MythicMobs"))
T = ".bak_20261205_jy29"
MAP = {"Mobs/shengguang.yml": {"SG_JiangShi_JY": "N", "SG_KuLou_JY": "E", "SG_ZhiZhu_JY": "S", "SG_KuLiPa_JY": "W"},
       "Mobs/shengguang_jinjie.yml": {"SG_AnYing_JY": "JW1", "SG_RongHuo_JY": "JE1", "SG_WenYi_JY": "JW2", "SG_LueDuo_JY": "JE2"}}
for rel, mobs in MAP.items():
    p = os.path.join(MM, *rel.split("/"))
    s = open(p, encoding="utf-8").read()
    for mob, k in mobs.items():
        m = re.search(r"(?m)^" + mob + r":\s*$", s)
        if not m: sys.exit(f"{rel} 找不到 {mob}")
        n = re.search(r"(?m)^\S", s[m.end():]); b = m.end() + n.start() if n else len(s)
        seg = s[m.start():b]
        old = "skill{s=SG_HuiFang_" + k + "} @self ~onTimer:20"
        if seg.count(old) != 1: sys.exit(f"{mob} 里「{old}」出现 {seg.count(old)} 次")
        s = s[:m.start()] + seg.replace(old, "skill{s=SG_HuiFang_" + k + "_JY} @self ~onTimer:20") + s[b:]
        print(f"{mob}: SG_HuiFang_{k} -> SG_HuiFang_{k}_JY")
    if not os.path.exists(p + T): shutil.copy2(p, p + T)
    open(p, "w", encoding="utf-8", newline="\n").write(s)
dst = os.path.join(MM, "skills", "shengguang_jingying.yml")
shutil.copy2(os.path.join(HERE, "shengguang_jingying.yml"), dst)
print("已放入", dst)
