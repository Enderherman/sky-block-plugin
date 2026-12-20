package pw.mc1800.sg.carry;

import java.lang.reflect.Method;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * 1.2.0：Residence 领地检查（全部用反射，Residence 没装也不会报错）。
 *
 * 规则（residence-worlds 里的世界）：
 *  - 位置在某块领地里（含子区域，取 Residence 自己认的那一块）：
 *      领地主人可以；否则看玩家在这块领地有没有 residence-flag 标记（默认 animalkilling）。
 *      /res padd 给的 trusted 组里就有 animalkilling，所以被 padd 的人可以；外人默认没有。
 *  - 位置不在任何领地里（野外）：residence-wild 为 true 就可以，false 就不行。
 *  - Residence 没装、没启用或接口对不上：一律不行（宁可不让抱，也不放开）。
 */
final class ResidenceHook {
    private static boolean ready;
    private static Object manager;      // ResidenceInterface
    private static Method getByLoc;     // ResidenceInterface#getByLoc(Location)
    private static Method isOwner;      // ClaimedResidence#isOwner(UUID)
    private static Method getPerms;     // ClaimedResidence#getPermissions()
    private static Method playerHas;    // ResidencePermissions#playerHas(Player, Flags, boolean)
    private static Object flag;         // Flags 枚举值
    private static String flagName;
    private static boolean warned;

    private ResidenceHook() {}

    static void init(CarryPlugin plugin) {
        ready = false;
        warned = false;
        CarrySettings s = plugin.settings();
        if (s.residenceWorlds().isEmpty()) {
            return;
        }
        Plugin res = Bukkit.getPluginManager().getPlugin("Residence");
        if (res == null || !res.isEnabled()) {
            plugin.getLogger().warning("没找到 Residence，领地世界 " + s.residenceWorlds() + " 里一律不能抱、放生物！");
            return;
        }
        try {
            ClassLoader cl = res.getClass().getClassLoader();
            Class<?> api = Class.forName("com.bekvon.bukkit.residence.api.ResidenceApi", true, cl);
            Class<?> iface = Class.forName("com.bekvon.bukkit.residence.api.ResidenceInterface", true, cl);
            Class<?> claimed = Class.forName("com.bekvon.bukkit.residence.protection.ClaimedResidence", true, cl);
            Class<?> perms = Class.forName("com.bekvon.bukkit.residence.protection.ResidencePermissions", true, cl);
            Class<?> flags = Class.forName("com.bekvon.bukkit.residence.containers.Flags", true, cl);

            manager = api.getMethod("getResidenceManager").invoke(null);
            getByLoc = iface.getMethod("getByLoc", Location.class);
            isOwner = claimed.getMethod("isOwner", UUID.class);
            getPerms = claimed.getMethod("getPermissions");
            playerHas = perms.getMethod("playerHas", Player.class, flags, boolean.class);

            flagName = s.residenceFlag();
            flag = flags.getMethod("getFlag", String.class).invoke(null, flagName);
            if (flag == null) {
                plugin.getLogger().warning("Residence 里没有标记 " + flagName + "，领地世界里一律不能抱、放生物！请检查 residence-flag");
                return;
            }
            if (manager == null) {
                plugin.getLogger().warning("Residence 还没准备好（getResidenceManager 返回空），领地世界里暂时不能抱、放生物");
                return;
            }
            ready = true;
            plugin.getLogger().info("已接入 Residence：领地世界 " + s.residenceWorlds()
                    + " 按领地主人和标记 " + flagName + " 检查，野外" + (s.residenceWild() ? "可以" : "不能") + "抱");
        } catch (ReflectiveOperationException | LinkageError e) {
            plugin.getLogger().warning("接入 Residence 失败，领地世界里一律不能抱、放生物：" + e);
        }
    }

    /** 玩家能不能在 loc 这个位置抱起或放下生物。 */
    static boolean canCarry(CarryPlugin plugin, Player player, Location loc) {
        if (!ready) {
            return false;
        }
        try {
            Object area = getByLoc.invoke(manager, loc);
            if (area == null) {
                return plugin.settings().residenceWild();
            }
            if (Boolean.TRUE.equals(isOwner.invoke(area, player.getUniqueId()))) {
                return true;
            }
            Object p = getPerms.invoke(area);
            return p != null && Boolean.TRUE.equals(playerHas.invoke(p, player, flag, false));
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            if (!warned) {
                warned = true;
                plugin.getLogger().warning("查 Residence 领地出错（之后同样的错不再提示），这次按不能抱处理：" + e);
            }
            return false;
        }
    }
}
