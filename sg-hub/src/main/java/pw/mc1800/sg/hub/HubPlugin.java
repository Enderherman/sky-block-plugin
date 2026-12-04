package pw.mc1800.sg.hub;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/** SG-Hub 入口：大厅与通用体验小功能。 */
public final class HubPlugin extends JavaPlugin {

    private volatile HubSettings settings;
    private LobbyListener lobby;
    private BukkitTask tipsTask;
    private Portals portals;
    private MenuItem menuItem;
    private CarpetFlow carpetFlow;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        settings = HubSettings.load(getConfig(), getLogger());
        lobby = new LobbyListener(this);
        var pm = getServer().getPluginManager();
        pm.registerEvents(new CommonListener(this), this);
        pm.registerEvents(lobby, this);
        startTips();
        applyLobbyWorlds();
        menuItem = new MenuItem(this);
        menuItem.load(getConfig());
        pm.registerEvents(menuItem, this);
        portals = new Portals(this);
        portals.load(getConfig());
        pm.registerEvents(portals, this);
        carpetFlow = new CarpetFlow(this);
        carpetFlow.load(getConfig().getConfigurationSection("carpet-flow"));
        getServer().getMessenger().registerOutgoingPluginChannel(this, Portals.CHANNEL);
        getServer().getMessenger().registerIncomingPluginChannel(this, Portals.CHANNEL, portals);
        if (Text.papi()) {
            new HubExpansion(this).register();
        }
        HubSettings s = settings;
        getLogger().info("已启用：Shift+F 菜单 " + onOff(s.shiftF()) + "，小贴士 " + onOff(s.tips())
                + "，聊天格式 " + onOff(s.chat()) + "，大厅模式 " + onOff(s.lobby().enabled())
                + "，菜单物品 " + onOff(menuItem.enabled()) + "，" + portals.summary() + "，" + carpetFlow.summary() + "，PlaceholderAPI " + (Text.papi() ? "已找到" : "未安装"));
    }

    @Override
    public void onDisable() {
        if (tipsTask != null) {
            tipsTask.cancel();
        }
        if (portals != null) {
            portals.stop();
        }
        if (carpetFlow != null) {
            carpetFlow.stop();
        }
    }

    private static String onOff(boolean b) {
        return b ? "开" : "关";
    }

    private void startTips() {
        if (tipsTask != null) {
            tipsTask.cancel();
            tipsTask = null;
        }
        if (settings.tips() && (!settings.tipMessages().isEmpty() || !settings.tipBeforeLogin().isEmpty())) {
            tipsTask = new TipsTask(this).start();
        }
    }

    /** 大厅模式：所有世界设为和平（server.properties 的 difficulty 对已有世界不一定生效）。 */
    private void applyLobbyWorlds() {
        if (!settings.lobby().enabled() || !getConfig().getBoolean("lobby.peaceful", true)) {
            return;
        }
        for (org.bukkit.World w : getServer().getWorlds()) {
            w.setDifficulty(org.bukkit.Difficulty.PEACEFUL);
        }
    }

    Portals portals() {
        return portals;
    }

    HubSettings settings() {
        return settings;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            reloadConfig();
            settings = HubSettings.load(getConfig(), getLogger());
            startTips();
            applyLobbyWorlds();
            portals.load(getConfig());
            menuItem.load(getConfig());
            carpetFlow.load(getConfig().getConfigurationSection("carpet-flow"));
            sender.sendMessage(Text.color("&a[SG-Hub] 配置已重载。大厅道具在玩家下次进服时更新。"));
            return true;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("menuitem")) {
            // 给 zMenu 的 /cd 用：控制台执行，背包里没有菜单物品才发
            org.bukkit.entity.Player p = getServer().getPlayerExact(args[1]);
            if (p == null) {
                sender.sendMessage(Text.color("&c玩家不在线：" + args[1]));
            } else if (!menuItem.enabled()) {
                sender.sendMessage(Text.color("&c本服没开 menu-item"));
            } else if (menuItem.give(p)) {
                p.sendMessage(Text.color("&a已发放菜单物品，右键打开菜单。"));
            }
            return true;
        }
        sender.sendMessage(Text.color("&e/sghub reload &7- 重载配置"));
        sender.sendMessage(Text.color("&e/sghub menuitem <玩家> &7- 补发菜单物品（背包有就不发）"));
        return true;
    }
}
