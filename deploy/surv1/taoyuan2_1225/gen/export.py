"""把 plan_<名字>.pkl 写成插件读的分截图纸：每截只写和上一截不同的方块，从下到上。"""
import sys, pickle, gzip, os
out = sys.argv[1]; os.makedirs(out, exist_ok=True)
for n in sys.argv[2:]:
    _, cum, pts = pickle.load(open(f'/root/w/plan_{n}.pkl', 'rb')); prev = {}
    for i, c in enumerate(cum):
        d = {k: b for k, b in c.items() if prev.get(k) != b}; prev = c
        s = i if len(cum) > 1 else 1
        rows = sorted(d.items(), key=lambda t: (t[0][1], t[0][0], t[0][2]))
        with open(f'{out}/{n}_{s}.txt.gz', 'wb') as f, gzip.GzipFile(fileobj=f, mode='wb', mtime=0, filename='') as g:
            g.write(''.join(f'{x} {y} {z} minecraft:{b}\n' for (x, y, z), b in rows).encode())
        print(n, s, len(rows))
