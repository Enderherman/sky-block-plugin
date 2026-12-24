import json,sys
from PIL import Image
m=json.load(open(sys.argv[1]))['blocks']
top={}
for x,y,z,b in m:
    if (x,z) not in top or y>top[(x,z)][0]: top[(x,z)]=(y,b)
C={'snow':(245,248,255),'ice':(160,200,255),'blue_ice':(120,170,250),'leaves':(30,90,40),'log':(90,60,30),'magenta':(220,40,200),'cyan':(20,200,210),'lime':(120,230,40),
'pink':(250,150,200),'light_blue':(90,180,240),'black':(25,25,30),'gray':(80,80,90),'red':(200,30,30),'white':(235,235,235),'gold':(250,210,40),'yellow':(250,230,60),
'green':(40,140,40),'orange':(240,130,20),'purple':(130,50,200),'brown':(120,75,40),'blackstone':(45,40,48),'sea_lantern':(200,240,240),'froglight':(240,230,180),
'glowstone':(250,220,120),'glass':(180,220,250),'obsidian':(30,15,50),'portal':(140,40,220),'planks':(70,45,25),'slime':(110,220,90),'wool':(200,200,200),'stone':(120,120,120)}
def col(b):
    for k in ['nether_portal','sea_lantern','froglight','blue_ice','light_blue','blackstone','leaves','log','slime','obsidian','glowstone','glass','planks','snow','ice','magenta','cyan','lime','pink','black','gray','red','white','gold','yellow','green','orange','purple','brown','stone','wool']:
        if k in b: return C.get('portal' if k=='nether_portal' else k,(150,150,150))
    return (150,150,150)
S=4; img=Image.new('RGB',(210*S,210*S),(10,10,25))
for (x,z),(y,b) in top.items():
    c=col(b); sh=min(1.3,0.75+(y-64)*0.02)
    c=tuple(min(255,int(v*sh)) for v in c)
    for i in range(S):
        for j in range(S): img.putpixel(((x+105)*S+i,(z+105)*S+j),c)
img.save(sys.argv[2])
