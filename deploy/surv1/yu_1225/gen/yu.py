"""鱼的名单：生成 SG-Yu 的 config.yml、MythicMobs 物品和回收价。价格 = 稀有 40~60、鱼王 300~500，雪地贵一半。"""
import yaml,os
R='/home/user/sky-block-plugin/'
Z=[
('he','河流湖泊','WATER_BUCKET','faster: 0.3',['河边、湖边，还有认不出是哪儿的水。','鱼多，做菜、交材料都用得上。'],[
 ('ji','鲫鱼','COD',8,30,'',''),('li','鲤鱼','COD',20,75,'',''),('cao','草鱼','COD',30,95,'',''),('lian','鲢鱼','SALMON',25,85,'',''),('huanggu','黄骨鱼','COD',8,28,'','night'),
 ('gui','鳜鱼','SALMON',20,60,'rare',''),('heman','河鳗','COD',40,110,'rare','night'),('xun','中华鲟','SALMON',150,380,'king','')],(40,50,350)),
('hai','大海','PRISMARINE_SHARD','twin: 0.25',['海里和沙滩边。','大家伙多，还常常一次上来两条。'],[
 ('xue','鳕鱼','COD',30,100,'',''),('shading','沙丁鱼','COD',10,25,'',''),('qing','鲭鱼','COD',20,50,'',''),('dahuang','大黄鱼','COD',20,60,'',''),('diao','鲷鱼','SALMON',20,70,'',''),
 ('shiban','石斑鱼','COD',40,150,'rare',''),('qi','旗鱼','SALMON',120,300,'rare','rain'),('jinqiang','蓝鳍金枪鱼','COD',150,400,'king','')],(40,60,400)),
('zhao','沼泽丛林','LILY_PAD','xp: 0.3',['沼泽、红树林和丛林里的水。','热带鱼多，练钓鱼技能最快。'],[
 ('niqiu','泥鳅','COD',8,25,'','rain'),('hei','黑鱼','COD',25,90,'',''),('luofei','罗非鱼','TROPICAL_FISH',12,45,'',''),('kongque','孔雀鱼','TROPICAL_FISH',2,6,'',''),('nian','鲶鱼','SALMON',30,130,'','night'),
 ('long','金龙鱼','TROPICAL_FISH',40,90,'rare',''),('shirenchang','食人鲳','TROPICAL_FISH',15,45,'rare','night'),('jugu','巨骨舌鱼','SALMON',150,350,'king','')],(50,50,400)),
('xue','雪地','SNOW_BLOCK','longer: 0.25',['雪原、冻河、冻洋和雪山。','鱼长得慢，个头大，稀有鱼最值钱。'],[
 ('gui2','鲑鱼','SALMON',40,120,'',''),('hongdian','红点鲑','SALMON',20,60,'',''),('hui','北极茴鱼','COD',20,50,'',''),('bing','冰鱼','COD',8,20,'',''),('gou','狗鱼','COD',40,120,'','night'),
 ('yinxue','银鳕鱼','COD',40,120,'rare',''),('jiguang','极光鱼','TROPICAL_FISH',20,60,'rare','night'),('diwang','霜冠帝王鲑','SALMON',100,180,'king','')],(65,85,550)),
('dong','地下溶洞','GLOW_BERRIES','mineral: 0.15\n    gem: 0.002',['地下深处、看不到天的水。','鱼钩会带上矿物，极少数时候有宝石。'],[
 ('mang','盲鱼','COD',5,12,'',''),('ba','洞穴鲃','COD',8,25,'',''),('denglong','灯笼鱼','SALMON',5,20,'',''),('dongyuan','洞螈','COD',15,30,'',''),('yanqiu','岩鳅','COD',10,28,'',''),
 ('ankang','荧光鮟鱇','PUFFERFISH',20,90,'rare',''),('shuijing','水晶鱼','TROPICAL_FISH',15,50,'rare',''),('shenyuan','深渊龙鱼','SALMON',100,260,'king','')],(50,50,450)),
]
c=open('/root/w/gen/yu_head.yml',encoding='utf8').read()
items='# 稀有鱼和鱼王（SG-Yu 钓出来的，内部名 SG_Yu_鱼的编号），用 /hs 卖给系统\n'; rec=''
for id,name,icon,bon,text,fish,pr in Z:
    c+=f"  {id}:\n    name: '{name}'\n    icon: {icon}\n    {bon}\n    text: ['{text[0]}', '{text[1]}']\n    fish:\n"
    ps=list(pr)
    for f,n,m,a,b,r,w in fish:
        c+=f"      {f}: '{n} {m} {a} {b}"+(f" {r}" if r else '')+(f" {w}" if w else '')+"'\n"
        if r:
            p=ps.pop(0)
            col='&b' if r=='rare' else '&6&l'
            items+=f"SG_Yu_{f}:\n  Id: {m}\n  Display: '{col}{n}'\n  Lore:\n  - '&7{name}里的{'稀有鱼' if r=='rare' else '鱼王'}'\n  - '&f用 &a/hs &f能卖 &6{p} 金币'\n  Enchantments:\n  - UNBREAKING:1\n  Hide:\n  - ENCHANTS\n\n"
            rec+=f"  yu_{f}:\n    name: {n}\n    category: animal\n    unit: 1\n    price: {p}\n    quota: 100\n    decay: false\n    icon: {m}\n    mythic:\n    - id: SG_Yu_{f}\n      material: {m}\n      name: {n}\n"
d=yaml.safe_load(c); ids=[f for z in d['zones'].values() for f in z['fish']]; assert len(ids)==len(set(ids))==40,len(set(ids))
yaml.safe_load(items); yaml.safe_load(rec)
D=R+'deploy/surv1/yu_1225/'; os.makedirs(D+'plugins/MythicMobs/Items',exist_ok=True)
open(R+'sg-yu/src/main/resources/config.yml','w').write(c)
open(D+'plugins/MythicMobs/Items/shengguang_yu.yml','w').write(items.rstrip()+'\n')
open(D+'recycle_add.yml','w').write(rec)
