"""把食肆放进主城：选址、清树、分截出图纸。用法 plan.py A|B"""
import sys,pickle,copy,math
sys.path.insert(0,'/root/w/gen'); import anvil, shisi, mesh
import numpy as np
which=sys.argv[1]; stage=int(sys.argv[2]) if len(sys.argv)>2 else 5
W=pickle.load(open('/root/w/map.pkl','rb')); W.a=W.a.copy()
SITE={'A':dict(o=(-12,64,55),front='east'),'B':dict(o=(84,64,-19),front='south')}[which]
st,L=shisi.stages(*SITE['o'],SITE['front'],None)
name=lambda b:b.partition('[')[0]
foot={(k[0],k[2]) for s in st for k in s}
xs=[p[0] for p in foot];zs=[p[1] for p in foot];print(which,'范围 x',min(xs),max(xs),'z',min(zs),max(zs))
TREE=lambda b:name(b).endswith(('_leaves','_log')) or name(b) in('bee_nest','vine')
# 占地里的树整棵清掉：从占地里碰到的树干和树叶开始，沿着树一路找
seen=set();q=[]
for x,z in foot:
    for y in range(65,90):
        if TREE(W.get(x,y,z)): q.append((x,y,z))
while q:
    c=q.pop()
    if c in seen: continue
    seen.add(c)
    if name(W.get(*c)).endswith('_log'):
        for dx in range(-1,2):
            for dy in range(-1,2):
                for dz in range(-1,2):
                    n=(c[0]+dx,c[1]+dy,c[2]+dz)
                    if n not in seen and name(W.get(*n)).endswith('_log') and min(xs)-6<=n[0]<=max(xs)+6 and min(zs)-6<=n[2]<=max(zs)+6: q.append(n)
logs=[c for c in seen if name(W.get(*c)).endswith('_log')]
alllog=[(x,y,z) for x in range(min(xs)-14,max(xs)+15) for z in range(min(zs)-14,max(zs)+15) for y in range(65,90) if name(W.get(x,y,z)).endswith('_log') and (x,y,z) not in seen]
import collections
def near(c,S,r=4): return any(abs(c[0]-l[0])+abs(c[1]-l[1])+abs(c[2]-l[2])<=r+1 for l in S)
kill=set(logs)
for x in range(min(xs)-7,max(xs)+8):
    for z in range(min(zs)-7,max(zs)+8):
        for y in range(65,90):
            b=W.get(x,y,z)
            if name(b).endswith('_leaves') and ((x,z) in foot or near((x,y,z),logs)) and ((x,z) in foot or not near((x,y,z),alllog,3)): kill.add((x,y,z))
odd=collections.Counter()
for x,z in foot:
    for y in range(65,90):
        b=W.get(x,y,z)
        if name(b)!='air':
            if not TREE(b) and mesh.opaque(b): odd[name(b)]+=1
            kill.add((x,y,z))
print('清树木花草',len(kill),'不是花草的',odd)
base={k:'air' for k in kill}
cum=[{**base,**s} for s in st]
PATH={'A':[(x,z) for x in range(-6,-1) for z in range(63,68)],'B':[(x,z) for x in range(73,76) for z in range(-13,-9)]}[which]
for x,z in PATH:
    if name(W.get(x,64,z)) in('grass_block','podzol'):
        for c in cum[1:]:
            c[(x,64,z)]='dirt_path' if (x*5+z*3)%7 else 'coarse_dirt'
            if name(W.get(x,65,z))!='air': c[(x,65,z)]='air'
for k,b in cum[stage].items(): W.set(*k,b)
pickle.dump((which,cum,L.o,L.r),open(f'/root/w/plan_{which}.pkl','wb'))
if __name__=='__main__' and len(sys.argv)>3:
    cx,cz=(min(xs)+max(xs))//2,(min(zs)+max(zs))//2; r=int(sys.argv[3])
    mesh.build(W,(max(-150,cx-r),min(150,cx+r),58,140,max(-150,cz-r),min(150,cz+r)),f'/root/w/r/m_{which}{stage}')
