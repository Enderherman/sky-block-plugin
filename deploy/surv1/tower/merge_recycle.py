# 把 sky1 回收表里「刷怪区战利品」（category: loot）的分类和条目并进 surv1 回收表。纯文本合并，保留注释。
# 用法：python -X utf8 merge_recycle.py <sky1 recycle.yml> <surv1 recycle.yml>   （会先备份 surv1 的为 .bak_20261208_loot）
import sys, re, shutil

def split(text):
    """返回 (头部, {section: [(key, block_text)]}, 顺序)；只认 categories / groups 两个顶层段"""
    if not text.endswith('\n'):
        text += '\n'
    lines = text.splitlines(keepends=True)
    secs, cur, head, order = {}, None, [], []
    for ln in lines:
        m = re.match(r'^(\S[^:]*):\s*$', ln)
        if m:
            cur = m.group(1); secs[cur] = []; order.append(cur); continue
        if cur is None:
            head.append(ln); continue
        m2 = re.match(r'^  (\S[^:]*):\s*$', ln)
        if m2:
            secs[cur].append([m2.group(1), ln])
        elif secs[cur]:
            secs[cur][-1][1] += ln
        else:
            secs[cur].append(['', ln])
    return ''.join(head), secs, order

sky, surv = sys.argv[1], sys.argv[2]
_, ss, _ = split(open(sky, encoding='utf-8-sig').read())
text = open(surv, encoding='utf-8-sig').read()
head, vs, order = split(text)

loot_groups = [b for b in ss['groups'] if re.search(r'^    category:\s*loot\s*$', b[1], re.M)]
have_g = {k for k, _ in vs['groups']}
have_c = {k for k, _ in vs['categories']}
add_c = [b for b in ss['categories'] if b[0] == 'loot' and 'loot' not in have_c]
add_g = [b for b in loot_groups if b[0] not in have_g]
vs['categories'] += add_c
vs['groups'] += add_g
shutil.copy(surv, surv + '.bak_20261208_loot')
out = head + ''.join(f'{s}:\n' + ''.join(b for _, b in vs[s]) for s in order)
open(surv, 'w', encoding='utf-8').write(out)
print(f'加分类 {len(add_c)}，加战利品条目 {len(add_g)}（sky1 共 {len(loot_groups)} 条）：', ' '.join(k for k, _ in add_g))
