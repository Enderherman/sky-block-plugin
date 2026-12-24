package pw.mc1800.sg.lingdi;

import com.bekvon.bukkit.residence.protection.ClaimedResidence;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/** /lingdiguanli 领地面板（Residence），/dipiguanli 地皮面板（PlotSquared），领地世界飞行。 */
public final class LingdiPlugin extends JavaPlugin {

    private static LingdiPlugin me;

    private Flight flight;

    @Override
    public void onEnable() {
        me = this;
        saveDefaultConfig();
        Bukkit.getPluginManager().registerEvents(new Panel.Events(this), this);
        Bukkit.getPluginManager().registerEvents(new Reselect(this), this);
        flight = new Flight(this);
        Bukkit.getPluginManager().registerEvents(flight, this);
        flight.start();
        // 等所有世界和领地都载好再补
        Bukkit.getScheduler().runTask(this, () -> Height.raise(this));
        getLogger().info("领地飞行已启用：" + getConfig().getStringList("fly.worlds") + "；地皮面板" + (plots() ? "已启用" : "没启用（没装 PlotSquared）"));
    }

    @Override
    public void onDisable() {
        if (flight != null) {
            flight.stop();
        }
    }

    static Flight flight() {
        return me.flight;
    }

    /** 过一会儿再做，人走了就不做。 */
    static void later(Player p, long ticks, Runnable act) {
        Bukkit.getScheduler().runTaskLater(me, () -> {
            if (p.isOnline()) {
                act.run();
            }
        }, ticks);
    }

    private static boolean plots() {
        return Bukkit.getPluginManager().isPluginEnabled("PlotSquared");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("reload") && sender.hasPermission("sglingdi.admin")) {
            reloadConfig();
            sender.sendMessage("SG-Lingdi 配置已重载");
            return true;
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage("只有玩家能用");
            return true;
        }
        if (command.getName().equals("dipiguanli")) {
            if (plots()) {
                PlotPanel.list(p);
            } else {
                Panel.say(p, "&c这个区没有地皮");
            }
            return true;
        }
        ClaimedResidence r = args.length >= 1 ? ResPanel.mine(p, args[0]) : null;
        if (r != null) {
            ResPanel.one(p, r);
        } else {
            ResPanel.list(p);
        }
        return true;
    }
}
