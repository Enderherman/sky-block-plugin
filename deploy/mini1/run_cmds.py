import sys, time, re
sys.path.insert(0, '/tmp/work'); import rcon
props = dict(l.strip().split("=", 1) for l in open(sys.argv[1]) if "=" in l and not l.startswith("#"))
rc = rcon.connect(int(props["rcon.port"]), props["rcon.password"])
cmds = [l.strip() for l in open(sys.argv[2], encoding="utf-8") if l.strip()]
stat = {}; errs = []; t0 = time.time()
for i, c in enumerate(cmds, 1):
    r = rc(c)
    k = "ok" if re.match(r"(Successfully|Changed the block|Added|Removed|Marked|Unmarked|\d+ blocks? (have|has) had)", r) else "same" if ("No blocks were filled" in r or "Could not set the block" in r or "No blocks" in r) else "ERR"
    stat[k] = stat.get(k, 0) + 1
    if k == "ERR" and len(errs) < 40: errs.append(f"[{i}] {c}\n   -> {r[:200]}")
print(stat, round(time.time() - t0), "s"); print("\n".join(errs))
