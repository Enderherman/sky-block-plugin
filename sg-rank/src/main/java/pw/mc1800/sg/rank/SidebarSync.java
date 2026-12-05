package pw.mc1800.sg.rank;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.EventExecutor;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import pw.mc1800.sg.common.hook.EconomyHook;

import java.io.File;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * 侧边栏实时刷新：在 TAB 里注册「不自动刷新」的变量，数值变了才推给 TAB，TAB 立刻重画侧边栏。
 * <ul>
 *   <li>%sgrank-name% 军衔名、%sgrank-jindu% 军衔经验进度（如 50/150，满级显示「已满级」）：军衔经验变动时推送</li>
 *   <li>%sgrank-jinbi% 金币余额：监听经济插件的「余额已变动」事件（OpenEco 的 BalanceChangedEvent / PayCompletedEvent），
 *       下一 tick 比对余额，变了就推送；另有低频兜底检查（默认 5 秒），防止有插件绕过事件改钱</li>
 * </ul>
 * 没装 TAB 时整个功能不启用。
 */
final class SidebarSync implements Listener {

    private static final DecimalFormat MONEY = new DecimalFormat("#,##0");

    private final RankPlugin plugin;
    private final EconomyHook economy;
    private final Map<UUID, String> lastMoney = new ConcurrentHashMap<>();
    private TabBridge tab;
    private BukkitTask fallbackTask;
    private boolean moneyCheckQueued;

    SidebarSync(RankPlugin plugin) {
        this.plugin = plugin;
        this.economy = EconomyHook.find(plugin);
    }

    /** @return false = 没装 TAB，不启用 */
    boolean start() {
        Plugin tabPlugin = Bukkit.getPluginManager().getPlugin("TAB");
        if (tabPlugin == null) {
            return false;
        }
        try {
            tab = new TabBridge(plugin, this);
        } catch (LinkageError e) {
            plugin.getLogger().warning("TAB 版本不兼容，侧边栏实时刷新不可用：" + e);
            return false;
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        hookEconomyEvents();
        long period = Math.max(20L, plugin.getConfig().getLong("sidebar.money-fallback-seconds", 5) * 20L);
        fallbackTask = Bukkit.getScheduler().runTaskTimer(plugin, this::checkAllMoney, period, period);
        return true;
    }

    void stop() {
        if (fallbackTask != null) {
            fallbackTask.cancel();
        }
        HandlerList.unregisterAll(this);
        if (tab != null) {
            tab.close();
        }
    }

    // ---------- 变量的当前值（TAB 首次显示或重载时会来要） ----------

    String rankName(UUID uuid) {
        RankData d = plugin.service().cached(uuid);
        return d == null ? "..." : plugin.settings().rules().levelFor(d.exp()).name();
    }

    String rankProgress(UUID uuid) {
        RankData d = plugin.service().cached(uuid);
        if (d == null) {
            return "...";
        }
        RankRules rules = plugin.settings().rules();
        RankLevel next = rules.next(rules.levelFor(d.exp()));
        return next == null ? d.exp() + " (已满级)" : d.exp() + "/" + next.exp();
    }

    /** TAB 可能在它自己的线程来要值：只给缓存，缓存没有时排一次主线程检查。 */
    String money(UUID uuid) {
        String v = lastMoney.get(uuid);
        if (v == null) {
            queueMoneyCheck();
            return "...";
        }
        return v;
    }

    /** TAB 加载完一个玩家（进服、/tab reload）：把当前值全推一遍。 */
    void playerLoaded(UUID uuid) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            rankChanged(uuid);
            lastMoney.remove(uuid);
            checkAllMoney();
        });
    }

    // ---------- 推送 ----------

    /** 军衔经验/等级变了（击杀、刷怪、管理员改、进服加载完、重载配置）。主线程调用。 */
    void rankChanged(UUID uuid) {
        if (tab != null) {
            tab.push(uuid, TabBridge.NAME, rankName(uuid));
            tab.push(uuid, TabBridge.PROGRESS, rankProgress(uuid));
        }
    }

    /** 经济事件可能在异步线程触发，统一排到下一 tick 在主线程比对。 */
    private void queueMoneyCheck() {
        if (moneyCheckQueued || !plugin.isEnabled()) {
            return;
        }
        moneyCheckQueued = true;
        Bukkit.getScheduler().runTask(plugin, () -> {
            moneyCheckQueued = false;
            checkAllMoney();
        });
    }

    private void checkAllMoney() {
        if (tab == null || !economy.available()) {
            return;
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            String old = lastMoney.get(id);
            String now = MONEY.format(Math.floor(economy.balance(p)));
            if (!Objects.equals(old, now)) {
                lastMoney.put(id, now);
                tab.push(id, TabBridge.MONEY, now);
            }
        }
    }

    @org.bukkit.event.EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        lastMoney.remove(e.getPlayer().getUniqueId());
    }

    /**
     * 不编译依赖经济插件：在经济插件的 jar 里找名字以这些结尾的事件类，找到就监听。
     * OpenEco 1.8：BalanceChangedEvent（改钱成功后）、PayCompletedEvent（转账成功后）。
     */
    private void hookEconomyEvents() {
        List<String> suffixes = plugin.getConfig().getStringList("sidebar.money-events");
        if (suffixes.isEmpty()) {
            suffixes = List.of("BalanceChangedEvent", "PayCompletedEvent");
        }
        List<String> hooked = new ArrayList<>();
        EventExecutor exec = (listener, event) -> queueMoneyCheck();
        for (Plugin p : Bukkit.getPluginManager().getPlugins()) {
            String name = p.getName().toLowerCase();
            if (!name.contains("eco") || p == plugin) {
                continue;
            }
            File file = jarOf(p);
            if (file == null) {
                continue;
            }
            try (JarFile jar = new JarFile(file)) {
                Enumeration<JarEntry> en = jar.entries();
                while (en.hasMoreElements()) {
                    String entry = en.nextElement().getName();
                    if (!entry.endsWith(".class") || entry.contains("$")) {
                        continue;
                    }
                    String cls = entry.substring(0, entry.length() - 6).replace('/', '.');
                    String simple = cls.substring(cls.lastIndexOf('.') + 1);
                    if (!suffixes.contains(simple)) {
                        continue;
                    }
                    try {
                        Class<?> c = Class.forName(cls, false, p.getClass().getClassLoader());
                        if (Event.class.isAssignableFrom(c)) {
                            @SuppressWarnings("unchecked")
                            Class<? extends Event> ec = (Class<? extends Event>) c;
                            Bukkit.getPluginManager().registerEvent(ec, this, EventPriority.MONITOR, exec, plugin, true);
                            hooked.add(p.getName() + ":" + simple);
                        }
                    } catch (Throwable t) {
                        plugin.getLogger().fine("跳过 " + cls + "：" + t);
                    }
                }
            } catch (Exception e) {
                plugin.getLogger().fine("读取 " + file + " 失败：" + e);
            }
        }
        if (hooked.isEmpty()) {
            plugin.getLogger().info("侧边栏：没找到经济插件的余额事件，金币只靠兜底检查刷新");
        } else {
            plugin.getLogger().info("侧边栏：金币变动监听 " + hooked);
        }
    }

    private static File jarOf(Plugin p) {
        try {
            var src = p.getClass().getProtectionDomain().getCodeSource();
            if (src == null) {
                return null;
            }
            File f = new File(src.getLocation().toURI());
            return f.isFile() ? f : null;
        } catch (Exception e) {
            return null;
        }
    }
}
