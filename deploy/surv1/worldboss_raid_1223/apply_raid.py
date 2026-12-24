"""世界 BOSS 多人讨伐：在线上文件上合并。用法 python -X utf8 -I apply_raid.py <surv1 目录> <本包目录> <备份目录> [--write]
只换 bosses.yml 的说明头和 SG_World_DuoLuo 段（其它首领保持线上原样）；sg_world_boss.yml 只追加 SG_World_QiuLong。"""
import sys, pathlib, shutil
srv, pkg, bak = map(pathlib.Path, sys.argv[1:4]); write = '--write' in sys.argv
rd = lambda p: p.read_text(encoding='utf-8-sig').replace('\r\n', '\n')
K = '  SG_World_DuoLuo:\n'
live_b = srv/'plugins/SG-PvE/bosses.yml'; live_m = srv/'plugins/MythicMobs/Mobs/sg_world_boss.yml'
lb, nb, lm, nm = rd(live_b), rd(pkg/'bosses.yml'), rd(live_m), rd(pkg/'sg_world_boss.yml')
assert lb.count(K) == 1 and nb.count(K) == 1 and lb.count('\nbosses:\n') == 1
tail = lb.split(K)[1]
assert not any(l.startswith('  ') and not l.startswith('   ') and l.strip() and not l.strip().startswith('#') for l in tail.split('\n')), '世界首领后面还有别的首领，停'
old_head, old_mid = lb.split('\nbosses:\n'); new_head = nb.split('\nbosses:\n')[0]
dbg = [l for l in old_head.split('\n') if l and not l.startswith('#')]
out_b = '\n'.join([new_head.rstrip()] + dbg) + '\n\nbosses:\n' + old_mid.split(K)[0] + K + nb.split(K)[1]
Q = 'SG_World_QiuLong:\n'
out_m = lm if Q in lm else lm.rstrip() + '\n\n' + Q + nm.split(Q)[1]
import yaml
b, o, n = yaml.safe_load(out_b), yaml.safe_load(lb), yaml.safe_load(nb)
for k in o['bosses']:
    if k != 'SG_World_DuoLuo':
        assert b['bosses'][k] == o['bosses'][k], k
assert b['bosses']['SG_World_DuoLuo'] == n['bosses']['SG_World_DuoLuo']
m, mo = yaml.safe_load(out_m), yaml.safe_load(lm)
assert all(m[k] == mo[k] for k in mo) and 'SG_World_QiuLong' in m
print('核对通过；非注释头部保留：', dbg, '；线上世界首领原段落共', len(tail.split('\n')), '行')
if write:
    bak.mkdir(parents=True, exist_ok=True)
    for p, t in ((live_b, out_b), (live_m, out_m)):
        shutil.copy2(p, bak/p.name); p.write_bytes(t.encode('utf-8')); print('已写', p)
