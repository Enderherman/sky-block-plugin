package pw.mc1800.sg.abyss;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;

/** data.yml：最高层、今天最高层、没发完的奖励、进塔前的位置（崩服后送回去用）。 */
final class Store {

    private final AbyssPlugin plugin;
    private final File file;
    private final YamlConfiguration y;

    Store(AbyssPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "data.yml");
        this.y = YamlConfiguration.loadConfiguration(file);
    }

    private static String k(UUID id, String key) {
        return "players." + id + "." + key;
    }

    private String today() {
        return LocalDate.from(LocalDateTime.now(ZoneId.of("Asia/Shanghai"))
                .minusHours(plugin.getConfig().getInt("rewards.day-start-hour", 4))).toString();
    }

    int best(UUID id) {
        return y.getInt(k(id, "best"));
    }

    int runs(UUID id) {
        return y.getInt(k(id, "runs"));
    }

    int todayBest(UUID id) {
        return today().equals(y.getString(k(id, "day"))) ? y.getInt(k(id, "day-best")) : 0;
    }

    /** 记下打过的层。返回打之前的最高纪录。 */
    int record(Player p, int cleared) {
        UUID id = p.getUniqueId();
        int before = best(id);
        y.set(k(id, "name"), p.getName());
        y.set(k(id, "runs"), runs(id) + 1);
        y.set(k(id, "day-best"), Math.max(todayBest(id), cleared));
        y.set(k(id, "day"), today());
        if (cleared > before) {
            y.set(k(id, "best"), cleared);
            y.set(k(id, "best-at"), System.currentTimeMillis());
        }
        save();
        return before;
    }

    void addPending(UUID id, List<String> commands) {
        List<String> l = new ArrayList<>(y.getStringList(k(id, "pending")));
        l.addAll(commands);
        y.set(k(id, "pending"), l);
        save();
    }

    List<String> takePending(UUID id) {
        List<String> l = y.getStringList(k(id, "pending"));
        if (!l.isEmpty()) {
            y.set(k(id, "pending"), null);
            save();
        }
        return l;
    }

    void saveReturn(Player p, Location l, GameMode gm) {
        String b = "return." + p.getUniqueId();
        y.set(b + ".world", l.getWorld().getName());
        y.set(b + ".pos", List.of(l.getX(), l.getY(), l.getZ(), (double) l.getYaw(), (double) l.getPitch()));
        y.set(b + ".mode", gm.name());
        save();
    }

    boolean hasReturn(UUID id) {
        return y.contains("return." + id);
    }

    /** 进塔前的位置；世界没了就回主城出生点。 */
    Location returnTo(UUID id) {
        String b = "return." + id;
        World w = Bukkit.getWorld(y.getString(b + ".world", ""));
        List<Double> p = y.getDoubleList(b + ".pos");
        if (w == null || p.size() < 5) {
            return Bukkit.getWorlds().getFirst().getSpawnLocation();
        }
        return new Location(w, p.get(0), p.get(1), p.get(2), p.get(3).floatValue(), p.get(4).floatValue());
    }

    GameMode returnMode(UUID id) {
        try {
            return GameMode.valueOf(y.getString("return." + id + ".mode", "SURVIVAL"));
        } catch (IllegalArgumentException e) {
            return GameMode.SURVIVAL;
        }
    }

    void clearReturn(UUID id) {
        y.set("return." + id, null);
        save();
    }

    private void save() {
        try {
            y.save(file);
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "data.yml 保存失败", e);
        }
    }
}
