package pw.mc1800.sg.pve;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** F 怪物图鉴 /tujian：首次击杀解锁，集齐一组给奖励和杀戮尖塔内永久生命加成。 */
final class CodexManager implements Listener {

    record Entry(String id, String name, int hp, int damage, String drops) {
    }

    record Group(String key, String name, double gold, int rankExp, double health, List<Entry> entries) {
    }

    static final class Holder implements InventoryHolder {
        final int page;
        Inventory inv;

        Holder(int page) {
            this.page = page;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    static final Map<String, String> ITEM_NAMES = Map.ofEntries(
            Map.entry("SG_YaChi", "&f僵尸獠牙"), Map.entry("SG_GuPian", "&f风化骨片"), Map.entry("SG_XianNang", "&f毒蛛腺囊"),
            Map.entry("SG_HuoYaoHe", "&f不稳定火药核"), Map.entry("SG_HuiJi", "&6精英徽记"), Map.entry("SG_WangGuan", "&4尸王王冠碎片"),
            Map.entry("SG_CanRen", "&f暗影残刃"), Map.entry("SG_YuJin", "&f熔火余烬"), Map.entry("SG_YaoZha", "&f瘟疫药渣"),
            Map.entry("SG_HuiZhang", "&f掠夺者徽章"), Map.entry("SG_HuiJi_JJ", "&d进阶徽记"), Map.entry("SG_ShenYuanHe", "&5深渊之核"),
            Map.entry("SG_WangZheJingHua", "&6王者之核"), Map.entry("SG_ShuangPo", "&b霜魄"), Map.entry("SG_XingHui", "&d星辉碎片"),
            Map.entry("SG_ShengHui", "&e圣光徽记"), Map.entry("SG_ShengXin", "&6圣光之心"));

    static String itemName(String id) {
        return ITEM_NAMES.getOrDefault(id, id);
    }

    private static final int GROUPS_PER_PAGE = 5;

    private final PvePlugin plugin;
    private final NamespacedKey hpKey;
    private final Map<String, Group> groups = new LinkedHashMap<>();
    private final Map<String, Group> groupOf = new HashMap<>();
    private final Map<UUID, Set<String>> unlocked = new HashMap<>();
    private final Map<UUID, Set<String>> rewarded = new HashMap<>();
    private final Map<UUID, Double> applied = new HashMap<>();
    private boolean enabled;

    CodexManager(PvePlugin plugin) {
        this.plugin = plugin;
        hpKey = new NamespacedKey(plugin, "codex_health");
    }

    void load() {
        var c = plugin.getConfig();
        enabled = c.getBoolean("codex.enabled", true);
        groups.clear();
        groupOf.clear();
        ConfigurationSection gs = c.getConfigurationSection("codex.groups");
        if (gs != null) {
            for (String k : gs.getKeys(false)) {
                List<Entry> es = new ArrayList<>();
                ConfigurationSection e = gs.getConfigurationSection(k + ".entries");
                if (e != null) {
                    for (String id : e.getKeys(false)) {
                        es.add(new Entry(id, e.getString(id + ".name", id), e.getInt(id + ".hp"), e.getInt(id + ".damage"), e.getString(id + ".drops", "")));
                    }
                }
                Group g = new Group(k, gs.getString(k + ".name", k), gs.getDouble(k + ".reward.gold"), gs.getInt(k + ".reward.rank-exp"),
                        gs.getDouble(k + ".reward.health"), es);
                groups.put(k, g);
                for (Entry en : es) {
                    groupOf.put(en.id(), g);
                }
            }
        }
        unlocked.clear();
        rewarded.clear();
        ConfigurationSection d = plugin.data().getConfigurationSection("codex");
        if (d != null) {
            for (String u : d.getKeys(false)) {
                unlocked.put(UUID.fromString(u), new HashSet<>(d.getStringList(u + ".unlocked")));
                rewarded.put(UUID.fromString(u), new HashSet<>(d.getStringList(u + ".rewarded")));
            }
        }
        removeAll();
    }

    void save() {
        plugin.data().set("codex", null);
        for (var en : unlocked.entrySet()) {
            plugin.data().set("codex." + en.getKey() + ".unlocked", new ArrayList<>(en.getValue()));
            plugin.data().set("codex." + en.getKey() + ".rewarded", new ArrayList<>(rewarded.getOrDefault(en.getKey(), Set.of())));
        }
    }

    int entryCount() {
        return groupOf.size();
    }

    String progress(Player p) {
        Set<String> u = unlocked.getOrDefault(p.getUniqueId(), Set.of());
        long n = groupOf.keySet().stream().filter(u::contains).count();
        return n + "/" + groupOf.size();
    }

    void unlock(Player p, String base) {
        if (!enabled) {
            return;
        }
        Group g = groupOf.get(base);
        if (g == null) {
            return;
        }
        Set<String> u = unlocked.computeIfAbsent(p.getUniqueId(), k -> new HashSet<>());
        if (!u.add(base)) {
            return;
        }
        Entry e = g.entries().stream().filter(x -> x.id().equals(base)).findFirst().orElse(null);
        p.sendMessage(PvePlugin.c(plugin.message("codex-unlock").replace("{mob}", e == null ? base : e.name())));
        boolean all = g.entries().stream().allMatch(x -> u.contains(x.id()));
        Set<String> r = rewarded.computeIfAbsent(p.getUniqueId(), k -> new HashSet<>());
        if (all && r.add(g.key())) {
            plugin.giveGold(p, g.gold());
            plugin.giveRankExp(p, g.rankExp());
            plugin.broadcast(plugin.message("codex-group").replace("{player}", p.getName()).replace("{group}", g.name()));
            plugin.msg(p, "&f图鉴奖励：金币 &6" + (long) g.gold() + " &f军衔经验 &a" + g.rankExp()
                    + (g.health() > 0 ? " &f杀戮尖塔内生命上限 &c+" + g.health() : ""));
            applied.remove(p.getUniqueId()); // 下一秒重新套用
        }
    }

    private double bonus(UUID u) {
        double h = 0;
        for (String k : rewarded.getOrDefault(u, Set.of())) {
            Group g = groups.get(k);
            if (g != null) {
                h += g.health();
            }
        }
        return h;
    }

    /** 每秒：在刷怪世界里就套上生命加成，离开就去掉。 */
    void tick() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            double want = plugin.inWorld(p.getLocation()) ? bonus(p.getUniqueId()) : 0;
            Double have = applied.get(p.getUniqueId());
            if (have != null && have == want) {
                continue;
            }
            AttributeInstance mh = p.getAttribute(Attribute.MAX_HEALTH);
            if (mh == null) {
                continue;
            }
            mh.removeModifier(hpKey);
            if (want > 0) {
                mh.addModifier(new AttributeModifier(hpKey, want, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.ANY));
            } else if (p.getHealth() > mh.getValue()) {
                p.setHealth(mh.getValue());
            }
            applied.put(p.getUniqueId(), want);
        }
    }

    void removeAll() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            AttributeInstance mh = p.getAttribute(Attribute.MAX_HEALTH);
            if (mh != null) {
                mh.removeModifier(hpKey);
            }
        }
        applied.clear();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        AttributeInstance mh = e.getPlayer().getAttribute(Attribute.MAX_HEALTH);
        if (mh != null) {
            mh.removeModifier(hpKey);
        }
        applied.remove(e.getPlayer().getUniqueId());
    }

    // ---------- 界面 ----------

    void open(Player p) {
        open(p, 0);
    }

    private void open(Player p, int page) {
        List<Group> gl = new ArrayList<>(groups.values());
        int pages = Math.max(1, (gl.size() + GROUPS_PER_PAGE - 1) / GROUPS_PER_PAGE);
        page = Math.max(0, Math.min(page, pages - 1));
        Holder h = new Holder(page);
        Inventory inv = Bukkit.createInventory(h, 54, PvePlugin.c("&8怪物图鉴 " + progress(p) + " · 第 " + (page + 1) + "/" + pages + " 页"));
        h.inv = inv;
        Set<String> u = unlocked.getOrDefault(p.getUniqueId(), Set.of());
        Set<String> r = rewarded.getOrDefault(p.getUniqueId(), Set.of());
        for (int row = 0; row < GROUPS_PER_PAGE; row++) {
            int gi = page * GROUPS_PER_PAGE + row;
            if (gi >= gl.size()) {
                break;
            }
            Group g = gl.get(gi);
            long have = g.entries().stream().filter(x -> u.contains(x.id())).count();
            List<String> lore = new ArrayList<>(List.of("&f已解锁 &e" + have + "&7/&e" + g.entries().size(), "",
                    "&6集齐奖励：", "&f· 金币 &6" + (long) g.gold(), "&f· 军衔经验 &a" + g.rankExp()));
            if (g.health() > 0) {
                lore.add("&f· 杀戮尖塔内生命上限 &c+" + (g.health() % 1 == 0 ? String.valueOf((long) g.health()) : String.valueOf(g.health())));
            }
            lore.add("");
            lore.add(r.contains(g.key()) ? "&a已集齐" : "&7未集齐");
            inv.setItem(row * 9, BountyManager.item(r.contains(g.key()) ? Material.GOLD_BLOCK : Material.BOOKSHELF, g.name(), lore));
            for (int i = 0; i < g.entries().size() && i < 8; i++) {
                Entry e = g.entries().get(i);
                boolean ok = u.contains(e.id());
                boolean big = e.id().contains("_Boss_") || e.id().contains("World");
                Material m = !ok ? Material.GRAY_DYE : big ? Material.WITHER_SKELETON_SKULL : e.id().contains("_JY") ? Material.ENCHANTED_BOOK : Material.BOOK;
                List<String> el = ok ? List.of("&f血量 &c" + e.hp(), "&f伤害（无甲） &c" + e.damage(), "&f掉落 &e" + e.drops())
                        : List.of("&7首次击杀后解锁");
                inv.setItem(row * 9 + 1 + i, BountyManager.item(m, ok ? e.name() : "&8？？？", el));
            }
        }
        if (page > 0) {
            inv.setItem(45, BountyManager.item(Material.ARROW, "&f上一页", List.of()));
        }
        if (page < pages - 1) {
            inv.setItem(53, BountyManager.item(Material.ARROW, "&f下一页", List.of()));
        }
        inv.setItem(49, BountyManager.item(Material.BARRIER, "&c关闭", List.of()));
        p.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder h)) {
            return;
        }
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getView().getTopInventory()) {
            return;
        }
        switch (e.getRawSlot()) {
            case 45 -> open(p, h.page - 1);
            case 53 -> open(p, h.page + 1);
            case 49 -> p.closeInventory();
            default -> {
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) {
            e.setCancelled(true);
        }
    }
}
