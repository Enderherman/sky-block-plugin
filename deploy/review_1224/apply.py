#!/usr/bin/env python3
"""12-24 整体检查的修复包：把新 jar 放进各服 plugins/update（重启才换上），再补汉化。

用法：python -X utf8 apply.py <dev 目录> [--check]
  jars/ 里是新 jar；线上文件名和里面的版本号常常对不上，所以按 jar 里的插件名去找线上的文件。
  线上版本不是下面写的那个就跳过那一个（说明别人已经更新过，得重新核对）。
  旧 jar 备份在 dev/_build/review_1224/bak/<服>/。只用标准库。
"""
import re
import shutil
import sys
import zipfile
from pathlib import Path

import hanhua

# 服 -> {插件: 现在线上的版本}
ONLINE = {
    "sky1": {"SG-Abyss": "1.0.3", "SG-Guild": "1.3.1", "SG-PvE": "1.2.1", "SG-Qiugou": "1.2.0", "SG-Quest": "1.6.1",
             "SG-RPG": "1.9.5", "SG-Shop": "1.3.6", "SG-Sign": "1.0.1"},
    "acid1": {"SG-PvE": "1.2.1", "SG-RPG": "1.9.5", "SG-Shop": "1.3.6", "SG-Sign": "1.0.1"},
    "surv1": {"SG-Abyss": "1.0.3", "SG-Board": "1.0.2", "SG-Guild": "1.2.1", "SG-PvE": "1.2.1", "SG-Qiugou": "1.2.0",
              "SG-Quest": "1.5.1", "SG-RPG": "1.9.5", "SG-Shop": "1.3.6", "SG-Sign": "1.0.1", "SG-Surv": "1.1.0"},
}


def info(jar):
    """jar 里的 (插件名, 版本)；不是插件返回 None。"""
    try:
        with zipfile.ZipFile(jar) as z:
            y = z.read("plugin.yml").decode("utf-8")
    except (KeyError, zipfile.BadZipFile):
        return None
    get = lambda k: (re.search(r"(?m)^%s:\s*['\"]?([^'\"\r\n]+)" % k, y) or [None, "?"])[1].strip()
    return get("name"), get("version")


def main():
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    if len(args) != 1 or not Path(args[0]).is_dir():
        sys.exit(__doc__)
    dev, check = Path(args[0]), "--check" in sys.argv
    new = {}
    for j in (Path(__file__).parent / "jars").glob("*.jar"):
        name, ver = info(j)
        new[name] = (ver, j)
    bad = 0
    for server, want in ONLINE.items():
        plugins = dev / server / "plugins"
        have = {}
        for j in plugins.glob("*.jar"):
            i = info(j)
            if i and i[0] in want:
                have.setdefault(i[0], []).append((i[1], j))
        for name, old in want.items():
            ver, src = new[name]
            l = have.get(name, [])
            if len(l) != 1 or l[0][0] != old:
                print("跳过 %s %s：线上是 %s，应该是 %s" % (server, name, [x[0] for x in l], old))
                bad += 1
                continue
            cur = l[0][1]
            to = plugins / "update" / cur.name
            if to.exists() and info(to) != (name, ver):
                print("跳过 %s %s：update 里已经有别的版本在等重启 %s" % (server, name, info(to)))
                bad += 1
                continue
            print("%s %s %s -> %s（%s）" % (server, name, old, ver, cur.name))
            if not check:
                bak = dev / "_build/review_1224/bak" / server
                bak.mkdir(parents=True, exist_ok=True)
                if not (bak / cur.name).exists():
                    shutil.copy2(cur, bak / cur.name)
                to.parent.mkdir(exist_ok=True)
                shutil.copy2(src, to)
    hanhua.main()
    sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()
