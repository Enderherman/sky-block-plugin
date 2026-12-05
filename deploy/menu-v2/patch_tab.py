# 用法：python -X utf8 patch_tab.py <sky1 目录>
# 侧边栏改用 SG-Rank 1.0.4 推送的实时变量（必须在 SG-Rank 1.0.4 装好后生效）
import sys, shutil, pathlib
root = pathlib.Path(sys.argv[1])
p = root / "plugins" / "TAB" / "config.yml"
s = p.read_bytes().decode("utf-8")
nl = "\r\n" if "\r\n" in s else "\n"
old_rank = "- '&8· &e军衔: &f%sgrank_name%'"
line = next((l for l in s.split(nl) if l.strip() == old_rank), None)
if line is None:
    sys.exit("找不到军衔那一行")
indent = line[: len(line) - len(line.lstrip())]
rep = [
    (old_rank, "- '&8· &e军衔: &d%sgrank-name%'" + nl + indent + "- '&8· &e经验: &a%sgrank-jindu%'"),
    ("- '&8· &e金币: &6%openeco_balance_formatted%'", "- '&8· &e金币: &6%sgrank-jinbi%'"),
]
for old, new in rep:
    n = s.count(old)
    if n != 1:
        sys.exit(f"找不到或不唯一（{n} 处）：{old}")
    s = s.replace(old, new)
bak = p.with_name("config.yml.bak_20261205_sidebar")
if not bak.exists():
    shutil.copy2(p, bak)
p.write_bytes(s.encode("utf-8"))
print("TAB config.yml 已改，备份", bak)
