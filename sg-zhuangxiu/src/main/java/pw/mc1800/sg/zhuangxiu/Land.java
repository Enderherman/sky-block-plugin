package pw.mc1800.sg.zhuangxiu;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.logging.Level;

/**
 * 这个位置的东西能不能动：Residence 领地看主人和 container 标记，PlotSquared 地皮看是不是主人或成员（这两个用反射），
 * 岛屿看 BentoBox 的盔甲架权限，公会世界看是不是自己公会的地。插件都可以没有。
 */
final class Land {

    private final ZhuangxiuPlugin plugin;
    private Object manager;
    private Object flag;
    private Method byLoc;
    private Method owner;
    private Method perms;
    private Method has;
    private Method plotAt;
    private Method area;
    private Method ownedPlot;
    private Method added;
    private boolean warned;
    private final boolean islands;
    private final boolean guilds;

    Land(ZhuangxiuPlugin plugin) {
        this.plugin = plugin;
        islands = plugin.getServer().getPluginManager().isPluginEnabled("BentoBox");
        guilds = plugin.getServer().getPluginManager().isPluginEnabled("SG-Guild");
        try {
            Plugin res = plugin.getServer().getPluginManager().getPlugin("Residence");
            if (res != null && res.isEnabled()) {
                ClassLoader cl = res.getClass().getClassLoader();
                String base = "com.bekvon.bukkit.residence.";
                Class<?> flags = Class.forName(base + "containers.Flags", true, cl);
                Class<?> claimed = Class.forName(base + "protection.ClaimedResidence", true, cl);
                byLoc = Class.forName(base + "api.ResidenceInterface", true, cl).getMethod("getByLoc", Location.class);
                owner = claimed.getMethod("isOwner", UUID.class);
                perms = claimed.getMethod("getPermissions");
                has = Class.forName(base + "protection.ResidencePermissions", true, cl).getMethod("playerHas", Player.class, flags, boolean.class);
                flag = flags.getMethod("getFlag", String.class).invoke(null, "container");
                manager = Class.forName(base + "api.ResidenceApi", true, cl).getMethod("getResidenceManager").invoke(null);
            }
            Plugin plots = plugin.getServer().getPluginManager().getPlugin("PlotSquared");
            if (plots != null && plots.isEnabled()) {
                ClassLoader cl = plots.getClass().getClassLoader();
                Class<?> loc = Class.forName("com.plotsquared.core.location.Location", true, cl);
                plotAt = loc.getMethod("at", String.class, int.class, int.class, int.class);
                area = loc.getMethod("getPlotArea");
                ownedPlot = loc.getMethod("getOwnedPlot");
                added = Class.forName("com.plotsquared.core.plot.Plot", true, cl).getMethod("isAdded", UUID.class);
            }
        } catch (ReflectiveOperationException | LinkageError e) {
            plugin.getLogger().log(Level.WARNING, "接不上领地或地皮插件，领地里的盔甲架没人看着", e);
        }
    }

    boolean canUse(Player p, Location l) {
        if (p.hasPermission("sg.zhuangxiu.admin")) {
            return true;
        }
        try {
            if (islands && !IslandHook.canUse(p, l) || guilds && !GuildHook.canUse(p, l)) {
                return false;
            }
            if (manager != null) {
                Object r = byLoc.invoke(manager, l);
                if (r != null) {
                    return Boolean.TRUE.equals(owner.invoke(r, p.getUniqueId()))
                            || flag != null && Boolean.TRUE.equals(has.invoke(perms.invoke(r), p, flag, false));
                }
            }
            if (added != null) {
                Object at = plotAt.invoke(null, l.getWorld().getName(), l.getBlockX(), l.getBlockY(), l.getBlockZ());
                if (area.invoke(at) != null) {
                    Object plot = ownedPlot.invoke(at);
                    return plot != null && Boolean.TRUE.equals(added.invoke(plot, p.getUniqueId()));
                }
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            if (!warned) {
                warned = true;
                plugin.getLogger().log(Level.WARNING, "查领地出错，这次按不能动处理（之后同样的错不再提示）", e);
            }
            return false;
        }
    }
}
