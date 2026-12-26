"""把后面几座放进主城：清树、分截出图纸、算点位，再出一张预览。用法 place.py <名字> [出图]"""
import sys, pickle, collections, json
sys.path.insert(0, '/root/w/gen'); import anvil, later, mesh
which = sys.argv[1]; W = pickle.load(open('/root/w/map.pkl', 'rb')); W.a = W.a.copy()
st, L, P = later.ALL[which](); name = lambda b: b.partition('[')[0]
foot = {(k[0], k[2]) for s in st for k in s}; xs = [p[0] for p in foot]; zs = [p[1] for p in foot]
TREE = lambda b: name(b).endswith(('_leaves', '_log')) or name(b) in ('bee_nest', 'vine')
seen = set(); q = [(x, y, z) for x, z in foot for y in range(65, 95) if TREE(W.get(x, y, z)) and name(W.get(x, y, z)).endswith('_log')]
while q:
    c = q.pop()
    if c in seen: continue
    seen.add(c)
    for dx in (-1, 0, 1):
        for dy in (-1, 0, 1):
            for dz in (-1, 0, 1):
                n = (c[0] + dx, c[1] + dy, c[2] + dz)
                if n not in seen and name(W.get(*n)).endswith('_log'): q.append(n)
X = (min(xs) - 8, max(xs) + 9); Z = (min(zs) - 8, max(zs) + 9)
other = [(x, y, z) for x in range(X[0] - 6, X[1] + 6) for z in range(Z[0] - 6, Z[1] + 6) for y in range(65, 95) if name(W.get(x, y, z)).endswith('_log') and (x, y, z) not in seen]
near = lambda c, S, r: any(abs(c[0] - l[0]) + abs(c[1] - l[1]) + abs(c[2] - l[2]) <= r for l in S)
kill = set(seen)
for x in range(*X):
    for z in range(*Z):
        for y in range(65, 95):
            b = name(W.get(x, y, z))
            if b.endswith('_leaves') and ((x, z) in foot or near((x, y, z), seen, 6) and not near((x, y, z), other, 5)): kill.add((x, y, z))
odd = collections.Counter()
for x, z in foot:
    for y in range(65, 95):
        b = W.get(x, y, z)
        if name(b) != 'air':
            kill.add((x, y, z))
            if not TREE(b) and mesh.opaque(b): odd[name(b)] += 1
base = {k: 'air' for k in kill}; cum = [{**base, **s} for s in st]
under = collections.Counter(name(W.get(x, 64, z)) for x, z in foot)
print(which, '范围 x', min(xs), max(xs), 'z', min(zs), max(zs), '清掉', len(kill), '不是花草的', dict(odd), '地面', dict(under.most_common(6)), '截', [len(c) for c in cum])
YAW = {'north': 180, 'east': -90, 'south': 0, 'west': 90}
pts = {}
for k, (u, y, v, f) in P.items():
    x, yy, z = L.pos(u, y, v); pts[k] = f'{x + .5:g} {yy:g} {z + .5:g} {YAW[L.turn(f)]}'
print(json.dumps(pts)); pickle.dump((which, cum, pts), open(f'/root/w/plan_{which}.pkl', 'wb'))
if len(sys.argv) > 2:
    for k, b in cum[int(sys.argv[2])].items(): W.set(*k, b)
    cx, cz, r = (min(xs) + max(xs)) // 2, (min(zs) + max(zs)) // 2, 34
    mesh.build(W, (cx - r, cx + r, 58, 110, cz - r, cz + r), f'/root/w/r/m_{which}')
