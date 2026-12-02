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

    @Override
    public void onEnable() {
        saveDefaultConfig();
        settings = HubSettings.load(getConfig(), getLogger());
        lobby = new LobbyListener(this);
        var pm = getServer().getPluginManager();
        pm.registerEvents(new CommonListener(this), this);
        pm.registerEvents(lobby, this);
        startTips();
        HubSettings s = settings;
        getLogger().info("已启用：Shift+F 菜单 " + onOff(s.shiftF()) + "，小贴士 " + onOff(s.tips())
                + "，聊天格式 " + onOff(s.chat()) + "，大厅模式 " + onOff(s.lobby().enabled())
                + "，PlaceholderAPI " + (Text.papi() ? "已找到" : "未安装"));
    }

    @Override
    public void onDisable() {
        if (tipsTask != null) {
            tipsTask.cancel();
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

    HubSettings settings() {
        return settings;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            reloadConfig();
            settings = HubSettings.load(getConfig(), getLogger());
            startTips();
            sender.sendMessage(Text.color("&a[SG-Hub] 配置已重载。大厅道具在玩家下次进服时更新。"));
            return true;
        }
        sender.sendMessage(Text.color("&e/sghub reload &7- 重载配置"));
        return true;
    }
}
