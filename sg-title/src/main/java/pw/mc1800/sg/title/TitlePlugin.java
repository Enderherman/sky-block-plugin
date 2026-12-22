package pw.mc1800.sg.title;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import pw.mc1800.sg.common.db.Database;
import pw.mc1800.sg.common.db.SchemaMigrator;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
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

    /** 佩戴时加的属性：amount 直接加，percent 时按百分比。 */
    record Attr(Attribute type, double amount, boolean percent) {}

    /** effect 是佩戴时常驻的药水效果（没有就是 null），attrs 是属性加成，effectText 是给人看的说明 */
    record Def(String id, String display, String how, PotionEffect effect, List<Attr> attrs, String effectText) {}

    private static final NamespacedKey ATTR = new NamespacedKey("sgtitle", "worn");
    /** 效果每次给 30 秒、剩不到 15 秒就续，摘掉称号后最多 30 秒自己消失 */
    private static final int EFFECT_TICKS = 600;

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
        Bukkit.getScheduler().runTaskTimer(this, this::effects, 60L, 20L);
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
            defs.put(id, new Def(id, s.getString(id + ".display", id), s.getString(id + ".how", ""),
                    effect(id, s.getString(id + ".effect", "")), attrs(id, s.getStringList(id + ".attributes")), s.getString(id + ".effect-text", "")));
        }
    }

    /** 「speed 1」→ 速度 I。 */
    private PotionEffect effect(String id, String s) {
        if (s.isBlank()) return null;
        String[] a = s.trim().toLowerCase(Locale.ROOT).split("\\s+");
        PotionEffectType t = Registry.MOB_EFFECT.get(NamespacedKey.minecraft(a[0]));
        if (t == null) { getLogger().warning("称号 " + id + " 的效果写错了：" + s); return null; }
        int level = a.length > 1 ? Math.max(1, Integer.parseInt(a[1])) : 1;
        return new PotionEffect(t, EFFECT_TICKS, level - 1, true, false, true);
    }

    /** 「max_health 4」直接加，「attack_speed 5%」按百分比加。 */
    private List<Attr> attrs(String id, List<String> l) {
        List<Attr> out = new ArrayList<>();
        for (String s : l) {
            String[] a = s.trim().split("\\s+");
            Attribute t = Registry.ATTRIBUTE.get(NamespacedKey.minecraft(a[0].toLowerCase(Locale.ROOT)));
            if (t == null || a.length < 2) { getLogger().warning("称号 " + id + " 的属性写错了：" + s); continue; }
            boolean pct = a[1].endsWith("%");
            double v = Double.parseDouble(pct ? a[1].substring(0, a[1].length() - 1) : a[1]);
            out.add(new Attr(t, pct ? v / 100 : v, pct));
        }
        return out;
    }

    /** 这里称号效果生不生效（跑酷、PVP 场不生效）。 */
    private boolean off(Player p) {
        Location l = p.getLocation();
        String w = l.getWorld().getName();
        if (getConfig().getStringList("effect-disabled-worlds").contains(w)) return true;
        for (String s : getConfig().getStringList("effect-disabled-regions")) {   // 世界 x1 z1 x2 z2
            String[] a = s.trim().split("\\s+");
            if (a.length == 5 && a[0].equals(w) && l.getX() >= Double.parseDouble(a[1]) && l.getZ() >= Double.parseDouble(a[2])
                    && l.getX() < Double.parseDouble(a[3]) + 1 && l.getZ() < Double.parseDouble(a[4]) + 1) return true;
        }
        return false;
    }

    /** 每秒：给戴着带效果称号的人续上；进了不生效的世界就去掉。 */
    private void effects() {
        for (Player p : Bukkit.getOnlinePlayers()) refresh(p);
    }

    private void refresh(Player p) {
        Def d = current(p.getUniqueId());
        PotionEffect want = d == null || p.isDead() || off(p) ? null : d.effect();
        attributes(p, d == null || off(p) ? List.of() : d.attrs());
        for (Def o : defs.values()) {
            if (o.effect() != null && (want == null || !o.effect().getType().equals(want.getType()))) clear(p, o.effect());
        }
        if (want == null) return;
        PotionEffect now = p.getPotionEffect(want.getType());
        // 喝了更强的药水、站在信标旁边，就用那个
        if (now == null || now.getAmplifier() == want.getAmplifier() && !now.isInfinite() && now.getDuration() < EFFECT_TICKS / 2) p.addPotionEffect(want);
    }

    /** 换称号、进出不生效的地方时，把属性加成对上。加成不存盘，下线就没了。 */
    private void attributes(Player p, List<Attr> want) {
        Set<Attribute> all = new LinkedHashSet<>();
        defs.values().forEach(o -> o.attrs().forEach(a -> all.add(a.type())));
        for (Attribute t : all) {
            AttributeInstance in = p.getAttribute(t);
            if (in == null) continue;
            Attr a = want.stream().filter(x -> x.type().equals(t)).findFirst().orElse(null);
            AttributeModifier now = in.getModifier(ATTR);
            AttributeModifier.Operation op = a != null && a.percent() ? AttributeModifier.Operation.ADD_SCALAR : AttributeModifier.Operation.ADD_NUMBER;
            if (now != null && a != null && now.getAmount() == a.amount() && now.getOperation() == op) continue;
            if (now != null) in.removeModifier(ATTR);
            if (a != null) in.addTransientModifier(new AttributeModifier(ATTR, a.amount(), op));
        }
        AttributeInstance hp = p.getAttribute(Attribute.MAX_HEALTH);
        if (!p.isDead() && p.getHealth() > hp.getValue()) p.setHealth(hp.getValue());
    }

    /** 只去掉称号给的那种（环境类、无粒子、不超过 30 秒），玩家自己喝的不动。 */
    private static void clear(Player p, PotionEffect e) {
        PotionEffect now = p.getPotionEffect(e.getType());
        if (now != null && now.isAmbient() && !now.hasParticles() && !now.isInfinite()
                && now.getDuration() <= EFFECT_TICKS && now.getAmplifier() == e.getAmplifier()) {
            p.removePotionEffect(e.getType());
        }
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) { refresh(e.getPlayer()); }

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
        refresh(p);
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
                        "&f获得方式：&e" + d.how(), "&f佩戴效果：&b" + (d.effectText().isEmpty() ? "无" : d.effectText()), "", on ? "&a&l✔ 正在佩戴" : "&e点击佩戴"));
                h.slots.set(slot, d.id());
            } else {
                inv.setItem(slot, icon(Material.PAPER, d.display(), false, "", "&c还没获得", "&f获得方式：&e" + d.how(),
                        "&f佩戴效果：&b" + (d.effectText().isEmpty() ? "无" : d.effectText())));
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
