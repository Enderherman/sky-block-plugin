package pw.mc1800.sg.common.util;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

/** 服务端版本高于测试过的版本时只打警告，不拒绝加载（设计稿 1.1）。 */
public final class VersionCheck {

    private VersionCheck() {
    }

    public static void warnIfNewer(Plugin plugin, String testedApiVersion) {
        String running = Bukkit.getMinecraftVersion();
        if (compare(running, testedApiVersion) > 0 && !running.startsWith(testedApiVersion)) {
            plugin.getLogger().warning("当前服务端版本 " + running + " 高于测试过的 " + testedApiVersion
                    + "，大概率能用；如有问题请改 gradle.properties 的 paperVersion 后重新编译。");
        }
    }

    static int compare(String a, String b) {
        String[] x = a.split("[.\\-]");
        String[] y = b.split("[.\\-]");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? parse(x[i]) : 0;
            int q = i < y.length ? parse(y[i]) : 0;
            if (p != q) {
                return Integer.compare(p, q);
            }
        }
        return 0;
    }

    private static int parse(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
