package pw.mc1800.sg.yu;

import org.bukkit.configuration.file.YamlConfiguration;

import java.util.Collection;
import java.util.UUID;

/** 图鉴存档：每人每种鱼钓过几条、最大多长、哪种水域领过奖。 */
final class Codex {

    private final YamlConfiguration y;

    Codex(YamlConfiguration y) {
        this.y = y;
    }

    private static String at(UUID p, String fish) {
        return "players." + p + ".fish." + fish + ".";
    }

    int count(UUID p, String fish) {
        return y.getInt(at(p, fish) + "n");
    }

    double best(UUID p, String fish) {
        return y.getDouble(at(p, fish) + "max");
    }

    /** 记一条。返回 0 没破纪录，1 破了自己的纪录，2 第一次钓到。 */
    int add(UUID p, String name, String fish, double cm) {
        int n = count(p, fish);
        double old = best(p, fish);
        y.set("players." + p + ".name", name);
        y.set(at(p, fish) + "n", n + 1);
        if (cm > old) {
            y.set(at(p, fish) + "max", cm);
        }
        if (cm > y.getDouble("record." + fish + ".max")) { // 全服纪录，留给码头的鱼王榜
            y.set("record." + fish + ".max", cm);
            y.set("record." + fish + ".name", name);
        }
        return n == 0 ? 2 : cm > old ? 1 : 0;
    }

    double record(String fish) {
        return y.getDouble("record." + fish + ".max");
    }

    String recordName(String fish) {
        return y.getString("record." + fish + ".name", "");
    }

    long have(UUID p, Collection<Fish> all) {
        return all.stream().filter(f -> count(p, f.id()) > 0).count();
    }

    /** 奖只发一次：没领过就记上并返回 true。 */
    boolean claim(UUID p, String what) {
        String k = "players." + p + ".claimed." + what;
        if (y.getBoolean(k)) {
            return false;
        }
        y.set(k, true);
        return true;
    }

    boolean claimed(UUID p, String what) {
        return y.getBoolean("players." + p + ".claimed." + what);
    }

    /** 今天已经从溶洞钓到几颗宝石；take 加一。 */
    int gems(UUID p, String day) {
        return day.equals(y.getString("players." + p + ".gem.day")) ? y.getInt("players." + p + ".gem.n") : 0;
    }

    void takeGem(UUID p, String day) {
        int n = gems(p, day) + 1;
        y.set("players." + p + ".gem.day", day);
        y.set("players." + p + ".gem.n", n);
    }
}
