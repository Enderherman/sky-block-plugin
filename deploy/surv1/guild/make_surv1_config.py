# 生成生存一区 SG-Guild 配置：以 jar 里的默认 config.yml 为底，数据库段照搬 surv1 的 SG-Rank（连同一个 MySQL），
# 库名改 sg_surv1，公会世界改平地模式。
# 用法：python -X utf8 make_surv1_config.py <默认config.yml> <surv1 SG-Rank config.yml> <输出config.yml>
import sys, re
src, rank, out = sys.argv[1:4]
s = open(src, encoding='utf-8-sig').read()
r = open(rank, encoding='utf-8-sig').read()
db = re.search(r'^database:\n((?:[ \t]+.*\n)+)', r, re.M).group(0)
db = re.sub(r'(\n\s+name:\s*).*', r'\1sg_surv1', db, count=1)
s = re.sub(r'^database:\n((?:[ \t]+.*\n)+)', lambda m: db, s, count=1, flags=re.M)
def sub(pat, rep):
    global s
    if not re.search(pat, s, flags=re.M):
        raise SystemExit('没找到：' + pat)
    s = re.sub(pat, rep, s, count=1, flags=re.M)
sub(r'^server-id:.*$', 'server-id: surv1')
sub(r'^  - \{ level: 1,.*$', '  - { level: 1, cost: 0,      max-members: 10, max-side: 100 }')
sub(r'^  - \{ level: 2,.*$', '  - { level: 2, cost: 30000,  max-members: 15, max-side: 150 }')
sub(r'^  - \{ level: 3,.*$', '  - { level: 3, cost: 60000,  max-members: 20, max-side: 200 }')
sub(r'^  - \{ level: 4,.*$', '  - { level: 4, cost: 120000, max-members: 25, max-side: 250 }')
sub(r'^  - \{ level: 5,.*$', '  - { level: 5, cost: 200000, max-members: 30, max-side: 300 }')
sub(r'^  mode: island$', '  mode: flat')
sub(r'^  grid-spacing: .*$', '  grid-spacing: 320')
sub(r'^  grid-offset: .*$', '  grid-offset: 0')
sub(r'^  side-tiers: .*$', '  side-tiers: [100, 150, 200, 250, 300]')
sub(r'^  free-initial-side: .*$', '  free-initial-side: 100')
sub(r'^  price-per-block: .*$', '  price-per-block: 25')
sub(r'^  block-monster-spawn: .*$', '  block-monster-spawn: true')
open(out, 'w', encoding='utf-8').write(s)
print('ok')
