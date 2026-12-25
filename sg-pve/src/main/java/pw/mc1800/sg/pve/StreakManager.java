package pw.mc1800.sg.pve;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A 连杀：两次击杀间隔不超过 timeout 秒就累加，换层换房间不断；倒下、出塔（离开刷怪世界）、下线、超时归零。 */
final class StreakManager implements Listener {

    record Tier(int min, double lootChance) {
    }

    private final PvePlugin plugin;
    private final Map<UUID, Integer> count = new HashMap<>();
    private final Map<UUID, Long> last = new HashMap<>();
    /** 今日最高：UUID → (名字, 最高) */
    private final Map<UUID, Object[]> bestToday = new HashMap<>();
    private String bestDate = "";
    private boolean enabled;
    private long timeoutMs;
    private final List<Tier> tiers = new ArrayList<>();
    private int broadcastEvery;

    StreakManager(PvePlugin plugin) {
        this.plugin = plugin;
    }

    void load() {
        var c = plugin.getConfig();
        enabled = c.getBoolean("streak.enabled", true);
        timeoutMs = c.getLong("streak.timeout-seconds", 60) * 1000L;
        broadcastEvery = c.getInt("streak.broadcast-every", 50);
        tiers.clear();
        for (Map<?, ?> m : c.getMapList("streak.tiers")) {
            tiers.add(new Tier(((Number) m.get("min")).intValue(), ((Number) m.get("loot-chance")).doubleValue()));
        }
        tiers.sort((a, b) -> b.min() - a.min());
        // 读今日最高
        bestToday.clear();
        bestDate = today();
        ConfigurationSection s = plugin.data().getConfigurationSection("streak." + bestDate);
        if (s != null) {
            for (String k : s.getKeys(false)) {
                bestToday.put(UUID.fromString(k), new Object[]{s.getString(k + ".name"), s.getInt(k + ".best")});
            }
        }
    }

    void save() {
        plugin.data().set("streak", null);
        for (var en : bestToday.entrySet()) {
            plugin.data().set("streak." + bestDate + "." + en.getKey() + ".name", en.getValue()[0]);
            plugin.data().set("streak." + bestDate + "." + en.getKey() + ".best", en.getValue()[1]);
        }
    }

    /** 悬赏板上连杀任务的说明，秒数跟着配置走。 */
    List<String> rules() {
        return List.of("&7" + timeoutMs / 1000 + " 秒内杀下一只就接着算，换层、换房间不断", "&7出塔、倒下、下线会断");
    }

    private String today() {
        return LocalDate.now(plugin.zone()).toString();
    }

    boolean enabled() {
        return enabled;
    }

    /** 记一次击杀，返回新的连杀数。 */
    int onKill(Player p) {
        if (!enabled) {
            return 0;
        }
        long now = System.currentTimeMillis();
        Long l = last.get(p.getUniqueId());
        int n = (l != null && now - l <= timeoutMs) ? count.getOrDefault(p.getUniqueId(), 0) + 1 : 1;
        count.put(p.getUniqueId(), n);
        last.put(p.getUniqueId(), now);
        if (!today().equals(bestDate)) {
            bestToday.clear();
            bestDate = today();
        }
        Object[] b = bestToday.get(p.getUniqueId());
        if (b == null || (int) b[1] < n) {
            bestToday.put(p.getUniqueId(), new Object[]{p.getName(), n});
        }
        if (broadcastEvery > 0 && n % broadcastEvery == 0) {
            plugin.broadcast(plugin.getConfig().getString("streak.broadcast", "{player} {n}")
                    .replace("{player}", p.getName()).replace("{n}", String.valueOf(n)));
        }
        plugin.bounty.onStreak(p, n);
        return n;
    }

    int current(Player p) {
        return count.getOrDefault(p.getUniqueId(), 0);
    }

    double lootChance(int n) {
        for (Tier t : tiers) {
            if (n >= t.min()) {
                return t.lootChance();
            }
        }
        return 0;
    }

    String actionbar(int n, String extra) {
        double ch = lootChance(n);
        String bonus = ch > 0 ? " &6掉率 +" + Math.round(ch * 100) + "%" : "";
        return plugin.getConfig().getString("streak.actionbar", "&c连杀 ×{n}{bonus}")
                .replace("{n}", String.valueOf(n)).replace("{bonus}", bonus + extra);
    }

    void tick() {
        long now = System.currentTimeMillis();
        last.entrySet().removeIf(en -> {
            if (now - en.getValue() > timeoutMs) {
                Integer n = count.remove(en.getKey());
                Player p = Bukkit.getPlayer(en.getKey());
                if (p != null && n != null && n >= 10) {
                    p.sendActionBar(PvePlugin.c("&7连杀中断（这次 ×" + n + "）"));
                }
                return true;
            }
            long left = (timeoutMs - (now - en.getValue())) / 1000 + 1;
            int n = count.getOrDefault(en.getKey(), 0);
            if (left <= 10 && timeoutMs > 20_000L && n >= 10) {
                Player p = Bukkit.getPlayer(en.getKey());
                if (p != null) {
                    p.sendActionBar(PvePlugin.c("&e连杀 ×" + n + "，再过 " + left + " 秒就断"));
                }
            }
            return false;
        });
    }

    private void reset(UUID id) {
        count.remove(id);
        last.remove(id);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        reset(e.getEntity().getUniqueId());
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        reset(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        reset(e.getPlayer().getUniqueId());
    }

    List<Object[]> top(int limit) {
        if (!today().equals(bestDate)) {
            bestToday.clear();
            bestDate = today();
        }
        List<Object[]> l = new ArrayList<>(bestToday.values());
        l.sort((a, b) -> (int) b[1] - (int) a[1]);
        return l.subList(0, Math.min(limit, l.size()));
    }

    void showTop(CommandSender s) {
        List<Object[]> t = top(10);
        plugin.msg(s, "&e今日最高连杀榜：");
        if (t.isEmpty()) {
            s.sendMessage(PvePlugin.c("&7  还没有人上榜"));
        }
        for (int i = 0; i < t.size(); i++) {
            s.sendMessage(PvePlugin.c("&6  " + (i + 1) + ". &f" + t.get(i)[0] + " &c×" + t.get(i)[1]));
        }
    }
}
