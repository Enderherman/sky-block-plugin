"""把 holo.json 写成 DecentHolograms 的 yml。用法: python3 write_holo.py holo.json <holograms目录>"""
import json, os, sys
holo = json.load(open(sys.argv[1], encoding="utf-8")); HD = sys.argv[2]
os.makedirs(HD, exist_ok=True)
def yq(t): return "'" + t.replace("'", "''") + "'"
for name, v in holo.items():
    x, y, z, lines, acts = v[:5]
    world = v[5] if len(v) > 5 else "zhucheng"
    t = [f"location: {world}:{x}:{y}:{z}", "enabled: true", "display-range: 48", "update-range: 48",
         "update-interval: " + ("40" if any("%" in l for l in lines) else "20"),
         "facing: 0.0", "down-origin: false", "pages:", "- lines:"]
    t += ["  - content: " + yq(l) for l in lines]
    if acts:
        t += ["  actions:"]
        for click, cmds in acts.items():
            t += [f"    {click}:"] + ["    - " + yq(c) for c in cmds]
    open(os.path.join(HD, name + ".yml"), "w", encoding="utf-8").write("\n".join(t) + "\n")
print("holograms", len(holo))
