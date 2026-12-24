package pw.mc1800.sg.shop;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import pw.mc1800.sg.common.db.Database;
import pw.mc1800.sg.common.hook.EconomyHook;

import java.io.File;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** SG-Shop 入口：系统回收、系统商店、飞行和增益、新号门槛。 */
public final class ShopPlugin extends JavaPlugin implements Listener {

    private Settings settings;
    private Database database;
    private ShopStore store;
    private EconomyHook economy;
    private Recycler recycler;
    private RecycleGui recycleGui;
    private ShopMenu shopMenu;
    private Perks perks;
    private ChatPrompt prompt;
    private final List<BukkitTask> tasks = new ArrayList<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        for (String f : List.of("recycle.yml", "shop.yml")) {
            if (!new File(getDataFolder(), f).exists()) {
                saveResource(f, false);
            }
        }
        database = Database.open(this, getConfig().getConfigurationSection("database"));
        store = new ShopStore(database);
        economy = EconomyHook.find(this);
        recycler = new Recycler(this);
        recycleGui = new RecycleGui(this);
        shopMenu = new ShopMenu(this);
        perks = new Perks(this);
        prompt = new ChatPrompt(this);
        loadAll();

        var pm = getServer().getPluginManager();
        pm.registerEvents(this, this);
        pm.registerEvents(recycleGui, this);
        pm.registerEvents(shopMenu, this);
        pm.registerEvents(perks, this);
        pm.registerEvents(prompt, this);
        pm.registerEvents(new Guards(this), this);

        store.migrate(getLogger()).whenComplete((v, err) -> {
            if (err != null) {
                database.logError("建表", err);
                return;
            }
            Bukkit.getScheduler().runTask(this, () -> {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    recycler.load(p);
                }
                recycler.refreshStats();
            });
        });
        long statsTicks = 20L * 60 * settings.statsMinutes;
        tasks.add(Bukkit.getScheduler().runTaskTimer(this, () -> recycler.refreshStats(), statsTicks, statsTicks));
        tasks.add(Bukkit.getScheduler().runTaskTimer(this, perks::tick, 20L, 20L));
        getLogger().info("已启用：回收 " + recycler.catalog().groups().size() + " 组物品，全局系数 " + settings.globalFactor
                + "，经济 " + (economy.available() ? "已找到" : "暂未找到") + "，BentoBox "
                + (Bukkit.getPluginManager().isPluginEnabled("BentoBox") ? "已找到" : "未找到（岛上飞行不可用）"));
    }

    @Override
    public void onDisable() {
        tasks.forEach(BukkitTask::cancel);
        if (perks != null) {
            perks.stopAll();
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            RecycleGui.returnItems(p);
            p.getOpenInventory().close();
        }
        if (database != null) {
            database.close();
        }
    }

    private void loadAll() {
        reloadConfig();
        settings = Settings.load(getConfig(), getLogger());
        Catalog catalog = Catalog.load(YamlConfiguration.loadConfiguration(new File(getDataFolder(), "recycle.yml")), getLogger());
        recycler.configure(catalog, new Pricing(settings.tiers), settings.recoverHours, settings.globalFactor, settings.remoteFee);
        shopMenu.load(YamlConfiguration.loadConfiguration(new File(getDataFolder(), "shop.yml")), getLogger());
    }

    // ---------- 给其它类用 ----------

    Settings settings() {
        return settings;
    }

    ShopStore store() {
        return store;
    }

    EconomyHook economy() {
        return economy;
    }

    Recycler recycler() {
        return recycler;
    }

    ShopMenu shopMenu() {
        return shopMenu;
    }

    ChatPrompt prompt() {
        return prompt;
    }

    RecycleGui recycleGui() {
        return recycleGui;
    }

    Perks perks() {
        return perks;
    }

    LocalDate today() {
        return LocalDate.now(settings.zone);
    }

    void send(CommandSender to, String text) {
        to.sendMessage(Text.color(text));
    }

    void msg(CommandSender to, String key) {
        String s = getConfig().getString("messages." + key);
        send(to, s == null ? "&c[" + key + "]" : s);
    }

    void notifyAdmins(String text) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasPermission("sg.shop.admin")) {
                send(p, text);
            }
        }
    }

    // ---------- 事件 ----------

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        recycler.load(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        recycler.unload(e.getPlayer().getUniqueId());
    }

    // ---------- 指令 ----------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        if (name.equals("sgshop")) {
            return admin(sender, args);
        }
        if (!(sender instanceof Player p)) {
            send(sender, "&c只有玩家能用");
            return true;
        }
        switch (name) {
            case "huishou" -> {
                String sub = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "";
                switch (sub) {
                    case "list", "jiage", "价格", "价目表" -> recycleGui.openPrices(p, args.length > 1 ? args[1] : null);
                    case "sell", "卖" -> {
                        if (args.length < 2) {
                            send(p, "&c用法：/huishou sell <回收项>");
                        } else {
                            prompt.askSell(p, args[1]);
                        }
                    }
                    default -> recycleGui.openSell(p);
                }
            }
            case "shangdian" -> {
                if (args.length >= 2 && (args[0].equalsIgnoreCase("buy") || args[0].equals("买"))) {
                    int times = 0;
                    if (args.length >= 3) {
                        try {
                            times = Integer.parseInt(args[2]);
                        } catch (NumberFormatException ignored) {
                            times = 0;
                        }
                    }
                    if (times > 0) {
                        shopMenu.buyDirect(p, args[1], times);
                    } else {
                        prompt.askBuy(p, args[1]);
                    }
                } else if (args.length >= 1 && List.of("搜", "搜索", "search", "s", "find").contains(args[0].toLowerCase(Locale.ROOT))) {
                    if (args.length < 2) {
                        prompt.askSearch(p);
                    } else {
                        shopMenu.openSearch(p, String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length)), 0);
                    }
                } else if (args.length >= 1 && shopMenu.category(args[0]) == null) {
                    shopMenu.openSearch(p, String.join(" ", args), 0);
                } else {
                    shopMenu.open(p, args.length > 0 ? args[0] : null, args.length > 1 ? args[1] : null, 0);
                }
            }
            case "feixing" -> perks.toggleFly(p);
            default -> {
                return false;
            }
        }
        return true;
    }

    private boolean admin(CommandSender s, String[] args) {
        if (!s.hasPermission("sg.shop.admin")) {
            msg(s, "no-permission");
            return true;
        }
        String sub = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "status";
        switch (sub) {
            case "reload" -> {
                loadAll();
                recycler.refreshStats();
                send(s, "&a已重新读取 config.yml、recycle.yml、shop.yml（数据库设置要重启才生效）");
            }
            case "factor" -> {
                if (args.length < 2) {
                    send(s, "&7当前全局系数：&f" + recycler.globalFactor() + " &7用法：/sgshop factor 0.9");
                    return true;
                }
                double f;
                try {
                    f = Double.parseDouble(args[1]);
                } catch (NumberFormatException e) {
                    send(s, "&c不是数字");
                    return true;
                }
                if (f <= 0 || f > 5) {
                    send(s, "&c系数要在 0~5 之间");
                    return true;
                }
                recycler.setGlobalFactor(f);
                getConfig().set("recycle.global-factor", f);
                saveConfig();
                send(s, "&a全局系数已改为 " + f + "（已写入 config.yml）");
            }
            case "pause", "resume" -> {
                if (args.length < 2 || recycler.catalog().group(args[1]) == null) {
                    send(s, "&c用法：/sgshop " + sub + " <组名>，组名见 recycle.yml");
                    return true;
                }
                if (sub.equals("pause")) {
                    recycler.pause(recycler.catalog().group(args[1]), "管理员手动暂停（" + s.getName() + "）");
                    send(s, "&e已暂停回收 " + args[1]);
                } else {
                    recycler.resume(args[1]);
                    send(s, "&a已恢复回收 " + args[1]);
                }
            }
            case "status" -> {
                send(s, "&6[SG-Shop] &7全局系数 &f" + recycler.globalFactor() + " &7近 7 天活跃 &f" + recycler.active7()
                        + " &7人，已有 &f" + recycler.historyDays(today()) + " &7天回收记录，动态价 "
                        + (settings.dynamicEnabled ? "&a开（第 " + settings.dynamicStartAfterDays + " 天起生效）" : "&c关"));
                send(s, "&7暂停中：&f" + (recycler.paused().isEmpty() ? "无" : String.join("、", recycler.paused())));
            }
            case "price" -> {
                if (args.length < 2 || recycler.catalog().group(args[1]) == null) {
                    send(s, "&c用法：/sgshop price <组名>");
                    return true;
                }
                Catalog.Group g = recycler.catalog().group(args[1]);
                send(s, "&f" + g.name + " &7基础价 " + Catalog.fmt(g.price) + "/" + g.unitName() + "，满价额度 "
                        + Catalog.fmt(g.quotaUnits) + g.unitName() + "，全服行情 ×" + String.format("%.2f", recycler.dynamicOf(g))
                        + (recycler.paused().contains(g.id) ? " &c（暂停中）" : ""));
            }
            default -> send(s, "&7/sgshop status | reload | factor <系数> | pause <组> | resume <组> | price <组>");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        if (name.equals("huishou") && args.length == 1) {
            out.addAll(List.of("list", "sell"));
        } else if (name.equals("huishou") && args.length == 2 && args[0].equalsIgnoreCase("sell")) {
            for (Catalog.Group g : recycler.catalog().groups()) {
                out.add(g.id);
            }
        } else if (name.equals("shangdian") && args.length == 1) {
            out.add("buy");
            out.add("搜");
            out.addAll(shopMenu.categoryIds());
        } else if (name.equals("shangdian") && args.length == 2 && shopMenu.category(args[0]) != null) {
            for (ShopMenu.Sub sb : shopMenu.category(args[0]).subs()) {
                out.add(sb.id());
            }
        } else if (name.equals("shangdian") && args.length == 2 && args[0].equalsIgnoreCase("buy")) {
            out.addAll(shopMenu.offerIds());
        } else if (name.equals("sgshop") && sender.hasPermission("sg.shop.admin")) {
            if (args.length == 1) {
                out.addAll(List.of("status", "reload", "factor", "pause", "resume", "price"));
            } else if (args.length == 2 && List.of("pause", "resume", "price").contains(args[0].toLowerCase(Locale.ROOT))) {
                for (Catalog.Group g : recycler.catalog().groups()) {
                    out.add(g.id);
                }
            }
        }
        String last = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(x -> !x.toLowerCase(Locale.ROOT).startsWith(last));
        return out;
    }
}
