"""磁石护符说明改一行。用法：python -X utf8 fix_desc.py <gear.yml> [--write]，自动备份，按字节替换，不动其他内容。"""
import os, shutil, sys
OLD = "&7不吸别人扔的东西；右键开关".encode()
NEW = "&7自己和别人扔的东西都不吸；右键开关".encode()
path = sys.argv[1]
data = open(path, "rb").read()
if NEW in data:
    sys.exit("已经改过，不用再改")
if data.count(OLD) != 1:
    sys.exit("找不到唯一的旧说明，停下，不要手改")
if "--write" not in sys.argv:
    sys.exit("检查通过，加 --write 写入")
bak = path + ".bak_20261223_magnet"
if not os.path.exists(bak):
    shutil.copy2(path, bak)
with open(path + ".tmp", "wb") as f:
    f.write(data.replace(OLD, NEW))
os.replace(path + ".tmp", path)
print("已写入，备份", bak)
