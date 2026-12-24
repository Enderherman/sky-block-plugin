package pw.mc1800.sg.mini;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import pw.mc1800.sg.common.db.Database;
import pw.mc1800.sg.common.db.SchemaMigrator;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class MiniPlugin extends JavaPlugin {

    private Database database;
    private HubFun fun;
    private Store store;
    private ParkourService parkour;
    private Menus menus;
    private HubFeatures hub;
    private final Map<String, Course> courses = new LinkedHashMap<>();
    private final Map<String, List<Store.Row>> topLevel = new ConcurrentHashMap<>();
    private final Map<String, List<Store.Row>> topTime = new ConcurrentHashMap<>();
    private volatile List<Store.Row> topPool = Collections.emptyList();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadCourses();
        database = Database.open(this, getConfig().getConfigurationSection("database"));
        store = new Store(database);
        try {
            database.update(c -> SchemaMigrator.migrate(c, "sg_mini", Store.SCHEMA, getLogger())).join();
        } catch (Exception e) {
            database.logError("建表", e);
        }
        parkour = new ParkourService(this);
        menus = new Menus(this);
        hub = new HubFeatures(this);
        hub.load();
        Bukkit.getPluginManager().registerEvents(parkour, this);
        Bukkit.getPluginManager().registerEvents(menus, this);
        fun = new HubFun(this);
        Bukkit.getPluginManager().registerEvents(fun, this);
        Bukkit.getScheduler().runTaskTimer(this, fun::tick, 30L, 10L);
        for (Player p : Bukkit.getOnlinePlayers()) {
            parkour.load(p);
            parkour.syncTags(p);
        }
        Bukkit.getScheduler().runTaskTimer(this, parkour::tick, 20L, 2L);
        Bukkit.getScheduler().runTaskTimer(this, hub::tick, 21L, 4L);
        Bukkit.getScheduler().runTaskTimer(this, parkour::saveDirty, 1200L, 1200L);
        Bukkit.getScheduler().runTaskTimer(this, this::refreshTops, 40L, 20L * getConfig().getInt("top-refresh-seconds", 30));
        // 各世界固定时间（主城圣诞夜，跑酷图白天）
        Bukkit.getScheduler().runTaskTimer(this, this::fixTime, 60L, 20L * 60);
        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            new MiniExpansion(this).register();
        }
    }

    @Override
    public void onDisable() {
        if (parkour != null) parkour.saveAll();
        if (database != null) database.close();
    }

    private void fixTime() {
        ConfigurationSection t = getConfig().getConfigurationSection("world-time");
        if (t == null) return;
        StringBuilder sb = new StringBuilder();
        for (String w : t.getKeys(false)) {
            World world = Bukkit.getWorld(w);
            if (world == null) continue;
            long want = t.getLong(w);
            if (Math.abs(world.getTime() - want) > 200) world.setTime(want);
        }
        for (String w : t.getKeys(false)) {
            World world = Bukkit.getWorld(w);
            if (world != null) sb.append(w).append('=').append(world.getTime()).append(' ');
        }
        if (!timeLogged) {
            getLogger().info("世界时间: " + sb);
            timeLogged = true;
        }
    }

    private boolean timeLogged;

    private void loadCourses() {
        courses.clear();
        ConfigurationSection s = getConfig().getConfigurationSection("courses");
        if (s == null) return;
        for (String id : s.getKeys(false)) {
            courses.put(id, new Course(id, s.getConfigurationSection(id), getLogger()));
        }
    }

    // ------------------------------------------------------------ 访问

    public Database database() { return database; }
    public Store store() { return store; }
    public ParkourService parkour() { return parkour; }
    public HubFeatures hub() { return hub; }
    public Map<String, Course> courses() { return courses; }
    public String prefix() { return getConfig().getString("prefix", "&d&l[小游戏] &r"); }
    public boolean noHunger() { return getConfig().getBoolean("no-hunger", true); }

    public boolean isSafeWorld(World w) {
        return w != null && getConfig().getStringList("safe-worlds").contains(w.getName());
    }

    public Course courseIn(World w) {
        if (w == null) return null;
        for (Course c : courses.values()) if (c.isIn(w)) return c;
        return null;
    }

    public List<Store.Row> topLevel(String course) { return topLevel.get(course); }
    public List<Store.Row> topTime(String course) { return topTime.get(course); }
    public List<Store.Row> topPool() { return topPool; }

    public void refreshTops() {
        int n = getConfig().getInt("top-size", 10);
        for (Course c : courses.values()) {
            store.topLevel(c.id, n).thenAccept(r -> topLevel.put(c.id, r));
            store.topTime(c.id, n).thenAccept(r -> topTime.put(c.id, r));
        }
        store.topPool(n).thenAccept(r -> topPool = r);
    }

    public void toHub(Player p) {
        p.teleport(hub.spawn());
        p.sendMessage(Text.c(prefix() + "&a已回到主城"));
    }

    // ------------------------------------------------------------ 指令

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("sgmini")) return admin(sender, args);
        if (command.getName().equalsIgnoreCase("zhucheng")) {
            if (sender instanceof Player pl) {
                pl.teleport(hub.spawn());
                pl.sendMessage(Text.c(prefix() + "&a已回到主城"));
            }
            return true;
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage("只有玩家能用");
            return true;
        }
        Course here = courseIn(p.getWorld());
        if (command.getName().equalsIgnoreCase("back")) args = new String[]{"cp"};
        if (args.length == 0) {
            if (here != null) menus.openLevels(p, here, Math.max(0, (levelOf(p, here) - 1) / 45));
            else menus.openCourses(p);
            return true;
        }
        switch (args[0].toLowerCase()) {
            case "join", "go" -> {
                Course c = args.length > 1 ? courses.get(args[1]) : null;
                if (c == null) menus.openCourses(p);
                else parkour.join(p, c);
            }
            case "cp", "back" -> {
                if (here == null) { p.sendMessage(Text.c(prefix() + "&c你不在跑酷图里。")); return true; }
                Progress pr = parkour.progress(p, here);
                if (pr != null && pr.active) parkour.teleportLevel(p, here, pr.level);
                else if (pr != null && pr.practiceLevel > 0) parkour.teleportLevel(p, here, pr.practiceLevel);
                else p.teleport(here.entryLocation());
            }
            case "restart", "reset" -> {
                Course c = args.length > 1 ? courses.get(args[1]) : here;
                if (c == null) { p.sendMessage(Text.c(prefix() + "&c用法: /pk restart <图>")); return true; }
                if (!c.isIn(p.getWorld())) parkour.join(p, c);
                parkour.restart(p, c);
            }
            case "leave", "hub" -> toHub(p);
            case "maps" -> menus.openCourses(p);
            case "top" -> {
                Course c = args.length > 1 ? courses.get(args[1]) : here;
                if (c == null) { p.sendMessage(Text.c(prefix() + "&c用法: /pk top <图>")); return true; }
                showTop(p, c);
            }
            default -> p.sendMessage(Text.c(prefix() + "&f/pk 选关 · /pk cp 或 /back 回记录点 · /pk restart 重来 · /pk top 排行 · /pk leave 回主城"));
        }
        return true;
    }

    private int levelOf(Player p, Course c) {
        Progress pr = parkour.progress(p, c);
        return pr == null || !pr.active ? 1 : pr.level;
    }

    private void showTop(Player p, Course c) {
        p.sendMessage(Text.c("&5&m          &r &d&l" + c.name + " 排行 &5&m          "));
        List<Store.Row> lv = topLevel(c.id), tm = topTime(c.id);
        p.sendMessage(Text.c("&b关数榜："));
        for (int i = 0; i < Math.min(5, lv == null ? 0 : lv.size()); i++) {
            Store.Row r = lv.get(i);
            p.sendMessage(Text.c("&f " + (i + 1) + ". &e" + r.name() + " &f" + (r.value() > c.levels() ? "&d已通关" : "第 " + r.value() + " 关")));
        }
        p.sendMessage(Text.c("&b通关耗时榜："));
        for (int i = 0; i < Math.min(5, tm == null ? 0 : tm.size()); i++) {
            Store.Row r = tm.get(i);
            p.sendMessage(Text.c("&f " + (i + 1) + ". &e" + r.name() + " &a" + Text.time(r.value())));
        }
    }

    private boolean admin(CommandSender sender, String[] args) {
        if (args.length == 0) {
            sender.sendMessage("/sgmini reload | poolwin <胜者UUID> [负者UUID] | finish <玩家> <图> | settime <玩家> <图> <时:分:秒.x>");
            return true;
        }
        switch (args[0].toLowerCase()) {
            case "reload" -> {
                if (!sender.hasPermission("sg.mini.admin")) return true;
                reloadConfig();
                loadCourses();
                hub.load();
                refreshTops();
                sender.sendMessage("SG-Mini 已重载，跑酷图 " + courses.size() + " 张");
            }
            case "poolwin" -> {
                // 只给控制台用（台球插件结束一局时调用）
                if (!(sender instanceof ConsoleCommandSender || sender instanceof org.bukkit.command.RemoteConsoleCommandSender) || args.length < 2) return true;
                try {
                    UUID w = UUID.fromString(args[1]);
                    UUID l = args.length > 2 ? UUID.fromString(args[2]) : null;
                    if (w.equals(l)) return true; // 自己打自己不算
                    OfflinePlayer wp = Bukkit.getOfflinePlayer(w);
                    OfflinePlayer lp = l == null ? null : Bukkit.getOfflinePlayer(l);
                    store.poolResult(w, wp.getName(), l, lp == null ? null : lp.getName())
                            .thenRun(() -> Bukkit.getScheduler().runTask(this, this::refreshTops));
                    parkour.bumpPoolWins(w);
                } catch (IllegalArgumentException e) {
                    sender.sendMessage("UUID 格式不对");
                }
            }
            case "finish" -> {
                if (!sender.hasPermission("sg.mini.admin") || args.length < 3) return true;
                Player t = Bukkit.getPlayerExact(args[1]);
                Course c = courses.get(args[2]);
                if (t != null && c != null) {
                    Progress pr = parkour.progress(t, c);
                    if (pr != null) parkour.finish(t, c, pr);
                }
            }
            case "settime" -> {
                // /sgmini settime <玩家> <图> <时:分:秒.十分之一秒>
                if (!sender.hasPermission("sg.mini.admin") || args.length < 4) { sender.sendMessage("用法: /sgmini settime <玩家> <图> 1:18:33.0"); return true; }
                Course c = courses.get(args[2]);
                long ms = parseTime(args[3]);
                if (c == null || ms <= 0) { sender.sendMessage("图名或时间格式不对"); return true; }
                parkour.setBestTime(args[1], c, ms, sender);
                parkour.giveTitle(args[1], c);
            }
            default -> sender.sendMessage("未知子指令");
        }
        return true;
    }

    /** 1:18:33.0 / 18:33.5 / 33.2 → 毫秒，格式不对返回 -1 */
    static long parseTime(String s) {
        try {
            String[] a = s.split(":");
            double sec = Double.parseDouble(a[a.length - 1]);
            long m = a.length > 1 ? Long.parseLong(a[a.length - 2]) : 0;
            long h = a.length > 2 ? Long.parseLong(a[a.length - 3]) : 0;
            return Math.round(((h * 60 + m) * 60 + sec) * 1000);
        } catch (RuntimeException e) {
            return -1;
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (command.getName().equalsIgnoreCase("pk")) {
            if (args.length == 1) out.addAll(List.of("join", "cp", "restart", "top", "leave", "maps"));
            else if (args.length == 2) out.addAll(courses.keySet());
        }
        return out;
    }
}
