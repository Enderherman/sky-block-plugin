package pw.mc1800.sg.pve;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.time.LocalDate;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** B 刷怪悬赏板 /xs：每天随机日常，每周一个周常。 */
final class BountyManager implements Listener {

    record Task(String id, int floor, String type, String name, List<String> mobs, List<String> exclude, int amount,
                double gold, int rankExp, List<String> items) {
        boolean matches(String base) {
            for (String ex : exclude) {
                if (base.contains(ex)) {
                    return false;
                }
            }
            for (String m : mobs) {
                // 以 _ 结尾的是一类怪（如 SG_T2_Boss_），其余要整个名字一样：精英召唤的小怪和坐骑也以精英的名字开头，不能算
                if (m.endsWith("_") ? base.startsWith(m) : base.equals(m)) {
                    return true;
                }
            }
            return false;
        }
    }

    static final class Slot {
        String id;
        int progress;
        boolean claimed;

        Slot(String id, int progress, boolean claimed) {
            this.id = id;
            this.progress = progress;
            this.claimed = claimed;
        }
    }

    static final class State {
        String day = "", week = "";
        List<Slot> daily = new ArrayList<>();
        Slot weekly;
    }

    static final class Holder implements InventoryHolder {
        final UUID owner;
        Inventory inv;

        Holder(UUID owner) {
            this.owner = owner;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    static final int[] DAILY_SLOTS = {11, 13, 15, 20, 24};
    static final int WEEKLY_SLOT = 31;

    private final PvePlugin plugin;
    private final Map<String, Task> daily = new LinkedHashMap<>(), weekly = new LinkedHashMap<>();
    private final Map<UUID, State> states = new HashMap<>();
    private boolean enabled;
    private int dailyCount;

    BountyManager(PvePlugin plugin) {
        this.plugin = plugin;
    }

    void load() {
        var c = plugin.getConfig();
        enabled = c.getBoolean("bounty.enabled", true);
        dailyCount = Math.min(DAILY_SLOTS.length, c.getInt("bounty.daily-count", 3));
        daily.clear();
        weekly.clear();
        readPool(c.getMapList("bounty.daily"), daily);
        readPool(c.getMapList("bounty.weekly"), weekly);
        states.clear();
        ConfigurationSection s = plugin.data().getConfigurationSection("bounty");
        if (s != null) {
            for (String k : s.getKeys(false)) {
                State st = new State();
                st.day = s.getString(k + ".day", "");
                st.week = s.getString(k + ".week", "");
                for (String line : s.getStringList(k + ".daily")) {
                    Slot sl = parse(line);
                    if (sl != null) {
                        st.daily.add(sl);
                    }
                }
                st.weekly = parse(s.getString(k + ".weekly", ""));
                states.put(UUID.fromString(k), st);
            }
        }
    }

    private static Slot parse(String line) {
        if (line == null || line.isEmpty()) {
            return null;
        }
        String[] p = line.split(":");
        return new Slot(p[0], Integer.parseInt(p[1]), Boolean.parseBoolean(p[2]));
    }

    private static String fmt(Slot s) {
        return s.id + ":" + s.progress + ":" + s.claimed;
    }

    void save() {
        plugin.data().set("bounty", null);
        for (var en : states.entrySet()) {
            String k = "bounty." + en.getKey();
            State st = en.getValue();
            plugin.data().set(k + ".day", st.day);
            plugin.data().set(k + ".week", st.week);
            plugin.data().set(k + ".daily", st.daily.stream().map(BountyManager::fmt).toList());
            plugin.data().set(k + ".weekly", st.weekly == null ? "" : fmt(st.weekly));
        }
    }

    @SuppressWarnings("unchecked")
    private static void readPool(List<Map<?, ?>> list, Map<String, Task> out) {
        for (Map<?, ?> m : list) {
            Map<String, Object> r = (Map<String, Object>) m.get("reward");
            if (r == null) {
                r = Map.of();
            }
            Task t = new Task(String.valueOf(m.get("id")), num(m.get("floor")), String.valueOf(m.get("type")), String.valueOf(m.get("name")),
                    strs(m.get("mobs")), strs(m.get("exclude")), num(m.get("amount")),
                    r.get("gold") instanceof Number g ? g.doubleValue() : 0, num(r.get("rank-exp")), strs(r.get("items")));
            out.put(t.id(), t);
        }
    }

    private static int num(Object o) {
        return o instanceof Number n ? n.intValue() : 0;
    }

    private static List<String> strs(Object o) {
        List<String> l = new ArrayList<>();
        if (o instanceof List<?> li) {
            for (Object x : li) {
                l.add(String.valueOf(x));
            }
        }
        return l;
    }

    int dailyPoolSize() {
        return daily.size();
    }

    int weeklyPoolSize() {
        return weekly.size();
    }

    private String today() {
        return LocalDate.now(plugin.zone()).toString();
    }

    private String thisWeek() {
        LocalDate d = LocalDate.now(plugin.zone());
        return d.get(IsoFields.WEEK_BASED_YEAR) + "-W" + d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
    }

    /** 跨天 / 跨周就重新抽任务。 */
    private State state(Player p) {
        State st = states.computeIfAbsent(p.getUniqueId(), k -> new State());
        int max = -1;
        if (!st.day.equals(today())) {
            max = plugin.tower.maxFloor(plugin.rankLevel(p), plugin.fightingLevel(p));
            st.day = today();
            st.daily.clear();
            for (Task t : pick(daily, max, dailyCount)) {
                st.daily.add(new Slot(t.id(), 0, false));
            }
        }
        if (!st.week.equals(thisWeek())) {
            if (max < 0) {
                max = plugin.tower.maxFloor(plugin.rankLevel(p), plugin.fightingLevel(p));
            }
            st.week = thisWeek();
            List<Task> w = pick(weekly, max, 1);
            st.weekly = w.isEmpty() ? null : new Slot(w.get(0).id(), 0, false);
        }
        return st;
    }

    private static List<Task> pick(Map<String, Task> pool, int maxFloor, int count) {
        List<Task> ok = new ArrayList<>();
        for (Task t : pool.values()) {
            if (t.floor() == 0 || t.floor() <= maxFloor && t.floor() >= maxFloor - 2) {
                ok.add(t);
            }
        }
        Collections.shuffle(ok);
        // 尽量不让「连杀」类占太多：最多 1 个
        List<Task> out = new ArrayList<>();
        boolean streak = false;
        for (Task t : ok) {
            if (out.size() >= count) {
                break;
            }
            if (t.type().equals("streak")) {
                if (streak) {
                    continue;
                }
                streak = true;
            }
            out.add(t);
        }
        return out;
    }

    private Task def(Slot s, boolean weeklySlot) {
        return (weeklySlot ? weekly : daily).get(s.id);
    }

    void onKill(Player p, String base) {
        if (!enabled) {
            return;
        }
        State st = state(p);
        for (Slot s : st.daily) {
            progress(p, s, def(s, false), base);
        }
        if (st.weekly != null) {
            progress(p, st.weekly, def(st.weekly, true), base);
        }
    }

    private void progress(Player p, Slot s, Task t, String base) {
        if (t == null || s.claimed || s.progress >= t.amount() || !t.type().equals("kill") || !t.matches(base)) {
            return;
        }
        s.progress++;
        if (s.progress >= t.amount()) {
            p.sendMessage(PvePlugin.c(plugin.message("bounty-done").replace("{task}", t.name())));
        }
    }

    void onStreak(Player p, int n) {
        if (!enabled) {
            return;
        }
        State st = state(p);
        List<Slot> all = new ArrayList<>(st.daily);
        if (st.weekly != null) {
            all.add(st.weekly);
        }
        for (Slot s : all) {
            Task t = def(s, s == st.weekly);
            if (t == null || s.claimed || !t.type().equals("streak") || s.progress >= t.amount()) {
                continue;
            }
            if (n > s.progress) {
                s.progress = Math.min(n, t.amount());
                if (s.progress >= t.amount()) {
                    p.sendMessage(PvePlugin.c(plugin.message("bounty-done").replace("{task}", t.name())));
                }
            }
        }
    }

    void reset(Player p) {
        states.remove(p.getUniqueId());
    }

    // ---------- 界面 ----------

    void open(Player p) {
        if (!enabled) {
            plugin.msg(p, "&c悬赏板没开");
            return;
        }
        State st = state(p);
        Holder h = new Holder(p.getUniqueId());
        Inventory inv = Bukkit.createInventory(h, 36, PvePlugin.c("&8刷怪悬赏板 · 每天 0 点刷新"));
        h.inv = inv;
        ItemStack bg = item(Material.GRAY_STAINED_GLASS_PANE, "&r", List.of());
        for (int i = 0; i < 36; i++) {
            inv.setItem(i, bg);
        }
        inv.setItem(4, item(Material.OAK_SIGN, "&6&l刷怪悬赏板", List.of("&f每天随机 " + dailyCount + " 个日常，每周 1 个周常",
                "&f按你能进的最高层出任务", "&e完成后点击领奖")));
        for (int i = 0; i < st.daily.size() && i < DAILY_SLOTS.length; i++) {
            inv.setItem(DAILY_SLOTS[i], taskItem(st.daily.get(i), def(st.daily.get(i), false), "&a日常"));
        }
        if (st.weekly != null) {
            inv.setItem(WEEKLY_SLOT, taskItem(st.weekly, def(st.weekly, true), "&d&l周常"));
        }
        inv.setItem(35, item(Material.BARRIER, "&c关闭", List.of()));
        p.openInventory(inv);
    }

    private ItemStack taskItem(Slot s, Task t, String kind) {
        if (t == null) {
            return item(Material.PAPER, "&7（任务已从配置里删掉）", List.of());
        }
        boolean done = s.progress >= t.amount();
        Material m = s.claimed ? Material.LIME_STAINED_GLASS_PANE : done ? Material.CHEST : Material.PAPER;
        List<String> lore = new ArrayList<>();
        lore.add(kind);
        lore.add("&f进度：&e" + Math.min(s.progress, t.amount()) + "&7/&e" + t.amount());
        if (t.type().equals("streak")) {
            lore.addAll(plugin.streak.rules());
        }
        lore.add("");
        lore.add("&6奖励：");
        if (t.gold() > 0) {
            lore.add("&f· 金币 &6" + (long) t.gold());
        }
        if (t.rankExp() > 0) {
            lore.add("&f· 军衔经验 &a" + t.rankExp());
        }
        for (String it : t.items()) {
            String[] p = it.split("\\s+");
            lore.add("&f· " + CodexManager.itemName(p[0]) + " &7×" + (p.length > 1 ? p[1] : "1"));
        }
        lore.add("");
        lore.add(s.claimed ? "&a已领取" : done ? "&e&l点击领取奖励" : "&7还没完成");
        return item(m, (s.claimed ? "&a" : "&e") + t.name(), lore);
    }

    static ItemStack item(Material m, String name, List<String> lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(PvePlugin.c("&r" + name).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
        meta.lore(lore.stream().map(l -> PvePlugin.c("&r" + l).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false)).toList());
        it.setItemMeta(meta);
        return it;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder h)) {
            return;
        }
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || !p.getUniqueId().equals(h.owner) || e.getClickedInventory() != e.getView().getTopInventory()) {
            return;
        }
        int slot = e.getRawSlot();
        if (slot == 35) {
            p.closeInventory();
            return;
        }
        State st = state(p);
        Slot s = null;
        boolean wk = false;
        for (int i = 0; i < st.daily.size() && i < DAILY_SLOTS.length; i++) {
            if (DAILY_SLOTS[i] == slot) {
                s = st.daily.get(i);
            }
        }
        if (slot == WEEKLY_SLOT && st.weekly != null) {
            s = st.weekly;
            wk = true;
        }
        if (s == null) {
            return;
        }
        Task t = def(s, wk);
        if (t == null || s.claimed || s.progress < t.amount()) {
            return;
        }
        s.claimed = true;
        if (!plugin.giveGold(p, t.gold())) {
            plugin.getLogger().warning("给 " + p.getName() + " 发悬赏金币失败（Vault 经济没连上？）");
        }
        plugin.giveRankExp(p, t.rankExp());
        plugin.giveItems(p, t.items());
        p.sendMessage(PvePlugin.c(plugin.message("bounty-claim").replace("{task}", t.name())));
        open(p);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) {
            e.setCancelled(true);
        }
    }
}
