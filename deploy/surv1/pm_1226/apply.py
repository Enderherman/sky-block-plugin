"""生存一区 12-26：求购指令并到 /pm。只改文字和任务条件，找不到或不止一处就整个不动。
用法：python -X utf8 apply.py <surv1 目录> <备份目录> [--dry]
"""
import os, shutil, sys

S, BAK = sys.argv[1], sys.argv[2]
DRY = '--dry' in sys.argv
P = 'plugins/'
REP = {
    P + 'SG-Qiugou/config.yml': [
        ("<click:run_command:'/qiugou'>", "<click:run_command:'/pm buy'>", 1),
        ('<gray>或输入/pm查看</gray>', '<gray>或输入 /pm buy 查看</gray>', 1)],
    # 「扣 5% 手续费」是旧说法：手续费早就改成发布的人付，交货的人拿全额
    P + 'zAuctionHouse/inventories/auction.yml': [(
        '        - "<gray>有货直接交，扣 5% 手续费后到账"\n        - "<gray>想收东西：手持物品输入 /qg fabu 单价 数量"\n',
        '        - "<gray>有货直接交，拿全额货款"\n        - "<gray>想收东西：手持物品输入 /pm buy 单价 数量"\n        - "<gray>我的求购 /pm my，取消 /pm cancel 编号"\n', 1)],
    P + 'SG-Quest/quests.yml': [
        ("        - '&f输入 &e/qg'\n", "        - '&f输入 &e/pm buy'\n", 1),
        ('          - qg\n          - qiugou\n', '          - pm buy\n          - qg\n          - qiugou\n', 1),
        ('          text: 输入过 /qg\n', '          text: 输入过 /pm buy\n', 1)],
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
