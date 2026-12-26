package pw.mc1800.sg.choujiang;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import pw.mc1800.sg.yaml.SafeYaml;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/** 存档 state.yml：开没开、每人的券、保底次数、拿到的外观、还没领走的奖品。每次改完马上写盘。 */
final class Book {

    private final File file;
    private final Logger log;
    private final YamlConfiguration y;

    Book(File file, Logger log) {
        this.file = file;
        this.log = log;
        y = SafeYaml.load(file, log);
    }

    /** 打开的时刻，0 是还没开。 */
    long opened() {
        return y.getLong("opened");
    }

    void opened(long at) {
        y.set("opened", at);
    }

    boolean paused() {
        return y.getBoolean("paused");
    }

    void paused(boolean on) {
        y.set("paused", on ? true : null);
    }

    int tickets(UUID id) {
        return y.getInt(at(id, "tickets"));
    }

    void addTickets(UUID id, int n) {
        y.set(at(id, "tickets"), Math.max(0, tickets(id) + n));
    }

    int since(UUID id) {
        return y.getInt(at(id, "since"));
    }

    void since(UUID id, int n) {
        y.set(at(id, "since"), n);
    }

    String week(UUID id) {
        return y.getString(at(id, "week"), "");
    }

    void week(UUID id, String week) {
        y.set(at(id, "week"), week);
    }

    boolean has(UUID id, String prize) {
        return y.getStringList(at(id, "own")).contains(prize);
    }

    void own(UUID id, String prize) {
        add(at(id, "own"), prize);
    }

    /** 抽到了但还没拿到手的（背包满了）。 */
    List<String> waiting(UUID id) {
        return y.getStringList(at(id, "waiting"));
    }

    void wait(UUID id, String prize) {
        add(at(id, "waiting"), prize);
    }

    void waiting(UUID id, List<String> left) {
        y.set(at(id, "waiting"), left.isEmpty() ? null : left);
    }

    /** 所有有存档的人。 */
    List<UUID> players() {
        ConfigurationSection s = y.getConfigurationSection("players");
        return s == null ? List.of() : s.getKeys(false).stream().map(UUID::fromString).toList();
    }

    /** 补发了外观但人不在，等他进服告诉他。 */
    List<String> news(UUID id) {
        return y.getStringList(at(id, "news"));
    }

    void news(UUID id, List<String> prizes) {
        y.set(at(id, "news"), prizes.isEmpty() ? null : prizes);
    }

    String trail(UUID id) {
        return y.getString(at(id, "trail"), "");
    }

    void trail(UUID id, String prize) {
        y.set(at(id, "trail"), prize);
    }

    boolean fireworkOff(UUID id) {
        return y.getBoolean(at(id, "firework-off"));
    }

    void fireworkOff(UUID id, boolean off) {
        y.set(at(id, "firework-off"), off ? true : null);
    }

    /** 写不进去返回 false，调用的人别继续发东西。 */
    boolean save() {
        try {
            SafeYaml.save(y, file);
            return true;
        } catch (IOException e) {
            log.log(Level.SEVERE, "抽奖存档写不进去", e);
            return false;
        }
    }

    private void add(String path, String v) {
        List<String> l = new ArrayList<>(y.getStringList(path));
        l.add(v);
        y.set(path, l);
    }

    private static String at(UUID id, String key) {
        return "players." + id + "." + key;
    }
}
