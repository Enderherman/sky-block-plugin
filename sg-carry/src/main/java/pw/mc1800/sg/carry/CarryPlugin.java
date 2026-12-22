package pw.mc1800.sg.carry;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * 给 ClickMobs 补保护：
 * <ul>
 *   <li>只有 allowed-worlds 里的世界能抱/放生物（主城、PVP、刷怪区不行）</li>
 *   <li>空岛世界走 BentoBox 岛屿权限（自定义岛屿设置「抱起生物」，默认成员及以上）</li>
 *   <li>公会世界由 SG-Guild 自己的保护拦截外人</li>
 *   <li>地皮世界走 PlotSquared，领地世界走 Residence（主人和被信任的人）</li>
 *   <li>MythicMobs 怪一律不能抱</li>
 *   <li>抱起后的物品名改成中文</li>
 * </ul>
 * ClickMobs 只在空手蹲下右键时抱（配置 blacklisted_items_in_hand: ?all），所以这里也只管这种情况。
 */
public final class CarryPlugin extends JavaPlugin {

    private CarrySettings settings;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        settings = new CarrySettings(getConfig());
        getServer().getPluginManager().registerEvents(new CarryListener(this), this);
        if (Bukkit.getPluginManager().isPluginEnabled("BentoBox")) {
            try {
                BentoBoxHook.register(this);
            } catch (Throwable t) {
                getLogger().warning("注册 BentoBox 岛屿设置失败，空岛世界将只允许岛员抱生物以外的检查: " + t);
            }
        } else {
            getLogger().warning("没找到 BentoBox，空岛世界不做岛屿权限检查！");
        }
        ResidenceHook.init(this);
    }

    CarrySettings settings() {
        return settings;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            reloadConfig();
            settings = new CarrySettings(getConfig());
            ResidenceHook.init(this);
            sender.sendMessage("SG-Carry 配置已重载");
            return true;
        }
        return false;
    }
}
