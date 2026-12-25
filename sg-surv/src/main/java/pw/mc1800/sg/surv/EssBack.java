package pw.mc1800.sg.surv;

import com.earth2me.essentials.Essentials;
import com.earth2me.essentials.User;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/** 写 Essentials 的 /back 返回点。单独一个类：没装 Essentials 时不会加载。 */
final class EssBack {

    private EssBack() {
    }

    static void set(Player p, Location from) {
        User u = JavaPlugin.getPlugin(Essentials.class).getUser(p);
        if (u != null) {
            u.setLastLocation(from);
        }
    }
}
