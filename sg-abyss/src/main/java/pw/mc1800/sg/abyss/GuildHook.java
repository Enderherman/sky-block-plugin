package pw.mc1800.sg.abyss;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/** 给 SG-Guild 的公会周目标报进度；没装或版本低于 1.2（不认识这个指令）就跳过。 */
final class GuildHook {

    private GuildHook() {
    }

    static void activity(Player p, String type, int n) {
        if (Bukkit.getPluginManager().isPluginEnabled("SG-Guild") && Bukkit.getCommandMap().getCommand("sgguild") != null) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "sgguild activity " + p.getName() + " " + type + " " + n);
        }
    }
}
