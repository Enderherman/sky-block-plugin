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
        portals = new Portals(this);
        portals.load(getConfig());
        pm.registerEvents(portals, this);
        getServer().getMessenger().registerOutgoingPluginChannel(this, Portals.CHANNEL);
        getServer().getMessenger().registerIncomingPluginChannel(this, Portals.CHANNEL, portals);
        if (Text.papi()) {
            new HubExpansion(this).register();
        }
        HubSettings s = settings;
        getLogger().info("已启用：Shift+F 菜单 " + onOff(s.shiftF()) + "，小贴士 " + onOff(s.tips())
                + "，聊天格式 " + onOff(s.chat()) + "，大厅模式 " + onOff(s.lobby().enabled())
                + "，" + portals.summary() + "，PlaceholderAPI " + (Text.papi() ? "已找到" : "未安装"));
    }

    @Override
    public void onDisable() {
        if (tipsTask != null) {
            tipsTask.cancel();
        }
        if (portals != null) {
            portals.stop();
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
            sender.sendMessage(Text.color("&a[SG-Hub] 配置已重载。大厅道具在玩家下次进服时更新。"));
            return true;
        }
        sender.sendMessage(Text.color("&e/sghub reload &7- 重载配置"));
        return true;
    }
}
