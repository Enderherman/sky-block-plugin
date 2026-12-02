package pw.mc1800.sg.shop;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

/** 系统商店（shop.yml）：普通物品、刷怪笼、限时增益。 */
final class ShopMenu implements Listener {

    enum Kind { ITEM, SPAWNER, HASTE, XPBOOST }

    record Offer(String id, Kind kind, Material material, int amount, double price, String name, List<String> lore,
                 EntityType entity, int minutes, int maxMinutes, int openDay, boolean bulk) {
    }

    record Category(String id, String name, Material icon, List<Offer> offers) {
    }

    static final NamespacedKey SPAWNER_KEY = new NamespacedKey("sgshop", "spawner");

    private final ShopPlugin plugin;
    private final Map<String, Category> categories = new LinkedHashMap<>();

    ShopMenu(ShopPlugin plugin) {
        this.plugin = plugin;
    }

    void load(YamlConfiguration yml, Logger log) {
        categories.clear();
        ConfigurationSection cs = yml.getConfigurationSection("categories");
        if (cs == null) {
            return;
        }
        for (String id : cs.getKeys(false)) {
            ConfigurationSection s = cs.getConfigurationSection(id);
            if (s == null) {
                continue;
            }
            List<Offer> offers = new ArrayList<>();
            for (Map<?, ?> m : s.getMapList("items")) {
                try {
                    offers.add(parse(m));
                } catch (RuntimeException e) {
                    log.warning("shop.yml " + id + "：有一项写错了（" + e.getMessage() + "），已跳过：" + m);
                }
            }
            Material icon = Material.matchMaterial(s.getString("icon", "CHEST"));
            categories.put(id, new Category(id, s.getString("name", id), icon == null ? Material.CHEST : icon, offers));
        }
    }

    private static Offer parse(Map<?, ?> m) {
        String id = str(m, "id", null);
        if (id == null) {
            throw new IllegalArgumentException("缺 id");
        }
        Kind kind = Kind.valueOf(str(m, "type", "item").toUpperCase(Locale.ROOT));
        String matName = str(m, "material", kind == Kind.SPAWNER ? "SPAWNER" : kind == Kind.HASTE ? "GOLDEN_PICKAXE"
                : kind == Kind.XPBOOST ? "EXPERIENCE_BOTTLE" : null);
        Material mat = matName == null ? null : Material.matchMaterial(matName);
        if (mat == null) {
            throw new IllegalArgumentException("material 不认识：" + matName);
        }
        EntityType et = null;
        if (kind == Kind.SPAWNER) {
            et = EntityType.valueOf(str(m, "entity", "ZOMBIE").toUpperCase(Locale.ROOT));
        }
        List<String> lore = new ArrayList<>();
        Object lo = m.get("lore");
        if (lo instanceof List<?> l) {
            for (Object o : l) {
                lore.add(String.valueOf(o));
            }
        }
        return new Offer(id, kind, mat, num(m, "amount", 1), dbl(m, "price", 0), str(m, "name", null), lore, et,
                num(m, "minutes", 30), num(m, "max-minutes", 180), num(m, "open-day", 0),
                Boolean.parseBoolean(str(m, "bulk", kind == Kind.ITEM ? "true" : "false")));
    }

    private static String str(Map<?, ?> m, String k, String def) {
        Object o = m.get(k);
        return o == null ? def : o.toString();
    }

    private static int num(Map<?, ?> m, String k, int def) {
        Object o = m.get(k);
        return o == null ? def : (int) Double.parseDouble(o.toString());
    }

    private static double dbl(Map<?, ?> m, String k, double def) {
        Object o = m.get(k);
        return o == null ? def : Double.parseDouble(o.toString());
    }

    // ---------- 界面 ----------

    private static final class Holder implements InventoryHolder {
        Inventory inv;
        String category;
        final List<String> catSlots = new ArrayList<>();
        final Map<Integer, Offer> offers = new LinkedHashMap<>();

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    void open(Player p, String category) {
        Holder h = new Holder();
        if (category == null && !categories.isEmpty()) {
            category = categories.keySet().iterator().next();
        }
        h.category = category;
        h.inv = Bukkit.createInventory(h, 54, Text.color(plugin.getConfig().getString("gui.shop-title", "&8系统商店")));
        int slot = 0;
        for (Category c : categories.values()) {
            if (slot >= 9) {
                break;
            }
            boolean sel = c.id().equals(category);
            h.inv.setItem(slot, RecycleGui.icon(c.icon(), (sel ? "&e&l" : "&f") + c.name().replaceAll("&.", ""),
                    List.of(sel ? "&a正在查看" : "&7点击查看")));
            h.catSlots.add(c.id());
            slot++;
        }
        Category c = categories.get(category);
        if (c != null) {
            int i = 9;
            for (Offer o : c.offers()) {
                if (i >= 54) {
                    break;
                }
                h.inv.setItem(i, display(o));
                h.offers.put(i, o);
                i++;
            }
        }
        p.openInventory(h.inv);
    }

    private ItemStack display(Offer o) {
        List<String> lore = new ArrayList<>(o.lore());
        lore.add("&7价格：&e" + Catalog.fmt(o.price()) + " &7金币" + (o.kind() == Kind.ITEM && o.amount() > 1 ? "（" + o.amount() + " 个）" : ""));
        switch (o.kind()) {
            case HASTE, XPBOOST -> lore.add("&7每次 +" + o.minutes() + " 分钟，最多叠到 " + o.maxMinutes() + " 分钟");
            default -> {
            }
        }
        long left = daysUntilOpen(o);
        if (left > 0) {
            lore.add("&c开服第 " + o.openDay() + " 天开放（还有 " + left + " 天）");
        } else if (left < 0) {
            lore.add("&c开服日期未设置，暂不开放");
        } else {
            lore.add(o.bulk() ? "&a左键买 1 份，Shift+左键买 8 份" : "&a左键购买");
        }
        String name = o.name() != null ? o.name() : "&f" + o.material().name();
        ItemStack it = RecycleGui.icon(o.material(), name, lore);
        it.setAmount(Math.max(1, Math.min(64, o.kind() == Kind.ITEM ? o.amount() : 1)));
        return it;
    }

    /** 0 = 已开放；正数 = 还差几天；-1 = 有开放天数但没设开服日期。 */
    private long daysUntilOpen(Offer o) {
        if (o.openDay() <= 0) {
            return 0;
        }
        if (plugin.settings().openDate == null) {
            return -1;
        }
        long day = ChronoUnit.DAYS.between(plugin.settings().openDate, plugin.today()) + 1;
        return Math.max(0, o.openDay() - day);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder h) || !(e.getWhoClicked() instanceof Player p)) {
            return;
        }
        e.setCancelled(true);
        int s = e.getRawSlot();
        if (s >= 0 && s < h.catSlots.size()) {
            String c = h.catSlots.get(s);
            if (!c.equals(h.category)) {
                Bukkit.getScheduler().runTask(plugin, () -> open(p, c));
            }
            return;
        }
        Offer o = h.offers.get(s);
        if (o == null || (e.getClick() != ClickType.LEFT && e.getClick() != ClickType.SHIFT_LEFT)) {
            return;
        }
        int times = e.getClick() == ClickType.SHIFT_LEFT && o.bulk() ? 8 : 1;
        buy(p, o, times);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) {
            e.setCancelled(true);
        }
    }

    private void buy(Player p, Offer o, int times) {
        if (daysUntilOpen(o) != 0) {
            plugin.msg(p, "shop-locked");
            return;
        }
        double cost = o.price() * times;
        if (!plugin.economy().has(p, cost)) {
            plugin.send(p, Text.fill(plugin.getConfig().getString("messages.no-money", "&c金币不够，需要 {cost}"),
                    "{cost}", Catalog.fmt(cost)));
            return;
        }
        if ((o.kind() == Kind.ITEM || o.kind() == Kind.SPAWNER) && !fits(p, o, times)) {
            plugin.msg(p, "inventory-full");
            return;
        }
        if ((o.kind() == Kind.HASTE || o.kind() == Kind.XPBOOST) && !plugin.perks().canAdd(p, o)) {
            plugin.msg(p, "perk-max");
            return;
        }
        if (!plugin.economy().withdraw(p, cost)) {
            plugin.msg(p, "pay-failed");
            return;
        }
        switch (o.kind()) {
            case ITEM -> {
                for (int i = 0; i < times; i++) {
                    give(p, new ItemStack(o.material(), o.amount()));
                }
            }
            case SPAWNER -> give(p, spawner(o));
            case HASTE, XPBOOST -> plugin.perks().add(p, o);
        }
        plugin.send(p, Text.fill(plugin.getConfig().getString("messages.bought", "&a[商店] 购买成功，花费 {cost} 金币"),
                "{cost}", Catalog.fmt(cost)));
        plugin.store().logSpend(p.getUniqueId(), p.getName(), "shop", o.id(), times, cost).exceptionally(err -> {
            plugin.store().db().logError("写购买记录", err);
            return null;
        });
    }

    private static boolean fits(Player p, Offer o, int times) {
        int need = o.kind() == Kind.SPAWNER ? 1 : o.amount() * times;
        int max = o.material().getMaxStackSize();
        int free = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) {
            if (it == null || it.getType().isAir()) {
                free += max;
            } else if (it.getType() == o.material() && o.kind() == Kind.ITEM && it.isSimilar(new ItemStack(o.material()))) {
                free += max - it.getAmount();
            }
            if (free >= need) {
                return true;
            }
        }
        return free >= need;
    }

    private static void give(Player p, ItemStack it) {
        for (ItemStack l : p.getInventory().addItem(it).values()) {
            p.getWorld().dropItemNaturally(p.getLocation(), l);
        }
    }

    private static ItemStack spawner(Offer o) {
        ItemStack it = new ItemStack(Material.SPAWNER);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Text.item(o.name() != null ? o.name() : "&e" + o.entity().name() + " 刷怪笼"));
        meta.lore(Text.lore(List.of("&7放下后自动变成对应的刷怪笼")));
        meta.getPersistentDataContainer().set(SPAWNER_KEY, PersistentDataType.STRING, o.entity().name());
        it.setItemMeta(meta);
        return it;
    }
}
