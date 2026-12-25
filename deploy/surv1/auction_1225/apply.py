"""生存一区 12-25 拍卖行：收回批量放物品的界面，/pm sell 照旧；数量超过一叠由 SG-Surv 1.3.0 从背包凑。
在 feedback_1225 之后跑。找不到或不止一处就整个不动。
用法：python -X utf8 apply.py <surv1 目录> <备份目录> [--dry]
"""
import os, shutil, sys

S, BAK = sys.argv[1], sys.argv[2]
DRY = '--dry' in sys.argv
P = 'plugins/zAuctionHouse/'
REP = {
    P + 'config.yml': [
        ('    enable-sell-inventory: true\n', '    enable-sell-inventory: false\n', 1),
        ('        display-name: price\n        required: false\n', '        display-name: price\n        required: true\n', 1),
        # 打包的一份在列表里只显示箱子，补一行总数
        ('  multiple-listed-auction-item:\n    - ""\n',
         '  multiple-listed-auction-item:\n    - ""\n    - "<white>▣ #fff2b3数量#8c8c8c: #ffd36b一共 %item_count% 个"\n', 1)],
    P + 'inventories/auction.yml': [(
        '        - "#ffd36b/pm sell #fff2b3<价格> [数量]"\n',
        '        - "#ffd36b/pm sell #fff2b3<价格> [数量]"\n'
        '        - "#8c8c8c数量超过手上那一叠，会从背包里凑，"\n'
        '        - "#8c8c8c打包成一份卖，价格是整份的总价。"\n', 1)],
}
out = {}
for f, reps in REP.items():
    raw = open(os.path.join(S, f), 'rb').read().decode('utf-8')
    crlf = '\r\n' in raw
    t = raw.replace('\r\n', '\n')
    for a, b, n in reps:
        if t.count(a) != n:
            sys.exit('没找到或数量不对，什么都没改：%s（%d 处，应为 %d）%r' % (f, t.count(a), n, a[:60]))
        t = t.replace(a, b)
    out[f] = (t.replace('\n', '\r\n') if crlf else t).encode('utf-8')
for f, data in out.items():
    p = os.path.join(S, f)
    print('会改' if DRY else '已改', f)
    if not DRY:
        b = os.path.join(BAK, f)
        os.makedirs(os.path.dirname(b), exist_ok=True)
        if not os.path.exists(b):
            shutil.copy2(p, b)
        open(p, 'wb').write(data)
