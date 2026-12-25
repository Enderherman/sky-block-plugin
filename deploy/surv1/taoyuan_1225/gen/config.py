"""生成 SG-Taoyuan 的默认 config.yml：菜的 value 按回收价和优质作物的稀有程度算出来。"""
import yaml
P=dict(WHEAT=.4,CARROT=.2,POTATO=.2,BEETROOT=.4,SUGAR=.5,PUMPKIN=.3,COCOA_BEANS=1,KELP=.3,DRIED_KELP=.3,RED_MUSHROOM=1,BROWN_MUSHROOM=1,HONEY_BOTTLE=8,BEEF=2,MUTTON=2,CHICKEN=.5,EGG=.25,COD=1,SALMON=1,TROPICAL_FISH=5)
D=[
('caibao','&a田园蔬菜煲','RABBIT_STEW','FARM','good:CARROT 2,good:POTATO 2,good:BEETROOT 1,BROWN_MUSHROOM 4',None,'地里有什么，锅里就有什么。'),
('nanguafan','&6南瓜饭','PUMPKIN_PIE','FARM','good:WHEAT 3,PUMPKIN 8,SUGAR 4',None,'金黄软糯，锅巴要抢着吃。'),
('mantou','&f麦香馒头','BREAD','FARM','good:WHEAT 4,SUGAR 2',None,'刚出笼，掰开还冒热气。'),
('luosong','&c&l罗宋汤','BEETROOT_SOUP','FARM','good:BEETROOT 5,good:POTATO 3,good:CARROT 3,BEEF 6','SG_ShiPu_LuoSong','红亮亮一大碗，越熬越香。'),
('dunrou','&6矿工炖肉','MUSHROOM_STEW','MINE','good:POTATO 3,good:CARROT 1,BEEF 4',None,'下井前来一碗，抡镐都带风。'),
('tudouniurou','&6土豆烧牛肉','COOKED_BEEF','MINE','good:POTATO 4,BEEF 5',None,'土豆炖得起沙，汤汁拌饭最好。'),
('kaoyangpai','&6烤羊排','COOKED_MUTTON','MINE','good:WHEAT 2,good:POTATO 1,MUTTON 5',None,'外皮焦脆，滋滋冒油。'),
('tieguo','&c&l铁锅炖鱼','COOKED_COD','MINE','good:POTATO 5,good:WHEAT 4,COD 6,SALMON 4','SG_ShiPu_TieGuo','大铁锅贴一圈饼子，咕嘟咕嘟。'),
('changshou','&d&l桃源长寿面','SUSPICIOUS_STEW','HEART','good:WHEAT 8,good:CARROT 3,EGG 8,CHICKEN 4','SG_ShiPu_ChangShou','一碗只有一根面，别咬断。'),
('yutang','&b鲑鱼豆腐汤','COOKED_SALMON','HEART','good:WHEAT 2,good:CARROT 2,SALMON 5',None,'汤色奶白，喝完浑身都暖。'),
('mizhiji','&e蜂蜜烤鸡','COOKED_CHICKEN','HEART','good:WHEAT 2,CHICKEN 6,HONEY_BOTTLE 1',None,'刷了三遍蜜，亮得能照人。'),
('zaguoyu','&3&l渔夫杂鱼锅','BEETROOT_SOUP','FISH','good:POTATO 4,good:BEETROOT 3,COD 5,SALMON 3,TROPICAL_FISH 1','SG_ShiPu_YuFu','今天钓到什么，就煮什么。'),
('haidai','&3海带鲜汤','DRIED_KELP','FISH','good:CARROT 2,KELP 12,COD 3',None,'喝一口，就知道鱼在哪儿。'),
('quqi','&6可可曲奇','COOKIE','ROAD','good:COCOA_BEANS 2,good:WHEAT 1,SUGAR 4',None,'揣一包在兜里，边走边吃。'),
('huluobosu','&6胡萝卜酥饼','GOLDEN_CARROT','ROAD','good:CARROT 4,good:WHEAT 1,EGG 4',None,'兔子看了都走不动路。'),
('nanguapai','&6南瓜派','PUMPKIN_PIE','ROAD','good:WHEAT 2,PUMPKIN 6,EGG 4,SUGAR 2',None,'切成小块，路上分给朋友。'),
]
def price(c):
    k,n=c.split(); n=int(n)
    return n*(P[k[5:]]/.15 if k.startswith('good:') else P[k])
out=[]
for i,n,l,k,c,s,t in D:
    c=c.split(','); v=round(sum(map(price,c)))
    out.append(f"  {i}: {{name: '{n}', look: {l}, kind: {k}, minutes: {120 if s else 60}, value: {v}"+(f", scroll: {s}" if s else '')+f",\n    cost: [{', '.join(repr(x) for x in c)}], story: ['{t}']}}")
    print(n,v)
txt=open('/root/w/gen/config_head.yml',encoding='utf8').read()+'\n'.join(out)+'\n'
yaml.safe_load(txt)
open('/home/user/sky-block-plugin/sg-taoyuan/src/main/resources/config.yml','w',encoding='utf8').write(txt)
