package pw.mc1800.sg.title;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import pw.mc1800.sg.common.db.Database;
import pw.mc1800.sg.common.db.SchemaMigrator;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 全服称号：拥有的称号 + 当前选的称号存 MySQL，聊天/菜单用 PAPI 变量显示，/chenghao 选择 */
public final class TitlePlugin extends JavaPlugin implements Listener {

    static final List<List<String>> SCHEMA = List.of(List.of(
            "CREATE TABLE IF NOT EXISTS sg_title_owned ("
                    + " uuid CHAR(36) NOT NULL, title VARCHAR(32) NOT NULL, name VARCHAR(16) NOT NULL,"
                    + " got_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,"
                    + " PRIMARY KEY (uuid, title)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
            "CREATE TABLE IF NOT EXISTS sg_title_selected ("
                    + " uuid CHAR(36) NOT NULL PRIMARY KEY, name VARCHAR(16) NOT NULL, title VARCHAR(32) NULL,"
                    + " updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP"
                    + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"
    ));

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();

    record Def(String id, String display, String how) {}

    static final class State {
        final Set<String> owned = new LinkedHashSet<>();
        String selected; // null = 不用称号
    }

    private Database db;
    private final Map<String, Def> defs = new LinkedHashMap<>();
    private final Map<UUID, State> cache = new ConcurrentHashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadDefs();
        db = Database.open(this, getConfig().getConfigurationSection("database"));
        try {
            db.update(c -> SchemaMigrator.migrate(c, "sg_title", SCHEMA, getLogger())).join();
        } catch (Exception e) {
            db.logError("建表", e);
        }
        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getPluginManager().registerEvents(new ChatHover(this), this);
        for (Player p : Bukkit.getOnlinePlayers()) load(p.getUniqueId());
        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) new TitleExpansion(this).register();
    }

    @Override
    public void onDisable() {
        if (db != null) db.close();
    }

    private void loadDefs() {
        defs.clear();
        ConfigurationSection s = getConfig().getConfigurationSection("titles");
        if (s == null) return;
        for (String id : s.getKeys(false)) {
            defs.put(id, new Def(id, s.getString(id + ".display", id), s.getString(id + ".how", "")));
        }
    }

    static Component c(String s) { return LEGACY.deserialize(s == null ? "" : s); }
    static Component item(String s) { return c(s).decoration(TextDecoration.ITALIC, false); }
    String prefix() { return getConfig().getString("prefix", ""); }

    // ------------------------------------------------------------ 数据

    private void load(UUID id) {
        db.query(c -> {
            State st = new State();
            try (PreparedStatement ps = c.prepareStatement("SELECT title FROM sg_title_owned WHERE uuid=? ORDER BY got_at")) {
                ps.setString(1, id.toString());
                try (ResultSet rs = ps.executeQuery()) { while (rs.next()) st.owned.add(rs.getString(1)); }
            }
            try (PreparedStatement ps = c.prepareStatement("SELECT title FROM sg_title_selected WHERE uuid=?")) {
                ps.setString(1, id.toString());
                try (ResultSet rs = ps.executeQuery()) { if (rs.next()) st.selected = rs.getString(1); }
            }
            return st;
        }).whenComplete((st, err) -> {
            if (err != null) { db.logError("读取称号", err); return; }
            if (Bukkit.getPlayer(id) != null) cache.put(id, st);
        });
    }

    /** 当前显示的称号（没选、或选的称号已经不存在/不再拥有就是 null） */
    Def current(UUID id) {
        State st = cache.get(id);
        if (st == null || st.selected == null || !st.owned.contains(st.selected)) return null;
        return defs.get(st.selected);
    }

    String noneText() { return getConfig().getString("none-text", "&f无"); }

    /** 发称号。玩家第一次拿到称号时自动戴上；已经主动选过（含选了「不用」）的不改。 */
    void give(UUID id, String name, String title, CommandSender report) {
        Def d = defs.get(title);
        if (d == null) { if (report != null) report.sendMessage("没有这个称号 id：" + title); return; }
        db.query(c -> {
            int added;
            try (PreparedStatement ps = c.prepareStatement("INSERT IGNORE INTO sg_title_owned (uuid,title,name) VALUES (?,?,?)")) {
                ps.setString(1, id.toString()); ps.setString(2, title); ps.setString(3, name);
                added = ps.executeUpdate();
            }
            int sel;
            try (PreparedStatement ps = c.prepareStatement("INSERT IGNORE INTO sg_title_selected (uuid,name,title) VALUES (?,?,?)")) {
                ps.setString(1, id.toString()); ps.setString(2, name); ps.setString(3, title);
                sel = ps.executeUpdate();
            }
            return new int[]{added, sel};
        }).whenComplete((r, err) -> Bukkit.getScheduler().runTask(this, () -> {
            if (err != null) { db.logError("发称号", err); if (report != null) report.sendMessage("发称号失败，看后台日志"); return; }
            State st = cache.get(id);
            if (st != null) {
                st.owned.add(title);
                if (r[1] > 0) st.selected = title;
            }
            if (report != null) report.sendMessage(r[0] > 0 ? "已给 " + name + " 称号 " + title : name + " 已经有称号 " + title);
            Player p = Bukkit.getPlayer(id);
            if (p != null && r[0] > 0) {
                p.sendMessage(c(prefix() + "&f你获得了称号 " + d.display() + (r[1] > 0 ? " &f，已自动佩戴" : "")
                        + "&f！输入 &e/chenghao &f或在菜单「个人信息」里更换。"));
            }
        }));
    }

    void take(UUID id, String title, CommandSender report) {
        db.update(c -> {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM sg_title_owned WHERE uuid=? AND title=?")) {
                ps.setString(1, id.toString()); ps.setString(2, title); ps.executeUpdate();
            }
        }).whenComplete((v, err) -> Bukkit.getScheduler().runTask(this, () -> {
            State st = cache.get(id);
            if (st != null) st.owned.remove(title);
            if (report != null) report.sendMessage(err == null ? "已收回称号 " + title : "失败，看后台日志");
        }));
    }

    void select(Player p, String title) {
        State st = cache.get(p.getUniqueId());
        if (st == null) { p.sendMessage(c(prefix() + "&c称号数据还在读取，稍等一下再试。")); return; }
        if (title != null && !st.owned.contains(title)) return;
        st.selected = title;
        UUID id = p.getUniqueId(); String name = p.getName();
        db.update(c -> {
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO sg_title_selected (uuid,name,title) VALUES (?,?,?)"
                    + " ON DUPLICATE KEY UPDATE name=VALUES(name), title=VALUES(title)")) {
                ps.setString(1, id.toString()); ps.setString(2, name); ps.setString(3, title);
                ps.executeUpdate();
            }
        }).exceptionally(t -> { db.logError("保存称号选择", t); return null; });
        Def d = title == null ? null : defs.get(title);
        p.sendMessage(c(prefix() + (d == null ? "&f已取下称号，现在不显示称号。" : "&f已佩戴称号 " + d.display() + "&f，全服聊天都会显示。")));
    }

    // ------------------------------------------------------------ 事件

    @EventHandler
    public void onJoin(PlayerJoinEvent e) { load(e.getPlayer().getUniqueId()); }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) { cache.remove(e.getPlayer().getUniqueId()); }

    // ------------------------------------------------------------ 界面

    static final class Holder implements InventoryHolder {
        final List<String> slots = new ArrayList<>();
        Inventory inv;
        @Override public Inventory getInventory() { return inv; }
    }

    private static ItemStack icon(Material m, String name, boolean glow, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(item(name));
        List<Component> l = new ArrayList<>();
        for (String s : lore) l.add(item(s));
        meta.lore(l);
        if (glow) {
            meta.addEnchant(Enchantment.UNBREAKING, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        }
        it.setItemMeta(meta);
        return it;
    }

    void open(Player p) {
        State st = cache.get(p.getUniqueId());
        if (st == null) { p.sendMessage(c(prefix() + "&c称号数据还在读取，稍等一下再试。")); load(p.getUniqueId()); return; }
        Holder h = new Holder();
        int rows = Math.min(6, Math.max(3, (defs.size() + 8) / 9 + 2));
        Inventory inv = Bukkit.createInventory(h, rows * 9, c("&6&l我的称号"));
        h.inv = inv;
        for (int i = 0; i < rows * 9; i++) h.slots.add(null);
        for (int i = 0; i < 9; i++) inv.setItem(i, icon(Material.ORANGE_STAINED_GLASS_PANE, " ", false));
        Def cur = current(p.getUniqueId());
        int slot = 9;
        for (Def d : defs.values()) {
            if (slot >= (rows - 1) * 9) break;
            boolean own = st.owned.contains(d.id());
            boolean on = cur != null && cur.id().equals(d.id());
            if (own) {
                inv.setItem(slot, icon(Material.NAME_TAG, d.display(), on, "",
                        "&f获得方式：&e" + d.how(), "", on ? "&a&l✔ 正在佩戴" : "&e点击佩戴"));
                h.slots.set(slot, d.id());
            } else {
                inv.setItem(slot, icon(Material.PAPER, d.display(), false, "", "&c还没获得", "&f获得方式：&e" + d.how()));
            }
            slot++;
        }
        int last = rows * 9;
        for (int i = last - 9; i < last; i++) inv.setItem(i, icon(Material.ORANGE_STAINED_GLASS_PANE, " ", false));
        inv.setItem(last - 9 + 3, icon(Material.BARRIER, "&c不使用称号", cur == null, "", "&f聊天里不显示称号", "",
                cur == null ? "&a&l✔ 当前就是不使用" : "&e点击取下称号"));
        h.slots.set(last - 9 + 3, "");
        inv.setItem(last - 9 + 4, icon(Material.BOOK, "&e&l当前称号",
                false, "", cur == null ? noneText() : cur.display(), "", "&f已拥有 &a" + st.owned.size() + " &f/ &a" + defs.size()));
        inv.setItem(last - 9 + 5, icon(Material.OAK_DOOR, "&a关闭", false));
        h.slots.set(last - 9 + 5, "#close");
        p.openInventory(inv);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getInventory()) return;
        int s = e.getRawSlot();
        if (s < 0 || s >= h.slots.size()) return;
        String v = h.slots.get(s);
        if (v == null) return;
        if ("#close".equals(v)) { p.closeInventory(); return; }
        select(p, v.isEmpty() ? null : v);
        open(p);
    }

    // ------------------------------------------------------------ 指令

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("chenghao")) {
            if (sender instanceof Player p) open(p);
            return true;
        }
        if (!sender.hasPermission("sg.title.admin")) return true;
        if (args.length == 0) {
            sender.sendMessage("/sgtitle give <玩家> <称号id> | take <玩家> <称号id> | list | reload");
            return true;
        }
        switch (args[0].toLowerCase()) {
            case "give", "take" -> {
                if (args.length < 3) { sender.sendMessage("用法: /sgtitle " + args[0] + " <玩家> <称号id>"); return true; }
                Player online = Bukkit.getPlayerExact(args[1]);
                @SuppressWarnings("deprecation")
                OfflinePlayer op = online != null ? online : Bukkit.getOfflinePlayer(args[1]);
                String name = op.getName() == null ? args[1] : op.getName();
                if ("give".equalsIgnoreCase(args[0])) give(op.getUniqueId(), name, args[2], sender);
                else take(op.getUniqueId(), args[2], sender);
            }
            case "list" -> defs.values().forEach(d -> sender.sendMessage(d.id() + " = " + d.display() + " (" + d.how() + ")"));
            case "reload" -> {
                reloadConfig();
                loadDefs();
                sender.sendMessage("SG-Title 已重载，称号 " + defs.size() + " 个");
            }
            default -> sender.sendMessage("未知子指令");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!command.getName().equalsIgnoreCase("sgtitle")) return List.of();
        if (args.length == 1) return List.of("give", "take", "list", "reload");
        if (args.length == 3) return new ArrayList<>(defs.keySet());
        return null;
    }
}
