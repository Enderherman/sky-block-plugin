package pw.mc1800.sg.rpg;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

/** BentoBox（空岛 BSkyBlock、酸岛 AcidIsland）是可选的：没装就当「不是自己的岛」。 */
final class IslandHook {

    private IslandHook() {
    }

    /** 岛主和队友算自己人；合作、信任、访客不算。 */
    static boolean isMember(Player p, Location loc) {
        if (Bukkit.getPluginManager().getPlugin("BentoBox") == null) {
            return false;
        }
        try {
            return Impl.isMember(p, loc);
        } catch (Throwable t) {
            return false;
        }
    }

    private static final class Impl {
        static boolean isMember(Player p, Location loc) {
            return world.bentobox.bentobox.BentoBox.getInstance().getIslandsManager().getIslandAt(loc)
                    .map(i -> i.getMemberSet().contains(p.getUniqueId()))
                    .orElse(false);
        }
    }
}
