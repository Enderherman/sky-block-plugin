"""把 gen_mini_hub.py 输出的 hub.json 写进 SG-Mini config.yml 的 hub 段（spawn/portals/eggs/pads）。
用法: python3 apply_hub.py hub.json config.yml"""
import json, re, sys
hub = json.load(open(sys.argv[1], encoding="utf-8")); p = sys.argv[2]
s = open(p, encoding="utf-8").read()
s = re.sub(r'(\nhub:\n(?:.*\n)*?  spawn: )"[^"]*"', lambda m: m.group(1) + '"%s"' % hub["spawn"], s, count=1)
def block(name, body):
    global s
    m = re.search(r"\n  %s:\n((?:    .*\n)*)" % name, s)
    assert m, name
    s = s[:m.start(1)] + body + s[m.end(1):]
pt = "".join(f'    {k}:\n      from: "{v["from"]}"\n      to: "{v["to"]}"\n      command: "{v["command"]}"\n      message: "{v["message"]}"\n' for k, v in hub["portals"].items())
block("portals", pt)
eg = "".join(f'    {k}:\n      at: "{v["at"]}"\n      name: "{v["name"]}"\n' for k, v in hub["eggs"].items())
block("eggs", eg)
block("pads", "".join(f'    - "{x}"\n' for x in hub["pads"]))
fp = hub.get("firework_plates", {})
if fp:
    body = "".join(f'    {k}:\n      at: "{v["at"]}"\n      message: "{v["message"]}"\n' for k, v in fp.items())
    if re.search(r"\n  firework-plates:\n", s): block("firework-plates", body)
    else:
        m = re.search(r"\n  pads:\n((?:    .*\n)*)", s)
        s = s[:m.end()] + "  # 烟花压力板：站上去放烟花\n  firework-plates:\n" + body + s[m.end():]
ph = hub.get("pool_hall")
if ph and not re.search(r"\n  pool-hall:\n", s):
    m = re.search(r"\n  pads:\n((?:    .*\n)*)", s)
    s = s[:m.end()] + ('  # 台球厅：进来自动发 DummyPool 球杆，出去/下线收回\n  pool-hall:\n    enabled: true\n'
                       f'    from: "{ph["from"]}"\n    to: "{ph["to"]}"\n    cue-command: "dummypool cue get default"\n') + s[m.end():]
open(p, "w", encoding="utf-8").write(s); print("ok")
