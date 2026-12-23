"""核对杀戮尖塔的方块（只读，纯 Python）。
python -X utf8 check_world.py <region 目录> dump <输出.bin>     导出参考
python -X utf8 check_world.py <region 目录> diff <参考.bin> [ymin ymax]   和参考比，按楼层列出不一样的方块
"""
import collections
import json
import os
import struct
import sys
import zlib

X1, X2, Y1, Y2, Z1, Z2 = -46, 49, 63, 304, 254, 346


def nbt(b):
    p = 0

    def u(f, n):
        nonlocal p
        v = struct.unpack_from(">" + f, b, p)[0]
        p += n
        return v

    def s():
        nonlocal p
        n = u("H", 2)
        p += n
        return b[p - n:p].decode("utf-8", "replace")

    def val(t):
        nonlocal p
        if t == 1: return u("b", 1)
        if t == 2: return u("h", 2)
        if t == 3: return u("i", 4)
        if t == 4: return u("q", 8)
        if t == 5: return u("f", 4)
        if t == 6: return u("d", 8)
        if t == 7:
            n = u("i", 4); p += n; return b[p - n:p]
        if t == 8: return s()
        if t == 9:
            e = u("b", 1); n = u("i", 4); return [val(e) for _ in range(n)]
        if t == 10:
            d = {}
            while True:
                e = u("b", 1)
                if e == 0: return d
                k = s(); d[k] = val(e)
        if t in (11, 12):
            n = u("i", 4); w = 4 if t == 11 else 8; p += n * w
            return struct.unpack_from(f">{n}{'i' if t == 11 else 'Q'}", b, p - n * w)
        raise ValueError(t)
    u("b", 1); s()
    return val(10)


def load(d):
    w, h, l = X2 - X1 + 1, Y2 - Y1 + 1, Z2 - Z1 + 1
    pal, ids, vol = ["air"], {"air": 0}, bytearray(w * h * l)
    files = {}
    for cx in range(X1 >> 4, (X2 >> 4) + 1):
        for cz in range(Z1 >> 4, (Z2 >> 4) + 1):
            r = (cx >> 5, cz >> 5)
            if r not in files:
                files[r] = open(os.path.join(d, f"r.{r[0]}.{r[1]}.mca"), "rb").read()
            f = files[r]
            o = struct.unpack_from(">I", f, 4 * ((cx & 31) + (cz & 31) * 32))[0]
            if not o: continue
            a = (o >> 8) * 4096
            n, c = struct.unpack_from(">IB", f, a)
            raw = f[a + 5:a + 4 + n]
            if c == 1:
                import gzip; raw = gzip.decompress(raw)
            elif c == 2: raw = zlib.decompress(raw)
            elif c != 3: raise SystemExit(f"区块压缩方式 {c} 不认识")
            for sec in nbt(raw).get("sections", []):
                y0 = sec["Y"] * 16; bs = sec.get("block_states")
                if not bs or y0 > Y2 or y0 + 15 < Y1: continue
                P = []
                for e in bs["palette"]:
                    if isinstance(e, dict) and "" in e: e = e[""]  # 26.3 起混合列表会包一层
                    nm = (e if isinstance(e, str) else e.get("Name") or e["id"]).replace("minecraft:", "")
                    if nm in ("cave_air", "void_air"): nm = "air"
                    if nm not in ids: ids[nm] = len(pal); pal.append(nm)
                    P.append(ids[nm])
                D = bs.get("data"); bits = max(4, (len(P) - 1).bit_length()); per = 64 // bits; m = (1 << bits) - 1
                for i in range(4096):
                    x, z, y = cx * 16 + (i & 15), cz * 16 + ((i >> 4) & 15), y0 + (i >> 8)
                    if X1 <= x <= X2 and Z1 <= z <= Z2 and Y1 <= y <= Y2:
                        v = P[(D[i // per] >> (bits * (i % per))) & m] if D else P[0]
                        if v: vol[((y - Y1) * l + z - Z1) * w + x - X1] = v
    return pal, vol


pal, vol = load(sys.argv[1])
if sys.argv[2] == "dump":
    h = json.dumps(pal).encode()
    open(sys.argv[3], "wb").write(zlib.compress(struct.pack(">I", len(h)) + h + bytes(vol), 9))
    print("方块种类", len(pal), "非空气", sum(1 for v in vol if v))
else:
    b = zlib.decompress(open(sys.argv[3], "rb").read())
    n = struct.unpack_from(">I", b)[0]
    rp, rv = json.loads(b[4:4 + n]), b[4 + n:]
    lo, hi = (int(sys.argv[4]), int(sys.argv[5])) if len(sys.argv) > 5 else (Y1, Y2)
    w, l = X2 - X1 + 1, Z2 - Z1 + 1
    cnt, ex, tot = collections.defaultdict(collections.Counter), {}, 0
    for i in range(len(vol)):
        y = Y1 + i // (w * l)
        if lo <= y <= hi and pal[vol[i]] != rp[rv[i]]:
            fl = min(9, (y - 63) // 24 + 1); k = (rp[rv[i]], pal[vol[i]]); tot += 1
            cnt[fl][k] += 1
            ex.setdefault((fl, k), (X1 + i % w, y, Z1 + i // w % l))
    print("不一样的方块", tot)
    for fl in sorted(cnt):
        print(f"{fl}F {sum(cnt[fl].values())} 个")
        for k, c in cnt[fl].most_common(25):
            print(f"   应为 {k[0]} 实际 {k[1]} ×{c} 例 {ex[(fl, k)]}")
