"""SG-Mini config.yml：给螺旋大树加 clear-inventory: true（先备份）。用法: python -X utf8 patch_clear_inv.py <SG-Mini/config.yml>"""
import sys, shutil, re, time
p = sys.argv[1]
s = open(p, encoding="utf-8").read()
if "clear-inventory:" in s:
    print("已有 clear-inventory，跳过"); sys.exit()
m = re.search(r"\n  spiral:\n(?:    .*\n|\s*\n)*?    point-type: plate\n", s)
assert m, "找不到 spiral 段的 point-type"
shutil.copy(p, p + ".bak_" + time.strftime("%Y%m%d_%H%M"))
s = s[:m.end()] + "    # 离开螺旋大树、踩第 1 关压力板时清空背包（保留菜单），防止通关鞘翅带出去\n    clear-inventory: true\n" + s[m.end():]
open(p, "w", encoding="utf-8").write(s)
print("已加 clear-inventory: true")
