package pw.mc1800.sg.rpg;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import pw.mc1800.sg.yaml.SafeYaml;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 神器登记表（plugins/SG-RPG/shenqi-data.yml）：每件神器一个编号，记主人、状态。
 * 找回：花原价的一定比例补发一件新编号的，旧编号作废；作废的神器在玩家进服、打开容器、使用时被删掉。
 */
final class ShenqiStore implements Listener {

    static final NamespacedKey SERIAL = new NamespacedKey("sgrpg", "shenqi_serial");

    record Rec(long serial, String piece, UUID owner, String ownerName, String status, long created, String source) {
    }

    private final RpgPlugin plugin;
    private final File file;
    private final Map<Long, Rec> recs = new HashMap<>();
    /** 主人+种类 → 上次找回时间。 */
    private final Map<String, Long> lastRecover = new HashMap<>();
    private long next = 1;

    ShenqiStore(RpgPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "shenqi-data.yml");
        load();
    }

    private void load() {
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = SafeYaml.load(file, plugin.getLogger());
        next = y.getLong("next", 1);
        ConfigurationSection rs = y.getConfigurationSection("items");
        if (rs != null) {
            for (String k : rs.getKeys(false)) {
                ConfigurationSection r = rs.getConfigurationSection(k);
                if (r == null) {
                    continue;
                }
                try {
                    long serial = Long.parseLong(k);
                    recs.put(serial, new Rec(serial, r.getString("piece"), UUID.fromString(r.getString("owner")),
                            r.getString("owner-name", "?"), r.getString("status", "ok"), r.getLong("created"),
                            r.getString("source", "buy")));
                } catch (RuntimeException e) {
                    plugin.getLogger().warning("shenqi-data.yml 第 " + k + " 条读不出来，跳过");
                }
            }
        }
        ConfigurationSection lr = y.getConfigurationSection("last-recover");
        if (lr != null) {
            for (String k : lr.getKeys(false)) {
                lastRecover.put(k, lr.getLong(k));
            }
        }
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("next", next);
        for (Rec r : recs.values()) {
            String b = "items." + r.serial() + ".";
            y.set(b + "piece", r.piece());
            y.set(b + "owner", r.owner().toString());
            y.set(b + "owner-name", r.ownerName());
            y.set(b + "status", r.status());
            y.set(b + "created", r.created());
            y.set(b + "source", r.source());
        }
        for (Map.Entry<String, Long> e : lastRecover.entrySet()) {
            y.set("last-recover." + e.getKey(), e.getValue());
        }
        try {
            SafeYaml.save(y, file);
        } catch (IOException e) {
            plugin.getLogger().warning("保存 shenqi-data.yml 失败：" + e);
        }
    }

    /** 给新做出来的神器登记编号（写进物品），并在说明最后加一行编号。 */
    long issue(ItemStack it, Player owner, GearCatalog.Piece piece, String source) {
        long serial = next++;
        recs.put(serial, new Rec(serial, piece.id(), owner.getUniqueId(), owner.getName(), "ok",
                System.currentTimeMillis(), source));
        var meta = it.getItemMeta();
        meta.getPersistentDataContainer().set(SERIAL, PersistentDataType.LONG, serial);
        List<net.kyori.adventure.text.Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
        lore.add(GearItems.c("&8神器编号 #" + serial));
        meta.lore(lore);
        it.setItemMeta(meta);
        save();
        plugin.getLogger().info("神器登记 #" + serial + " " + piece.id() + " → " + owner.getName() + "（" + source + "）");
        return serial;
    }

    static Long serialOf(ItemStack it) {
        if (it == null || !it.hasItemMeta()) {
            return null;
        }
        return it.getItemMeta().getPersistentDataContainer().get(SERIAL, PersistentDataType.LONG);
    }

    boolean isVoid(ItemStack it) {
        Long s = serialOf(it);
        if (s == null) {
            return false;
        }
        Rec r = recs.get(s);
        return r != null && !"ok".equals(r.status());
    }

    Rec activeOf(UUID owner, String pieceId) {
        for (Rec r : recs.values()) {
            if (r.owner().equals(owner) && r.piece().equals(pieceId) && "ok".equals(r.status())) {
                return r;
            }
        }
        return null;
    }

    // ---------- 作废的神器：见到就删 ----------

    private int purge(Inventory inv, String where, Player who) {
        if (inv == null) {
            return 0;
        }
        int n = 0;
        ItemStack[] c = inv.getContents();
        for (int i = 0; i < c.length; i++) {
            if (c[i] != null && isVoid(c[i])) {
                plugin.getLogger().info("删除作废神器 #" + serialOf(c[i]) + "（" + where + (who == null ? "" : "，" + who.getName()) + "）");
                inv.setItem(i, null);
                n++;
            }
        }
        return n;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        int n = purge(p.getInventory(), "背包", p) + purge(p.getEnderChest(), "末影箱", p);
        if (n > 0) {
            plugin.send(p, "<gray>[神器] 你身上有 " + n + " 件已经找回过的旧神器，已作废删除");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent e) {
        if (e.getInventory().getHolder() instanceof RecoverHolder) {
            return;
        }
        purge(e.getInventory(), "容器", e.getPlayer() instanceof Player p ? p : null);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onUse(PlayerInteractEvent e) {
        ItemStack it = e.getItem();
        if (it != null && isVoid(it)) {
            e.setCancelled(true);
            purge(e.getPlayer().getInventory(), "使用时", e.getPlayer());
            plugin.send(e.getPlayer(), "<gray>[神器] 这件神器已经找回过，旧的作废了");
        }
    }

    // ---------- 找回界面 ----------

    private static final class RecoverHolder implements InventoryHolder {
        int back;   // 从哪一页点进来的，返回时回那一页
        Inventory inv;
        final Map<Integer, Rec> slots = new HashMap<>();

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    void openRecover(Player p, int back) {
        GearCatalog cat = plugin.gear();
        RecoverHolder h = new RecoverHolder();
        h.back = back;
        h.inv = Bukkit.createInventory(h, 27, GearItems.c("&8找回神器"));
        int slot = 10;
        for (Rec r : recs.values()) {
            if (!r.owner().equals(p.getUniqueId()) || !"ok".equals(r.status()) || slot > 16) {
                continue;
            }
            GearCatalog.Piece piece = cat.pieces().get(r.piece());
            if (piece == null) {
                continue;
            }
            double fee = Math.round(piece.gold() * cat.recoverRatio());
            long left = cooldownLeft(p.getUniqueId(), r.piece());
            List<String> lore = new ArrayList<>();
            lore.add("&7编号 &f#" + r.serial() + " &7· 买于 " + new SimpleDateFormat("yyyy-MM-dd").format(new Date(r.created())));
            lore.add("&7找回费用：&6" + ExchangeMenu.money(fee) + " &7金币（原价 " + GearItems.pct(cat.recoverRatio()) + "）");
            lore.add("&c找回后旧的那件立刻作废，在哪里都会被删掉");
            lore.add(left > 0 ? "&c冷却中，还要 " + (left / 3600000 + 1) + " 小时" : "&e点击找回");
            h.inv.setItem(slot, ExchangeMenu.icon(piece.material(), GearItems.displayName(cat, piece), lore));
            h.slots.put(slot, r);
            slot++;
        }
        if (h.slots.isEmpty()) {
            h.inv.setItem(13, ExchangeMenu.icon(Material.BARRIER, "&7你名下没有神器", List.of("&7在兑换商店的「工具」「道具」页购买")));
        }
        h.inv.setItem(22, ExchangeMenu.icon(Material.ARROW, "&e返回", List.of()));
        ItemStack pane = ExchangeMenu.icon(Material.GRAY_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 0; i < 27; i++) {
            if (h.inv.getItem(i) == null) {
                h.inv.setItem(i, pane);
            }
        }
        p.openInventory(h.inv);
    }

    private long cooldownLeft(UUID owner, String pieceId) {
        Long last = lastRecover.get(owner + ":" + pieceId);
        long cd = plugin.gear().recoverCooldownHours() * 3600000L;
        return last == null ? 0 : Math.max(0, last + cd - System.currentTimeMillis());
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof RecoverHolder h) || !(e.getWhoClicked() instanceof Player p)) {
            return;
        }
        e.setCancelled(true);
        int s = e.getRawSlot();
        if (s == 22) {
            Bukkit.getScheduler().runTask(plugin, () -> plugin.exchange().open(p, h.back));
            return;
        }
        Rec r = h.slots.get(s);
        if (r == null) {
            return;
        }
        recover(p, r);
        Bukkit.getScheduler().runTask(plugin, () -> openRecover(p, h.back));
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof RecoverHolder) {
            e.setCancelled(true);
        }
    }

    private void recover(Player p, Rec r) {
        GearCatalog cat = plugin.gear();
        GearCatalog.Piece piece = cat.pieces().get(r.piece());
        Rec cur = recs.get(r.serial());
        if (piece == null || cur == null || !"ok".equals(cur.status()) || !cur.owner().equals(p.getUniqueId())) {
            return;
        }
        if (cooldownLeft(p.getUniqueId(), r.piece()) > 0) {
            plugin.send(p, "<red>这件神器 24 小时内已经找回过了");
            return;
        }
        if (p.getInventory().firstEmpty() < 0) {
            plugin.send(p, "<red>背包满了，先空出一格");
            return;
        }
        double fee = Math.round(piece.gold() * cat.recoverRatio());
        net.milkbowl.vault.economy.Economy eco = plugin.economy();
        if (fee > 0 && (eco == null || !eco.has(p, fee))) {
            plugin.send(p, "<red>金币不够：找回要 " + ExchangeMenu.money(fee));
            return;
        }
        if (fee > 0 && !eco.withdrawPlayer(p, fee).transactionSuccess()) {
            plugin.send(p, "<red>扣金币失败，没有找回");
            return;
        }
        recs.put(cur.serial(), new Rec(cur.serial(), cur.piece(), cur.owner(), cur.ownerName(), "void",
                cur.created(), cur.source()));
        lastRecover.put(p.getUniqueId() + ":" + r.piece(), System.currentTimeMillis());
        ItemStack made = GearItems.create(cat, piece, p);
        long serial = issue(made, p, piece, "recover");   // issue() 里会保存
        // 旧的如果还在身上/末影箱，直接删
        purge(p.getInventory(), "找回", p);
        purge(p.getEnderChest(), "找回", p);
        GearItems.give(p, made);
        p.playSound(p.getLocation(), Sound.ITEM_TOTEM_USE, 0.6f, 1.2f);
        plugin.send(p, "<green>[神器]</green> 已找回 " + piece.name() + "（新编号 #" + serial + "，旧的 #" + cur.serial()
                + " 已作废），花费 " + ExchangeMenu.money(fee) + " 金币");
        plugin.getLogger().info(p.getName() + " 找回神器 " + piece.id() + " #" + cur.serial() + " → #" + serial);
    }
}
