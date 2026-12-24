package pw.mc1800.sg.abyss;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import pw.mc1800.sg.yaml.SafeYaml;

import java.io.File;
import java.io.IOException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

/** data.yml：纪录、深渊碎片和天赋、每周榜、没发完的奖励、进塔前的位置（崩服后送回去用）。 */
final class Store {

    private final AbyssPlugin plugin;
    private final File file;
    private final YamlConfiguration y;

    Store(AbyssPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "data.yml");
        this.y = SafeYaml.load(file, plugin.getLogger());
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

    // ---------- 碎片、天赋、图鉴 ----------

    int shards(UUID id) {
        return y.getInt(k(id, "shards"));
    }

    void addShards(UUID id, int n) {
        y.set(k(id, "shards"), shards(id) + n);
        save();
    }

    /** 够就扣掉并返回 true。 */
    private boolean spend(UUID id, int n) {
        if (shards(id) < n) {
            return false;
        }
        y.set(k(id, "shards"), shards(id) - n);
        return true;
    }

    /** 1.0 之前就有纪录的人，按最高层补一次碎片。返回补了多少。 */
    int backfill(UUID id, int amount) {
        if (best(id) <= 0 || y.contains(k(id, "shards"))) {
            return 0;
        }
        addShards(id, amount);
        return amount;
    }

    int talent(UUID id, Talent t) {
        return Math.clamp(y.getInt(k(id, "talents." + t.name())), 0, t.max);
    }

    Map<Talent, Integer> talents(UUID id) {
        Map<Talent, Integer> m = new EnumMap<>(Talent.class);
        for (Talent t : Talent.values()) {
            m.put(t, talent(id, t));
        }
        return m;
    }

    boolean upgrade(UUID id, Talent t) {
        int l = talent(id, t);
        if (l >= t.max || !spend(id, t.cost(l))) {
            return false;
        }
        y.set(k(id, "talents." + t.name()), l + 1);
        save();
        return true;
    }

    Set<Relic> unlocked(UUID id) {
        List<String> l = y.getStringList(k(id, "relics"));
        Set<Relic> s = EnumSet.noneOf(Relic.class);
        for (Relic r : Relic.values()) {
            if (r.cost == 0 || l.contains(r.name())) {
                s.add(r);
            }
        }
        return s;
    }

    boolean unlock(UUID id, Relic r) {
        if (unlocked(id).contains(r) || !spend(id, r.cost)) {
            return false;
        }
        List<String> l = new ArrayList<>(y.getStringList(k(id, "relics")));
        l.add(r.name());
        y.set(k(id, "relics"), l);
        save();
        return true;
    }

    /** 能选的最高侵蚀等级。 */
    int heat(UUID id) {
        return y.getInt(k(id, "heat"));
    }

    void raiseHeat(UUID id, int to) {
        if (to > heat(id)) {
            y.set(k(id, "heat"), to);
            save();
        }
    }

    // ---------- 每周：宝库限购和排行榜 ----------

    /** 这一周从哪个周一算起。 */
    String week() {
        return LocalDate.from(LocalDateTime.now(ZoneId.of("Asia/Shanghai"))
                        .minusHours(plugin.getConfig().getInt("rewards.day-start-hour", 4)))
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString();
    }

    int bought(UUID id, String item) {
        return week().equals(y.getString(k(id, "vault.week"))) ? y.getInt(k(id, "vault." + item)) : 0;
    }

    boolean buy(UUID id, String item, int price, int limit) {
        int n = bought(id, item);
        if (n >= limit || !spend(id, price)) {
            return false;
        }
        if (!week().equals(y.getString(k(id, "vault.week")))) {
            y.set(k(id, "vault"), null);
            y.set(k(id, "vault.week"), week());
        }
        y.set(k(id, "vault." + item), n + 1);
        save();
        return true;
    }

    /** 榜上的一条：单人是一个人，组队是一队。 */
    record Entry(String key, List<String> ids, List<String> names, int floor, int heat, long at) {
        String who() {
            return String.join("、", names);
        }
    }

    void rank(List<Player> team, int floor, int heat) {
        String b = "week." + (team.size() > 1 ? "team" : "solo");
        List<Player> l = new ArrayList<>(team);
        l.sort(java.util.Comparator.comparing(Player::getUniqueId));
        StringBuilder key = new StringBuilder();
        for (Player p : l) {
            key.append(key.isEmpty() ? "" : "_").append(p.getUniqueId());
        }
        String at = b + "." + key;
        int old = y.getInt(at + ".floor");
        if (floor < old || floor == old && heat <= y.getInt(at + ".heat")) {
            return;
        }
        y.set(at + ".floor", floor);
        y.set(at + ".heat", heat);
        y.set(at + ".at", System.currentTimeMillis());
        y.set(at + ".ids", l.stream().map(p -> p.getUniqueId().toString()).toList());
        y.set(at + ".names", l.stream().map(Player::getName).toList());
        save();
    }

    /** 层数高的在前，同层看侵蚀，再同看谁先到。组队榜每人只留最好的一队。 */
    List<Entry> board(String kind) {
        List<Entry> l = new ArrayList<>();
        ConfigurationSection s = y.getConfigurationSection("week." + kind);
        if (s != null) {
            for (String key : s.getKeys(false)) {
                ConfigurationSection c = s.getConfigurationSection(key);
                if (c != null) {
                    l.add(new Entry(key, c.getStringList("ids"), c.getStringList("names"), c.getInt("floor"), c.getInt("heat"), c.getLong("at")));
                }
            }
        }
        l.sort(java.util.Comparator.comparingInt((Entry e) -> -e.floor).thenComparingInt(e -> -e.heat).thenComparingLong(e -> e.at));
        Set<String> seen = new HashSet<>();
        l.removeIf(e -> {
            boolean dup = e.ids.stream().anyMatch(seen::contains);
            if (!dup) {
                seen.addAll(e.ids);
            }
            return dup;
        });
        return l;
    }

    List<String> lastWeek() {
        return y.getStringList("last-week");
    }

    /** 现在拿着周冠军称号的人，没有就是空。 */
    String titleHolder() {
        return y.getString("title-holder", "");
    }

    void titleHolder(String name) {
        y.set("title-holder", name);
        save();
    }

    /** 换周了返回 true：先结算 board()，再调 newWeek。第一次运行只记下周次。 */
    boolean weekOver() {
        String now = week();
        String was = y.getString("week.id");
        if (was == null) {
            y.set("week.id", now);
            save();
            return false;
        }
        return !was.equals(now);
    }

    void newWeek(List<String> last) {
        y.set("week", null);
        y.set("week.id", week());
        y.set("last-week", last);
        save();
    }

    /** 下次进服要告诉他的一句话。 */
    void note(UUID id, String text) {
        y.set(k(id, "note"), text);
        save();
    }

    String takeNote(UUID id) {
        String s = y.getString(k(id, "note"), "");
        if (!s.isEmpty()) {
            y.set(k(id, "note"), null);
            save();
        }
        return s;
    }

    /** 没发出去的金币（不在线的人的周榜奖励、关服时的结算），进服再发。 */
    void addGold(UUID id, long gold) {
        y.set(k(id, "gold"), y.getLong(k(id, "gold")) + gold);
        save();
    }

    long takeGold(UUID id) {
        long g = y.getLong(k(id, "gold"));
        if (g > 0) {
            y.set(k(id, "gold"), null);
            save();
        }
        return g;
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
            SafeYaml.save(y, file);
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "data.yml 保存失败", e);
        }
    }
}
