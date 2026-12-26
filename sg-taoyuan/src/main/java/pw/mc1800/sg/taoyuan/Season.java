package pw.mc1800.sg.taoyuan;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 每月主题：config 的 months 里写了哪个月（2027-01 这样），那个月就有主题订单和限定称号；写了 harvest 的月份再比谁种得多。 */
final class Season {

    static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final TaoyuanPlugin plugin;
    private final YamlConfiguration state;

    Season(TaoyuanPlugin plugin, YamlConfiguration state) {
        this.plugin = plugin;
        this.state = state;
    }

    private static String month() {
        return YearMonth.now(ZONE).toString();
    }

    ConfigurationSection now() {
        return plugin.getConfig().getConfigurationSection("months." + month());
    }

    /** 今天的主题订单，没有主题或厨房没开返回 null。 */
    Orders.Order order(LocalDate day, List<Drink> drinks) {
        ConfigurationSection c = now();
        if (c == null) {
            return null;
        }
        List<Dish> ds = c.getStringList("dishes").stream().map(plugin.dishes()::get).filter(java.util.Objects::nonNull).toList();
        return ds.isEmpty() ? null : Orders.theme(day, ds, drinks, c.getBoolean("feast"));
    }

    int count(Player p) {
        return state.getInt("season." + month() + ".orders." + p.getUniqueId());
    }

    /** 交了一张主题订单。 */
    void delivered(Player p) {
        ConfigurationSection c = now();
        if (c == null) {
            return;
        }
        int n = count(p) + 1;
        state.set("season." + month() + ".orders." + p.getUniqueId(), n);
        plugin.saveNow();
        int goal = c.getInt("goal", 12);
        if (n < goal) {
            p.sendMessage(Text.c("&d[" + c.getString("name") + "] &f主题订单 &e" + n + "&7/" + goal + "&f，交满得限定称号 " + c.getString("title-name", "") + "&f。"));
        } else if (n == goal) {
            c.getStringList("goal-commands").forEach(cmd -> plugin.reward(p.getUniqueId(), cmd));
            p.sendMessage(Text.c("&d[" + c.getString("name") + "] &f主题订单交满 " + goal + " 张，限定称号 " + c.getString("title-name", "") + " &f归你了！"));
        }
    }

    // ---------- 比谁种得多 ----------

    /** 亲手收了一棵成熟的庄稼。每天有上限，挂着收没有好处。 */
    void harvested(Player p) {
        ConfigurationSection c = now();
        if (c == null || !c.getBoolean("harvest")) {
            return;
        }
        String at = "season." + month() + ".";
        String day = LocalDate.now(ZONE).toString();
        if (!day.equals(state.getString(at + "day"))) {
            state.set(at + "day", day);
            state.set(at + "today", null);
        }
        int today = state.getInt(at + "today." + p.getUniqueId()) + 1;
        if (today > c.getInt("harvest-daily", 1500)) {
            return;
        }
        state.set(at + "today." + p.getUniqueId(), today);
        state.set(at + "harvest." + p.getUniqueId(), state.getInt(at + "harvest." + p.getUniqueId()) + 1);
        plugin.dirty();
        if (today == c.getInt("harvest-daily", 1500)) {
            p.sendMessage(Text.c("&d[" + c.getString("name") + "] &f今天的收成记满了，明天再来。"));
        }
    }

    List<Map.Entry<String, Integer>> rank(String month) {
        ConfigurationSection s = state.getConfigurationSection("season." + month + ".harvest");
        return s == null ? List.of() : s.getKeys(false).stream().map(k -> Map.entry(k, s.getInt(k)))
                .sorted(Comparator.comparingInt((Map.Entry<String, Integer> e) -> e.getValue()).reversed()).limit(3).toList();
    }

    static String name(String uuid) {
        OfflinePlayer o = Bukkit.getOfflinePlayer(UUID.fromString(uuid));
        return o.getName() == null ? "?" : o.getName();
    }

    /** 每分钟看一次：换月了就给上个月发奖，再宣布这个月的主题。 */
    void check() {
        if (!plugin.kitchen().open()) {
            return;
        }
        String last = state.getString("season.current", "");
        String month = month();
        if (last.equals(month)) {
            return;
        }
        state.set("season.current", month);
        ConfigurationSection old = plugin.getConfig().getConfigurationSection("months." + last);
        if (!last.isEmpty() && old != null && old.getBoolean("harvest")) {
            List<Map.Entry<String, Integer>> top = rank(last);
            for (int i = 0; i < top.size(); i++) {
                UUID id = UUID.fromString(top.get(i).getKey());
                old.getStringList("harvest-rewards." + (i + 1)).forEach(cmd -> plugin.reward(id, cmd));
                Bukkit.broadcast(Text.c("&d[" + old.getString("name") + "] &f收成第 " + (i + 1) + " 名：&e" + name(top.get(i).getKey()) + " &7" + Text.num(top.get(i).getValue()) + " 棵"));
            }
        }
        plugin.saveNow();
        ConfigurationSection c = now();
        if (c != null) {
            c.getStringList("say").forEach(s -> Bukkit.broadcast(Text.c(s)));
        }
    }

    List<String> lines(Player p) {
        ConfigurationSection c = now();
        if (c == null) {
            return List.of();
        }
        List<String> out = new java.util.ArrayList<>(c.getStringList("text"));
        int goal = c.getInt("goal", 12);
        out.add("&f主题订单：&e" + Math.min(count(p), goal) + "&7/" + goal + "&f，交满得称号 " + c.getString("title-name", ""));
        if (c.getBoolean("harvest")) {
            out.add("&f你这个月收了 &e" + Text.num(state.getInt("season." + month() + ".harvest." + p.getUniqueId())) + " &f棵");
            int i = 1;
            for (var e : rank(month())) {
                out.add("&7第 " + i++ + " 名 &e" + name(e.getKey()) + " &7" + Text.num(e.getValue()) + " 棵");
            }
        }
        return out;
    }
}
