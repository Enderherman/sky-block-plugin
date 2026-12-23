# 用法: python -I apply.py <部署包目录> <surv1目录>   只放文件和改一行配置，不重启。重复跑不会改第二次。
import sys, os, shutil, time, re
src, sv = sys.argv[1], sys.argv[2]; pl = os.path.join(sv, 'plugins'); up = os.path.join(pl, 'update')
bak = os.path.join(os.path.dirname(sv.rstrip('\\/')), '_build', 'limit_1223', 'bak', time.strftime('%Y%m%d_%H%M%S')); os.makedirs(bak); os.makedirs(up, exist_ok=True)
ws = os.path.join(pl, 'PlotSquared', 'config', 'worlds.yml'); t = open(ws, encoding='utf-8').read(); shutil.copy2(ws, bak)
if 'animal-cap' in t: print('worlds.yml 已有 animal-cap，跳过')
else:
    hits = re.findall(r'(?m)^    flags: \{\}[ \t]*$', t)
    if len(hits) != 1: sys.exit('worlds.yml 里 4 空格缩进的 flags: {} 有 %d 处，停止，什么都没放' % len(hits))
    t = re.sub(r'(?m)^    flags: \{\}[ \t]*$', '    flags:\n      animal-cap: 150', t)
    open(ws, 'w', encoding='utf-8', newline='\n').write(t); print('worlds.yml 已加 animal-cap: 150')
carry = [f for f in os.listdir(pl) if f.lower().startswith('sg-carry') and f.endswith('.jar')]
if len(carry) != 1: sys.exit('plugins 里 SG-Carry jar 有 %s，停止' % carry)
dst = os.path.join(up, carry[0])
if os.path.exists(dst): shutil.copy2(dst, os.path.join(bak, 'update_' + carry[0]))
shutil.copy2(os.path.join(pl, carry[0]), bak); shutil.copy2(os.path.join(src, 'bin', 'SG-Carry-1.4.0.jar'), dst); print('SG-Carry ->', dst)
for j in ('Insights-6.23.1.jar', 'ChunkSpawnerLimiter-5.1.0.jar'): shutil.copy2(os.path.join(src, 'bin', j), pl); print('放好', j)
for a in ('Insights', 'ChunkSpawnerLimiter'): shutil.copytree(os.path.join(src, a), os.path.join(pl, a), dirs_exist_ok=True); print('配置', a)
print('备份', bak)
