# 只读统计：从每日备份 zip（或存档目录）里数漏斗、方块实体和生物。不碰运行中的服务器。
# 用法: python -I scan_entities.py <surv1世界备份.zip 或 目录> <输出目录>
import sys, os, re, zipfile, zlib, gzip, struct, csv, time, collections
src, out = sys.argv[1], sys.argv[2]
os.makedirs(out, exist_ok=True)
S = struct
FIX = {1:1,2:2,3:4,4:8,5:4,6:8}

def skip(b, p, t):
    if t in FIX: return p+FIX[t]
    if t == 8: return p+2+S.unpack_from('>H', b, p)[0]
    if t in (7,11,12):
        return p+4+S.unpack_from('>i', b, p)[0]*{7:1,11:4,12:8}[t]
    if t == 9:
        it = b[p]; n = S.unpack_from('>i', b, p+1)[0]; p += 5
        if n <= 0: return p
        if it in FIX: return p+n*FIX[it]
        for _ in range(n): p = skip(b, p, it)
        return p
    if t == 10:
        while True:
            it = b[p]; p += 1
            if it == 0: return p
            p += 2+S.unpack_from('>H', b, p)[0]
            p = skip(b, p, it)
    raise ValueError('tag %d' % t)

def read(b, p, t):
    if t == 1: return S.unpack_from('>b', b, p)[0], p+1
    if t == 2: return S.unpack_from('>h', b, p)[0], p+2
    if t == 3: return S.unpack_from('>i', b, p)[0], p+4
    if t == 5: return S.unpack_from('>f', b, p)[0], p+4
    if t == 6: return S.unpack_from('>d', b, p)[0], p+8
    if t == 8:
        n = S.unpack_from('>H', b, p)[0]; return b[p+2:p+2+n].decode('utf-8','replace'), p+2+n
    return None, skip(b, p, t)

def compound(b, p, want, sub):
    """返回 want 里的标量、Pos，以及 sub 列表里的子复合标签"""
    d = {}
    while True:
        t = b[p]; p += 1
        if t == 0: return d, p
        n = S.unpack_from('>H', b, p)[0]; k = b[p+2:p+2+n]; p += 2+n
        if k in sub and t == 9:
            it = b[p]; c = S.unpack_from('>i', b, p+1)[0]; p += 5; L = []
            for _ in range(max(c,0)):
                if it == 10:
                    x, p = compound(b, p, want, sub); L.append(x)
                else: p = skip(b, p, it)
            d[k] = L
        elif k == b'Pos' and t == 9 and b[p] == 6:
            c = S.unpack_from('>i', b, p+1)[0]
            d[k] = S.unpack_from('>%dd' % c, b, p+5); p += 5+8*c
        elif k in want: d[k], p = read(b, p, t)
        else: p = skip(b, p, t)

def chunks(data):
    if len(data) < 8192: return
    for i in range(1024):
        o = S.unpack_from('>I', data, i*4)[0]; off, cnt = o >> 8, o & 255
        if off < 2 or cnt == 0: continue
        q = off*4096
        if q+5 > len(data): continue
        ln = S.unpack_from('>I', data, q)[0]; c = data[q+4]; raw = data[q+5:q+4+ln]
        try:
            if c == 2: yield i, zlib.decompress(raw)
            elif c == 1: yield i, gzip.decompress(raw)
            elif c == 3: yield i, raw
            else: bad['compression_%d' % c] += 1
        except Exception: bad['decompress'] += 1

def files():
    pat = re.compile(r'(?:.*/)?([^/]+)/(region|entities)/r\.(-?\d+)\.(-?\d+)\.mca$')
    if os.path.isdir(src):
        for r, _, fs in os.walk(src):
            for f in fs:
                p = os.path.join(r, f).replace('\\', '/'); m = pat.match(p)
                if m: yield m, p, (lambda p=p: open(p, 'rb').read())
    else:
        z = zipfile.ZipFile(src)
        for n in z.namelist():
            m = pat.match(n.replace('\\', '/'))
            if m: yield m, n, (lambda n=n: z.read(n))

bad = collections.Counter(); nchunk = collections.Counter()
tiles = collections.Counter(); ents = []; hop = []
W = {b'id', b'x', b'y', b'z', b'PersistenceRequired'}
t0 = time.time(); nf = 0
for m, name, get in files():
    world, kind, rx, rz = m[1], m[2], int(m[3]), int(m[4]); nf += 1
    try: data = get()
    except Exception as e: bad['read '+name] += 1; continue
    key = b'block_entities' if kind == 'region' else b'Entities'
    for i, b in chunks(data):
        cx, cz = rx*32+(i & 31), rz*32+(i >> 5)
        nchunk[world, kind] += 1
        # 空列表快速跳过: name + 类型0 + 长度0
        q = b.find(b'\x09'+S.pack('>H', len(key))+key)
        if q < 0 or b[q+3+len(key)+1:q+3+len(key)+5] == b'\0\0\0\0': continue
        try:
            nl = S.unpack_from('>H', b, 1)[0]
            root, _ = compound(b, 3+nl, W, {key, b'Passengers'})
        except Exception as e: bad['parse %s %s' % (world, kind)] += 1; continue
        for e in root.get(key, []):
            if kind == 'region':
                t = str(e.get(b'id')).replace('minecraft:', ''); tiles[world, cx, cz, t] += 1
                if t == 'hopper': hop.append((world, e.get(b'x'), e.get(b'y'), e.get(b'z')))
            else:
                st = [e]
                while st:
                    x = st.pop(); st += x.get(b'Passengers', [])
                    pos = x.get(b'Pos') or (0, 0, 0)
                    ents.append((world, str(x.get(b'id')).replace('minecraft:', ''), *[round(v, 1) for v in pos], x.get(b'PersistenceRequired') or 0))
    if nf % 50 == 0: print(nf, 'files', int(time.time()-t0), 's', flush=True)

def w(f, head, rows):
    with open(os.path.join(out, f), 'w', newline='', encoding='utf-8') as h:
        c = csv.writer(h); c.writerow(head); c.writerows(rows)
w('hoppers.csv', ['world','x','y','z'], hop)
w('entities.csv', ['world','type','x','y','z','persist'], ents)
w('tiles.csv', ['world','cx','cz','type','n'], [(*k, v) for k, v in tiles.items()])
w('meta.csv', ['key','n'], [('chunks %s %s' % k, v) for k, v in nchunk.items()] + [('BAD '+k, v) for k, v in bad.items()] + [('files', nf), ('seconds', int(time.time()-t0))])
print('done', nf, 'files; hoppers', len(hop), 'entities', len(ents), 'bad', dict(bad))
