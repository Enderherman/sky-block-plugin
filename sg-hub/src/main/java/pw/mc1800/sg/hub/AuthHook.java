package pw.mc1800.sg.hub;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;

/** 用反射问 AuthMe 玩家是否已登录，不在编译时依赖 AuthMe。没装 AuthMe 时一律当作已登录。 */
final class AuthHook {

    private static Object api;
    private static Method isAuthenticated;
    private static boolean tried;

    private AuthHook() {
    }

    static boolean loggedIn(Player p) {
        if (!tried) {
            tried = true;
            if (Bukkit.getPluginManager().isPluginEnabled("AuthMe")) {
                try {
                    Class<?> c = Class.forName("fr.xephi.authme.api.v3.AuthMeApi");
                    api = c.getMethod("getInstance").invoke(null);
                    isAuthenticated = c.getMethod("isAuthenticated", Player.class);
                } catch (ReflectiveOperationException | LinkageError e) {
                    api = null;
                }
            }
        }
        if (api == null) {
            return true;
        }
        try {
            return (Boolean) isAuthenticated.invoke(api, p);
        } catch (ReflectiveOperationException e) {
            return true;
        }
    }
}
