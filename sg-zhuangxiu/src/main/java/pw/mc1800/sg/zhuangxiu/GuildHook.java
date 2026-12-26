package pw.mc1800.sg.zhuangxiu;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import pw.mc1800.sg.guild.api.GuildLandApi;

/** 只有装了 SG-Guild 才会加载。公会世界里只有自己公会的地能动。盔甲架的点击在最前面就拦下了，轮不到公会插件，所以在这里查。 */
final class GuildHook {

    private GuildHook() {
    }

    static boolean canUse(Player p, Location l) {
        String world = Bukkit.getPluginManager().getPlugin("SG-Guild").getConfig().getString("land.world", "gonghui");
        if (!l.getWorld().getName().equals(world)) {
            return true;
        }
        GuildLandApi api = Bukkit.getServicesManager().load(GuildLandApi.class);
        int land = api == null ? -1 : api.guildIdAt(l);
        return land >= 0 && land == api.guildIdOf(p.getUniqueId());
    }
}
