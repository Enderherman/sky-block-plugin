package pw.mc1800.sg.rpg;

import com.bekvon.bukkit.residence.Residence;
import com.bekvon.bukkit.residence.protection.ClaimedResidence;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

/** Residence（领地）是可选的：没装就当「不是自己的领地」。 */
final class ResidenceHook {

    private ResidenceHook() {
    }

    /** 没人圈的野地，或者自己是主人、被信任的领地。 */
    static boolean isOpen(Player p, Location loc) {
        if (Bukkit.getPluginManager().getPlugin("Residence") == null) {
            return false;
        }
        try {
            return Impl.isOpen(p, loc);
        } catch (Throwable t) {
            return false;
        }
    }

    private static final class Impl {
        static boolean isOpen(Player p, Location loc) {
            ClaimedResidence r = Residence.getInstance().getResidenceManager().getByLoc(loc);
            return r == null || r.isOwner(p.getUniqueId()) || r.isTrusted(p);
        }
    }
}
