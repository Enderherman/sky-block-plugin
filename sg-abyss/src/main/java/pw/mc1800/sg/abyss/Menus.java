package pw.mc1800.sg.abyss;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 所有界面。每格要做的事直接挂在 Page 上，监听器只管转发点击。 */
final class Menus {

    static final class Page implements InventoryHolder {
        final Map<Integer, Runnable> clicks = new HashMap<>();
        private final Inventory inv;

        Page(int size, String title, Material back) {
            inv = Bukkit.createInventory(this, size, Text.c(title));
            for (int i = 0; i < size; i++) {
                inv.setItem(i, Text.icon(back, 1, "&r", List.of(), false));
            }
        }

        void put(int slot, Material m, int amount, String name, List<String> lore, boolean glow, Runnable click) {
            inv.setItem(slot, Text.icon(m, amount, name, lore, glow));
            if (click != null) {
                clicks.put(slot, click);
            }
        }

        void put(int slot, Material m, String name, List<String> lore, Runnable click) {
            put(slot, m, 1, name, lore, false, click);
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    /** 首页里挑好的起点和侵蚀，只记到下次打开。 */
    private static final Map<UUID, int[]> SETUP = new HashMap<>();

    private Menus() {
    }

    static void forget(UUID id) {
        SETUP.remove(id);
    }

    private static void back(AbyssPlugin pl, Page g, Player p) {
        g.put(45, Material.ARROW, "&f&l返回", List.of(), () -> home(pl, p));
        close(g, p);
    }

    private static void close(Page g, Player p) {
        g.put(49, Material.BARRIER, "&c&l关闭", List.of(), p::closeInventory);
    }

    private static void no(Player p, String s) {
        p.sendMessage(Text.c(Text.TAG + "&c" + s));
        p.playSound(p, Sound.ENTITY_VILLAGER_NO, 0.6f, 1f);
    }

    // ---------- 首页 ----------

    static void home(AbyssPlugin pl, Player p) {
        Run r = pl.run(p);
        if (r != null) {
            status(pl, r, r.member(p));
            return;
        }
        UUID id = p.getUniqueId();
        Store st = pl.store();
        pl.backfill(p);
        int[] set = SETUP.computeIfAbsent(id, k -> new int[]{1, 0});
        Parties.Party y = pl.parties().get(p);
        boolean lead = y == null || y.leader().equals(id);
        Page g = new Page(54, "&8深渊之塔", Material.BLACK_STAINED_GLASS_PANE);
        int skip = pl.getConfig().getInt("skip-seconds", 20);
        g.put(11, Material.BOOK, "&e&l怎么玩", List.of(
                "&f每清一层，自己挑下一层去哪：",
                "&c战斗&f、&6精英&f、&e宝箱&f、&a商人&f、&a营地&f、&d奇遇",
                "&f打完选祝福，&d同一派凑够 4 级、8 级有共鸣",
                "&f精英和首领给 &6遗物&f，整局有效",
                "&f每 5 层一个首领，&c地上的预警要躲开",
                "&f" + skip + " 秒内清完一层，&a直接跳过下一层",
                "&f首领前一层不会被跳过，一定有&a商人&f和&a营地",
                "&f选祝福、选路超过 " + pl.getConfig().getInt("choose-seconds", 45) + " 秒，会自动替你选",
                "",
                "&f你自己的装备和技能照常有用",
                "&a死亡不掉落 &f· &6不死图腾&f拿在手里能保命，每局最多用 &e" + pl.totemLimit() + " &f个",
                "&f图腾打劫掠塔最好拿，先用祝福和遗物的复活，最后才用它",
                "&c服务器重启会中断这一局&f，按已经清完的层数发奖"), null);
        List<String> go = new ArrayList<>();
        go.add("&f从第 &d" + set[0] + " &f层开始" + (set[1] > 0 ? "，侵蚀 &c" + set[1] : ""));
        go.add(y == null ? "&f单人" : "&f队伍 " + y.members.size() + " 人");
        go.add("");
        go.add(lead ? "&e点击出发" : "&7等队长出发");
        g.put(13, Material.ENDER_EYE, 1, "&5&l进入深渊之塔", go, true, () -> {
            p.closeInventory();
            pl.depart(p, set[0], set[1]);
        });
        g.put(15, Material.GOLD_INGOT, "&6&l奖励", rewardLore(pl, p), null);

        g.put(29, Material.LADDER, "&b&l起点：第 " + set[0] + " 层", List.of(
                "&f最高到过第 15 层，就能从第 11 层开始",
                "&f到过第 25 层，能从第 21 层开始，往后类推",
                "&f每高 10 层补 4 个珍品祝福和 1 件遗物",
                "&7跳过的层没有金币和碎片",
                "", "&e点击切换"), () -> {
            set[0] = st.best(id) >= set[0] + 14 ? set[0] + 10 : 1;
            home(pl, p);
        });
        int max = Math.min(st.heat(id), pl.getConfig().getInt("heat.max", 10));
        g.put(30, Material.WITHER_ROSE, Math.max(1, set[1]), "&c&l侵蚀：" + set[1] + " &7/ " + max, List.of(
                "&f每级：怪的生命 +" + pct(pl, "heat.hp", 0.08) + "、攻击 +" + pct(pl, "heat.damage", 0.06),
                "&f每级：&d深渊碎片 +" + pct(pl, "heat.shards", 0.15),
                "&f用最高侵蚀打过第 " + pl.getConfig().getInt("heat.unlock-floor", 20) + " 层，解锁下一级",
                "", max > 0 ? "&e点击切换" : "&7还没解锁"), false, () -> {
            set[1] = set[1] >= max ? 0 : set[1] + 1;
            home(pl, p);
        });
        g.put(31, Material.PLAYER_HEAD, "&a&l队伍" + (y == null ? "" : " &7（" + y.members.size() + "/" + Parties.MAX + "）"), List.of(
                "&f最多 4 个人一起爬，怪会变多变硬",
                "&f倒下了，队友清完这一层就能站起来",
                "&f奖励每人一份，不用分", "", "&e点击打开"), () -> party(pl, p));
        g.put(32, Material.NETHER_STAR, "&d&l天赋", List.of(
                "&f用深渊碎片升级，永久有效，只在塔里起作用",
                "&f你有 &d" + Text.num(st.shards(id)) + " &f碎片", "", "&e点击打开"), () -> talents(pl, p));
        g.put(33, Material.ENDER_CHEST, "&d&l碎片宝库", List.of(
                "&f用深渊碎片换材料，每周限量", "", "&e点击打开"), () -> vault(pl, p));

        g.put(39, Material.ENCHANTED_BOOK, "&b&l祝福图鉴", List.of("&f" + Bless.values().length + " 种祝福、6 个流派的共鸣", "", "&e点击查看"),
                () -> blessBook(pl, p));
        g.put(40, Material.GOLDEN_SWORD, "&e&l每周排行榜", List.of("&f单人榜和组队榜，每周一 4 点结算", "", "&e点击查看"), () -> board(pl, p));
        g.put(41, Material.TOTEM_OF_UNDYING, "&6&l遗物图鉴", List.of("&f花碎片解锁新遗物，以后就能在塔里碰到", "", "&e点击查看"),
                () -> relicBook(pl, p));
        g.put(53, Material.PAPER, "&b&l我的纪录", List.of(
                "&f最高：&d" + st.best(id) + " &f层",
                "&f今天最高：&a" + st.todayBest(id) + " &f层",
                "&f打过：&7" + st.runs(id) + " &f局"), null);
        g.put(45, Material.ARROW, "&f&l返回总菜单", List.of(), () -> {
            p.closeInventory();
            p.performCommand("caidan");
        });
        close(g, p);
        p.openInventory(g.getInventory());
    }

    private static String pct(AbyssPlugin pl, String key, double def) {
        return Math.round(pl.getConfig().getDouble(key, def) * 100) + "%";
    }

    private static List<String> rewardLore(AbyssPlugin pl, Player p) {
        List<String> l = new ArrayList<>();
        l.add("&f打到第 10 层：&6" + Text.num(pl.goldAt(10)) + " 金币 &f和 &d" + pl.shardsAt(10) + " 碎片");
        l.add("&f打到第 20 层：&6" + Text.num(pl.goldAt(20)) + " 金币 &f和 &d" + pl.shardsAt(20) + " 碎片");
        l.add("");
        l.add("&f首领层另给：");
        for (int f : pl.bossRewardFloors()) {
            l.add("&7 · &f第 " + f + " 层：&d" + pl.bossReward(f).getString("text", ""));
        }
        l.add("");
        l.add("&7今天已经打过的层（" + pl.store().todayBest(p.getUniqueId()) + " 层以内）");
        l.add("&7金币给 " + pct(pl, "rewards.repeat-ratio", 0.15) + "，碎片给 " + pct(pl, "shards.repeat-ratio", 0.4) + "，首领奖励不重复给");
        l.add("&7每天凌晨 " + pl.getConfig().getInt("rewards.day-start-hour", 4) + " 点重新算");
        return l;
    }

    // ---------- 塔里的状态 ----------

    static void status(AbyssPlugin pl, Run r, Member m) {
        if (r.state() == Run.State.CHOOSE && m.current != null) {
            choice(m);
            return;
        }
        Page g = new Page(54, "&8第 " + r.floor() + " 层 · 你的状态", Material.BLACK_STAINED_GLASS_PANE);
        int s = 0;
        for (Map.Entry<Bless, Integer> e : m.blessings().entrySet()) {
            if (s < 27) {
                g.put(s++, e.getKey().icon, e.getValue(), e.getKey().title + (e.getKey().fusion() ? "" : " &f" + e.getValue() + " 级"),
                        List.of(e.getKey().schoolText(), "", e.getKey().describe(e.getValue())), e.getKey().fusion(), null);
            }
        }
        s = 27;
        for (Relic x : m.relics()) {
            if (s < 45) {
                g.put(s++, x.icon, 1, x.title, List.of("&7" + x.desc), true, null);
            }
        }
        List<String> l = new ArrayList<>();
        for (School c : School.values()) {
            int n = m.resonance(c);
            l.add(c.title + " &f" + m.points(c) + " 级" + (n > 0 ? " &a共鸣 " + (n == 2 ? "II" : "I") : ""));
        }
        g.put(47, Material.AMETHYST_SHARD, "&d&l流派", l, null);
        g.put(49, Material.GOLD_NUGGET, "&e&l塔币 " + m.coins, List.of("&f重抽次数：" + m.rerolls, "&f还能原地站起：" + m.revives.size() + " 次",
                "&f击杀：" + m.kills), null);
        g.put(51, Material.OAK_DOOR, "&c&l离开深渊之塔", List.of("&f离开就结算你这一局", "", "&e点击离开"), () -> {
            m.player.closeInventory();
            pl.leave(m, AbyssPlugin.End.LEAVE);
        });
        m.player.openInventory(g.getInventory());
    }

    // ---------- 塔里的选择 ----------

    private static final int[][] SPOTS = {{}, {13}, {11, 15}, {11, 13, 15}, {10, 12, 14, 16}};

    static void choice(Member m) {
        Choice c = m.current;
        if (c == null) {
            return;
        }
        int n = c.options.size();
        boolean big = n > 4;
        Page g = new Page(big ? 36 : 27, c.title, Material.PURPLE_STAINED_GLASS_PANE);
        for (int i = 0; i < n; i++) {
            Choice.Option o = c.options.get(i);
            int slot = big ? 10 + i / 7 * 9 + i % 7 : SPOTS[n][i];
            int at = i;
            g.put(slot, o.icon, o.amount, o.name, o.lore, o.glow, () -> m.run.pick(m, c, at));
        }
        int row = big ? 27 : 18;
        g.put(row + 3, Material.GOLD_NUGGET, "&e塔币 " + m.coins, List.of("&f在商人那里花，这一局结束就没了"), null);
        if (c.reroll != null) {
            g.put(row + 5, m.rerolls > 0 ? Material.QUARTZ : Material.GRAY_DYE, "&f换一批 &7（还能换 " + m.rerolls + " 次）",
                    List.of("&e点击重抽"), () -> m.run.reroll(m, c));
        }
        m.player.openInventory(g.getInventory());
    }

    // ---------- 天赋、宝库、图鉴 ----------

    private static final int[] GRID = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40, 41, 42, 43};

    static void talents(AbyssPlugin pl, Player p) {
        UUID id = p.getUniqueId();
        Store st = pl.store();
        Page g = new Page(54, "&8天赋 · 你有 " + Text.num(st.shards(id)) + " 碎片", Material.MAGENTA_STAINED_GLASS_PANE);
        int[] at = {10, 12, 14, 16, 19, 21, 23, 25, 28, 30, 32, 34};
        for (Talent t : Talent.values()) {
            int l = st.talent(id, t);
            boolean full = l >= t.max;
            List<String> lore = new ArrayList<>();
            lore.add("&f等级 &d" + l + " &7/ " + t.max);
            if (l > 0) {
                lore.add("&f现在：" + t.describe(l));
            }
            if (!full) {
                lore.add("&f下一级：" + t.describe(l + 1));
            }
            lore.add("");
            lore.add(full ? "&a已经满级" : st.shards(id) >= t.cost(l) ? "&e点击升级，花 " + t.cost(l) + " 碎片" : "&c还要 " + t.cost(l) + " 碎片");
            g.put(at[t.ordinal()], t.icon, Math.max(1, l), t.title, lore, full, full ? null : () -> {
                if (st.upgrade(id, t)) {
                    p.playSound(p, Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
                    talents(pl, p);
                } else {
                    no(p, "深渊碎片不够");
                }
            });
        }
        g.put(47, Material.BOOK, "&e&l碎片从哪来", List.of("&f在塔里每清一层都有，首领层更多",
                "&f侵蚀越高给得越多", "&7同一天重复打过的层给 " + pct(pl, "shards.repeat-ratio", 0.4)), null);
        back(pl, g, p);
        p.openInventory(g.getInventory());
    }

    static void vault(AbyssPlugin pl, Player p) {
        UUID id = p.getUniqueId();
        Store st = pl.store();
        Page g = new Page(54, "&8碎片宝库 · 你有 " + Text.num(st.shards(id)) + " 碎片", Material.MAGENTA_STAINED_GLASS_PANE);
        ConfigurationSection s = pl.getConfig().getConfigurationSection("vault");
        int i = 0;
        for (String key : s == null ? List.<String>of() : new ArrayList<>(s.getKeys(false))) {
            ConfigurationSection c = s.getConfigurationSection(key);
            Material m = c == null ? null : Material.matchMaterial(c.getString("icon", "PAPER"));
            if (m == null || i >= GRID.length) {
                continue;
            }
            int price = c.getInt("price");
            int limit = c.getInt("weekly");
            int n = st.bought(id, key);
            g.put(GRID[i++], m, 1, c.getString("name", key), List.of(
                    "&f价钱：&d" + price + " 碎片", "&f这周还能换 &a" + Math.max(0, limit - n) + " &7/ " + limit, "",
                    n >= limit ? "&7下周一 4 点刷新" : "&e点击兑换"), false, () -> {
                if (st.bought(id, key) >= limit) {
                    no(p, "这周换满了，下周一再来");
                } else if (!st.buy(id, key, price, limit)) {
                    no(p, "深渊碎片不够");
                } else {
                    List<String> cmd = new ArrayList<>();
                    c.getStringList("commands").forEach(x -> cmd.add(x.replace("{player}", p.getName())));
                    pl.run(cmd);
                    p.playSound(p, Sound.ENTITY_ITEM_PICKUP, 0.8f, 1.2f);
                    p.sendMessage(Text.c(Text.TAG + "换到了 " + c.getString("name", key)));
                    vault(pl, p);
                }
            });
        }
        back(pl, g, p);
        p.openInventory(g.getInventory());
    }

    static void blessBook(AbyssPlugin pl, Player p) {
        Page g = new Page(54, "&8祝福图鉴", Material.BLACK_STAINED_GLASS_PANE);
        int row = 0;
        for (School s : School.values()) {
            // 一行一派：派名 + 5 种祝福；最后两格放融合祝福
            g.put(row * 9 + 1, s.icon, 1, s.title + "&f&l派", List.of("&f凑够 " + School.NEED_1 + " 级：&a共鸣 I", "&7" + s.one, "",
                    "&f凑够 " + School.NEED_2 + " 级：&a共鸣 II", "&7" + s.two), true, null);
            int i = 2;
            for (Bless b : Bless.values()) {
                if (b.school == s && !b.fusion()) {
                    g.put(row * 9 + i++, b.icon, b.title, List.of("&81 级 " + b.describe(1), "&82 级 " + b.describe(2), "&83 级 " + b.describe(3)), null);
                }
            }
            row++;
        }
        int f = 0;
        for (Bless b : Bless.values()) {
            if (b.fusion()) {
                g.put(f++ * 9 + 8, b.icon, 1, b.title, List.of(b.schoolText(), "&f两派各有 2 级以上才会出现", "", b.describe(1)), true, null);
            }
        }
        g.put(45, Material.ARROW, "&f&l返回", List.of(), () -> home(pl, p));
        p.openInventory(g.getInventory());
    }

    static void relicBook(AbyssPlugin pl, Player p) {
        UUID id = p.getUniqueId();
        Store st = pl.store();
        Page g = new Page(54, "&8遗物图鉴 · 你有 " + Text.num(st.shards(id)) + " 碎片", Material.ORANGE_STAINED_GLASS_PANE);
        int i = 0;
        for (Relic r : Relic.values()) {
            boolean has = st.unlocked(id).contains(r);
            g.put(GRID[i++], has ? r.icon : Material.GRAY_DYE, 1, r.title, List.of("&7" + r.desc, "",
                    has ? "&a已解锁，会在塔里出现" : "&e点击解锁，花 " + r.cost + " 碎片"), has, has ? null : () -> {
                if (st.unlock(id, r)) {
                    p.playSound(p, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6f, 1.3f);
                    relicBook(pl, p);
                } else {
                    no(p, "深渊碎片不够");
                }
            });
        }
        back(pl, g, p);
        p.openInventory(g.getInventory());
    }

    static void board(AbyssPlugin pl, Player p) {
        Page g = new Page(54, "&8每周排行榜", Material.YELLOW_STAINED_GLASS_PANE);
        int slot = 20;
        for (String kind : List.of("solo", "team")) {
            List<String> l = new ArrayList<>();
            int i = 0;
            int mine = 0;
            for (Store.Entry e : pl.store().board(kind)) {
                i++;
                if (e.ids().contains(p.getUniqueId().toString())) {
                    mine = i;
                }
                if (i <= 10) {
                    l.add("&e" + i + ". &f" + e.who() + " &7· &d" + e.floor() + " 层" + (e.heat() > 0 ? " &c侵蚀 " + e.heat() : ""));
                }
            }
            if (l.isEmpty()) {
                l.add("&7这周还没人上榜");
            }
            l.add("");
            l.add(mine > 0 ? "&f你排第 &a" + mine : "&7你还没上榜");
            l.add("");
            l.add("&f前三名：&6" + pl.weekText(kind));
            g.put(slot, slot == 20 ? Material.GOLDEN_HELMET : Material.GOLDEN_CHESTPLATE, slot == 20 ? "&6&l单人榜" : "&6&l组队榜", l, null);
            slot += 4;
        }
        List<String> last = pl.store().lastWeek();
        g.put(22, Material.CLOCK, "&f&l上周", last.isEmpty() ? List.of("&7还没有") : last, null);
        back(pl, g, p);
        p.openInventory(g.getInventory());
    }

    // ---------- 队伍 ----------

    static void party(AbyssPlugin pl, Player p) {
        Parties ps = pl.parties();
        Parties.Party y = ps.get(p);
        Page g = new Page(54, "&8队伍", Material.LIME_STAINED_GLASS_PANE);
        boolean lead = y != null && y.leader().equals(p.getUniqueId());
        for (int i = 0; i < Parties.MAX; i++) {
            int slot = 10 + i * 2;
            if (y != null && i < y.members.size()) {
                UUID id = y.members.get(i);
                Player q = Bukkit.getPlayer(id);
                boolean kick = lead && i > 0;
                g.put(slot, Material.PLAYER_HEAD, 1, (i == 0 ? "&6队长 " : "&f") + (q == null ? "?" : q.getName()),
                        List.of("&f最高 &d" + pl.store().best(id) + " &f层", "", kick ? "&c点击请出队伍" : "&7队员"), i == 0, kick ? () -> {
                            ps.kick(p, id);
                            party(pl, p);
                        } : null);
            } else {
                g.put(slot, Material.GRAY_DYE, "&7空位", List.of("&f点下面的在线玩家邀请"), null);
            }
        }
        if (y == null || lead) {
            int s = 27;
            for (Player q : Bukkit.getOnlinePlayers()) {
                if (q == p || !p.canSee(q) || ps.get(q) != null || s >= 45) {
                    continue;
                }
                g.put(s++, Material.PAPER, "&f" + q.getName(), List.of("&f最高 &d" + pl.store().best(q.getUniqueId()) + " &f层",
                        pl.run(q) != null ? "&7正在塔里" : "", "&e点击邀请"), () -> ps.invite(p, q.getName()));
            }
        }
        back(pl, g, p);
        if (y != null) {
            g.put(53, Material.OAK_DOOR, "&c&l退出队伍", List.of(), () -> {
                ps.leave(p);
                party(pl, p);
            });
        }
        p.openInventory(g.getInventory());
    }
}
