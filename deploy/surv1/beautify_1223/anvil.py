import zlib,gzip,struct,numpy as np,io
def rd(b):
    p=0
    U=struct.unpack_from
    def s():
        nonlocal p
        n=U('>H',b,p)[0];p+=2;v=b[p:p+n].decode('utf8','replace');p+=n;return v
    def pl(t):
        nonlocal p
        if t==1:v=U('>b',b,p)[0];p+=1;return v
        if t==2:v=U('>h',b,p)[0];p+=2;return v
        if t==3:v=U('>i',b,p)[0];p+=4;return v
        if t==4:v=U('>q',b,p)[0];p+=8;return v
        if t==5:v=U('>f',b,p)[0];p+=4;return v
        if t==6:v=U('>d',b,p)[0];p+=8;return v
        if t in(7,11,12):
            n=U('>i',b,p)[0];p+=4;d={7:'>i1',11:'>i4',12:'>i8'}[t];sz=int(d[-1])
            v=np.frombuffer(b,d,n,p);p+=n*sz;return v
        if t==8:return s()
        if t==9:
            k=b[p];n=U('>i',b,p+1)[0];p+=5;return [pl(k) for _ in range(n)]
        if t==10:
            o={}
            while 1:
                k=b[p];p+=1
                if k==0:return o
                nm=s();o[nm]=pl(k)
    t=b[p];p+=1;s();return pl(t)
def chunks(path):
    d=open(path,'rb').read()
    if len(d)<8192:return
    for i in range(1024):
        o=int.from_bytes(d[i*4:i*4+3],'big')*4096
        if not o:continue
        n=int.from_bytes(d[o:o+4],'big');c=d[o+4]
        if c&128: print('external chunk',path,i);continue
        r=d[o+5:o+4+n]
        yield rd(zlib.decompress(r) if c==2 else gzip.decompress(r) if c==1 else r)
def st(p):
    if isinstance(p,dict) and '' in p:p=p['']
    if isinstance(p,str):return p.replace('minecraft:','')
    n=(p.get('Name') or p.get('id')).replace('minecraft:','');pr=p.get('Properties') or p.get('properties')
    return n+('['+','.join(f'{k}={v}' for k,v in sorted(pr.items()))+']' if pr else '')
class World:
    # box x,z -176..175 , y 40..231
    def __init__(s,x0=-176,z0=-176,nx=352,nz=352,y0=40,ny=192):
        s.x0,s.y0,s.z0=x0,y0,z0;s.a=np.zeros((ny,nz,nx),np.uint16);s.pal=['air'];s.ix={'air':0};s.be={}
    def id(s,b):
        if b not in s.ix:s.ix[b]=len(s.pal);s.pal.append(b)
        return s.ix[b]
    def load(s,paths):
        for f in paths:
            for c in chunks(f):
                X=c['xPos']*16-s.x0;Z=c['zPos']*16-s.z0
                if not(0<=X<s.a.shape[2] and 0<=Z<s.a.shape[1]):continue
                for e in c.get('block_entities',[]):s.be[(e['x'],e['y'],e['z'])]=e
                for q in c['sections']:
                    Y=q['Y']*16-s.y0
                    if not(-15<=Y<s.a.shape[0]) or 'block_states' not in q:continue
                    bs=q['block_states'];pp=bs['palette']
                    ids=np.array([s.id(st(p)) for p in pp],np.uint16)
                    if len(pp)==1:v=np.full((16,16,16),ids[0],np.uint16)
                    else:
                        L=bs['data'].astype('>u8').astype('u8');bits=max(4,(len(pp)-1).bit_length());per=64//bits
                        k=np.stack([(L>>np.uint64(j*bits))&np.uint64((1<<bits)-1) for j in range(per)],1).reshape(-1)[:4096]
                        v=ids[k.astype(int)].reshape(16,16,16)
                    a=max(0,-Y);b=min(16,s.a.shape[0]-Y)
                    s.a[Y+a:Y+b,Z:Z+16,X:X+16]=v[a:b]
    def get(s,x,y,z):
        i,j,k=y-s.y0,z-s.z0,x-s.x0
        if 0<=i<s.a.shape[0] and 0<=j<s.a.shape[1] and 0<=k<s.a.shape[2]:return s.pal[s.a[i,j,k]]
        return 'air'
    def set(s,x,y,z,b):s.a[y-s.y0,z-s.z0,x-s.x0]=s.id(b)
