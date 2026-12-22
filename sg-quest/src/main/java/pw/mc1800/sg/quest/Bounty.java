package pw.mc1800.sg.quest;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * 远征悬赏：跟资源世界一起两周一期，每期从题库随机抽几个。
 * type：structure（进入结构）、biome（到达群系）、reach（在某世界走到离原点多远）、item（带回物品，界面里交）。
 * 前三名大奖，之后完成的拿参与奖。
 */
final class Bounty {

    record Def(String id, String name, Material icon, List<String> desc, String type, String key, String world,
               Material material, int amount, int distance) {
    }

    private final QuestPlugin pl;
    private final List<Def> pool = new ArrayList<>();
    private List<Def> active = new ArrayList<>();
    private long period = Long.MIN_VALUE;

    Bounty(QuestPlugin pl) {
        this.pl = pl;
        reload();
    }

    private ConfigurationSection cfg() {
        ConfigurationSection s = pl.getConfig().getConfigurationSection("bounty");
        return s == null ? new org.bukkit.configuration.MemoryConfiguration() : s;
    }

    boolean enabled() {
        return cfg().getBoolean("enabled", true);
    }

    int poolSize() {
        return pool.size();
    }

    void reload() {
        pool.clear();
        ConfigurationSection p = cfg().getConfigurationSection("pool");
        if (p != null) {
            for (String id : p.getKeys(false)) {
                ConfigurationSection s = p.getConfigurationSection(id);
                pool.add(new Def(id, s.getString("name", id), Text.mat(s.getString("icon"), Material.MAP), s.getStringList("desc"),
                        s.getString("type", "structure").toLowerCase(Locale.ROOT),
                        s.getString("key", "") .contains(":") || s.getString("key", "").isEmpty() ? s.getString("key", "") : "minecraft:" + s.getString("key"),
                        s.getString("world", ""), Text.mat(s.getString("material"), null), s.getInt("amount", 1), s.getInt("distance", 0)));
            }
        }
        period = Long.MIN_VALUE;
        tick();
    }

    private ZoneId zone() {
        return ZoneId.of(cfg().getString("zone", "Asia/Shanghai"));
    }

    private long anchor() {
        return LocalDateTime.parse(cfg().getString("anchor", "2026-12-14T04:00")).atZone(zone()).toInstant().toEpochMilli();
    }

    private long len() {
        return cfg().getLong("period-days", 14) * 86_400_000L;
    }

    long currentPeriod() {
        return Math.floorDiv(System.currentTimeMillis() - anchor(), len());
    }

    long endsAt() {
        return anchor() + (currentPeriod() + 1) * len();
    }

    void tick() {
        long cur = currentPeriod();
        if (cur == period) {
            return;
        }
        boolean announce = period != Long.MIN_VALUE;
        period = cur;
        List<Def> sh = new ArrayList<>(pool);
        Collections.shuffle(sh, new Random(cur * 7919L + cfg().getLong("seed", 2026)));
        active = new ArrayList<>(sh.subList(0, Math.min(cfg().getInt("count", 4), sh.size())));
        if (pl.state.getLong("bounty.period", Long.MIN_VALUE) != cur) {
            pl.state.set("bounty", null);
            pl.state.set("bounty.period", cur);
            pl.saveState();
            if (announce && enabled()) {
                QuestPlugin.broadcast("&6[远征悬赏] &f新一期悬赏贴出来了！输入 &e/yz &f查看：");
                for (Def d : active) {
                    QuestPlugin.broadcast("&7 · &e" + d.name);
                }
            }
        }
    }

    List<Def> active() {
        return active;
    }

    List<String> winners(Def d) {
        return pl.state.getStringList("bounty.done." + d.id);
    }

    private boolean doneBy(Def d, UUID id) {
        for (String s : winners(d)) {
            if (s.startsWith(id.toString())) {
                return true;
            }
        }
        return pl.state.getStringList("bounty.makeup." + d.id).contains(id.toString());
    }

    static String nameOf(String entry) {
        int i = entry.indexOf(':');
        return i < 0 ? entry : entry.substring(i + 1);
    }

    void onScan(Player p, Location l, Set<String> structures, String biome) {
        if (!enabled() || active.isEmpty()) {
            return;
        }
        String w = l.getWorld().getName();
        if (!cfg().getStringList("worlds").contains(w)) {
            return;
        }
        for (Def d : active) {
            boolean hit = switch (d.type) {
                case "structure" -> Structures.any(d.key, structures);
                case "biome" -> sameBiome(d.key, biome);
                case "reach" -> (d.world.isEmpty() || d.world.equalsIgnoreCase(w))
                        && Math.hypot(l.getX(), l.getZ()) >= d.distance;
                default -> false;
            };
            if (hit && !doneBy(d, p.getUniqueId())) {
                complete(p, d);
            }
        }
    }

    /** 某一期某个目标因为判定出错没记上：任务记录里去过这个结构的人，进服时补记补钱，不占前三名。 */
    void makeup(Player p) {
        ConfigurationSection m = cfg().getConfigurationSection("makeup");
        if (!enabled() || m == null || m.getLong("period", -1) != period) {
            return;
        }
        for (Def d : active) {
            long money = m.getLong(d.id);
            if (money > 0 && !doneBy(d, p.getUniqueId()) && Structures.any(d.key, pl.data(p).structures)) {
                List<String> l = new ArrayList<>(pl.state.getStringList("bounty.makeup." + d.id));
                l.add(p.getUniqueId().toString());
                pl.state.set("bounty.makeup." + d.id, l);
                pl.saveState();
                pl.deposit(p, money);
                p.sendMessage(Text.c("&6[远征悬赏] &f之前「&e" + d.name + "&f」的判定有问题，没给你记上。现在补记，补 &6" + Text.num(money) + " &f金币。"));
            }
        }
    }

    /** 恶地算上疏林恶地、风蚀恶地这类变种（badlands 对 wooded_badlands）。 */
    static boolean sameBiome(String want, String have) {
        return have.equals(want) || have.endsWith("_" + want.substring(want.indexOf(':') + 1));
    }

    private void complete(Player p, Def d) {
        List<String> list = new ArrayList<>(winners(d));
        list.add(p.getUniqueId() + ":" + p.getName());
        pl.state.set("bounty.done." + d.id, list);
        pl.saveState();
        int rank = list.size();
        ConfigurationSection rs = cfg().getConfigurationSection("rewards." + (rank <= 3 ? String.valueOf(rank) : "join"));
        Reward r = new Reward(rs);
        r.give(pl, p);
        if (rank <= 3) {
            QuestPlugin.broadcast("&6[远征悬赏] &e" + p.getName() + " &f第 &6" + rank + " &f个完成「&e" + d.name + "&f」！");
        } else {
            p.sendMessage(Text.c("&6[远征悬赏] &f你完成了「&e" + d.name + "&f」，拿到参与奖。"));
        }
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
    }

    // ------------------------------------------------------------------ 界面

    ItemStack icon(Player p) {
        List<String> lore = new ArrayList<>();
        lore.add("&f跟资源世界一起，两周换一期");
        lore.add("&f前三名大奖，之后完成的也有参与奖");
        lore.add("");
        for (Def d : active) {
            lore.add((doneBy(d, p.getUniqueId()) ? "&a✔ " : "&7· &f") + d.name);
        }
        lore.add("");
        lore.add("&f本期还剩 &e" + Text.dur(endsAt() - System.currentTimeMillis()));
        lore.add("&e点击查看");
        return Text.icon(Material.FILLED_MAP, "&6&l远征悬赏", lore, false);
    }

    void open(Player p) {
        QuestPlugin.Holder h = new QuestPlugin.Holder("bounty", "");
        Inventory inv = Bukkit.createInventory(h, 27, Text.c("&8远征悬赏"));
        h.inv = inv;
        for (int i = 0; i < 27; i++) {
            inv.setItem(i, Text.icon(Material.ORANGE_STAINED_GLASS_PANE, "&r", List.of(), false));
        }
        inv.setItem(4, Text.icon(Material.CLOCK, "&6&l本期远征悬赏", List.of(
                "&f到资源世界（/rtp）去完成",
                "&f找到/到达类：走进去自动完成",
                "&f带回类：带着东西点这里交",
                "", "&f本期还剩 &e" + Text.dur(endsAt() - System.currentTimeMillis()),
                "&7资源世界重置时换新一期"), false));
        int n = active.size();
        int[] slots = n <= 4 ? new int[]{10, 12, 14, 16} : new int[]{10, 11, 12, 13, 14, 15, 16};
        for (int i = 0; i < n && i < slots.length; i++) {
            Def d = active.get(i);
            List<String> lore = new ArrayList<>(d.desc);
            lore.add("");
            lore.add("&f" + switch (d.type) {
                case "structure" -> "进入这个结构就算完成";
                case "biome" -> "走到这个群系就算完成";
                case "reach" -> "在" + ("ziyuan_nether".equals(d.world) ? "资源下界" : "资源世界") + "走到离 0,0 " + Text.num(d.distance) + " 格外";
                case "item" -> "带回 " + d.amount + " 个，点这里交（会收走）";
                default -> "";
            });
            List<String> w = winners(d);
            lore.add("");
            lore.add("&6前三名：");
            for (int k = 0; k < 3; k++) {
                lore.add("&7 " + (k + 1) + ". " + (k < w.size() ? "&e" + nameOf(w.get(k)) : "&8虚位以待"));
            }
            if (w.size() > 3) {
                lore.add("&7 另有 " + (w.size() - 3) + " 人完成");
            }
            lore.add("");
            boolean mine = doneBy(d, p.getUniqueId());
            if (mine) {
                lore.add("&a✔ 你已完成");
            } else if (d.type.equals("item")) {
                int have = d.material == null ? 0 : Cond.count(p, d.material);
                lore.add("&f背包里有 " + (have >= d.amount ? "&a" : "&e") + have + "&7/" + d.amount);
                lore.add(have >= d.amount ? "&a&l点击交付！" : "&e还不够");
            }
            inv.setItem(slots[i], Text.icon(d.icon, (mine ? "&a✔ " : "&e") + d.name, lore, mine));
            h.slots.put(slots[i], "b:" + d.id);
        }
        inv.setItem(18, Text.icon(Material.ARROW, "&f&l返回", List.of(), false));
        h.slots.put(18, "main");
        inv.setItem(26, Text.icon(Material.BARRIER, "&c&l关闭", List.of(), false));
        h.slots.put(26, "close");
        p.openInventory(inv);
    }

    void click(Player p, String act) {
        if (!act.startsWith("b:")) {
            return;
        }
        String id = act.substring(2);
        for (Def d : active) {
            if (!d.id.equals(id) || !d.type.equals("item") || d.material == null || doneBy(d, p.getUniqueId())) {
                continue;
            }
            if (Cond.count(p, d.material) < d.amount) {
                p.sendMessage(Text.c("&e东西还不够：需要 " + d.amount + " 个"));
                return;
            }
            Cond.takeItems(p, d.material, d.amount);
            complete(p, d);
            open(p);
            return;
        }
    }

    String info() {
        StringBuilder b = new StringBuilder("远征悬赏 第 " + currentPeriod() + " 期，剩 " + Text.dur(endsAt() - System.currentTimeMillis()) + "：");
        for (Def d : active) {
            b.append("\n - ").append(d.id).append(" ").append(d.name).append(" 完成 ").append(winners(d).size());
        }
        return b.toString();
    }
}
