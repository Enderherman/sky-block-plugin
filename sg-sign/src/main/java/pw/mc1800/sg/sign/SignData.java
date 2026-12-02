package pw.mc1800.sg.sign;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/** 签到记录，存 data.yml。只在主线程读写内存，写文件在异步线程。 */
final class SignData {

    /** last：最后签到日期；streak：截至 last 的连续天数；best：最长连续；total：累计天数。 */
    record Rec(LocalDate last, int streak, int best, int total, String name) {
        static final Rec EMPTY = new Rec(null, 0, 0, 0, "");

        boolean signedOn(LocalDate day) {
            return last != null && last.equals(day);
        }

        /** 今天的“当前连续天数”：今天或昨天签过就是 streak，否则已断签 = 0。 */
        int currentStreak(LocalDate today) {
            if (last == null) {
                return 0;
            }
            return last.equals(today) || last.equals(today.minusDays(1)) ? streak : 0;
        }

        /** 今天签到的话会是连续第几天。 */
        int nextStreak(LocalDate today) {
            return last != null && last.equals(today.minusDays(1)) ? streak + 1 : 1;
        }
    }

    private final Path file;
    private final Logger log;
    private final Map<UUID, Rec> map = new HashMap<>();
    private final Object ioLock = new Object();
    /** 每个 IP 今天已领奖的账号数（只留当天）。 */
    private LocalDate ipDay;
    private final Map<String, Integer> ipCounts = new HashMap<>();

    SignData(Path file, Logger log) {
        this.file = file;
        this.log = log;
    }

    void load() {
        map.clear();
        if (!Files.exists(file)) {
            return;
        }
        YamlConfiguration y = new YamlConfiguration();
        try {
            y.loadFromString(Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException | InvalidConfigurationException e) {
            throw new IllegalStateException("读取 data.yml 失败，为防止覆盖数据插件不启用：" + e.getMessage(), e);
        }
        String ipd = y.getString("ip.day", "");
        if (!ipd.isEmpty()) {
            try {
                ipDay = LocalDate.parse(ipd);
                ConfigurationSection ic = y.getConfigurationSection("ip.counts");
                if (ic != null) {
                    for (String k : ic.getKeys(false)) {
                        ipCounts.put(k, ic.getInt(k));
                    }
                }
            } catch (RuntimeException ignored) {
                ipDay = null;
            }
        }
        ConfigurationSection p = y.getConfigurationSection("players");
        if (p == null) {
            return;
        }
        for (String k : p.getKeys(false)) {
            try {
                UUID id = UUID.fromString(k);
                ConfigurationSection c = p.getConfigurationSection(k);
                if (c == null) {
                    continue;
                }
                String last = c.getString("last");
                map.put(id, new Rec(last == null || last.isEmpty() ? null : LocalDate.parse(last),
                        c.getInt("streak"), c.getInt("best"), c.getInt("total"), c.getString("name", "")));
            } catch (RuntimeException e) {
                log.warning("data.yml 里跳过一条坏记录：" + k);
            }
        }
    }

    int size() {
        return map.size();
    }

    Rec get(UUID id) {
        return map.getOrDefault(id, Rec.EMPTY);
    }

    void put(UUID id, Rec r) {
        map.put(id, r);
    }

    UUID findByName(String name) {
        for (Map.Entry<UUID, Rec> e : map.entrySet()) {
            if (name.equalsIgnoreCase(e.getValue().name())) {
                return e.getKey();
            }
        }
        return null;
    }

    private static String ipKey(String ip) {
        return ip.replace('.', '_').replace(':', '_');
    }

    int ipCount(LocalDate day, String ip) {
        return day.equals(ipDay) ? ipCounts.getOrDefault(ipKey(ip), 0) : 0;
    }

    void ipAdd(LocalDate day, String ip) {
        if (!day.equals(ipDay)) {
            ipDay = day;
            ipCounts.clear();
        }
        ipCounts.merge(ipKey(ip), 1, Integer::sum);
    }

    /** 主线程生成快照文本。 */
    String snapshot() {
        YamlConfiguration y = new YamlConfiguration();
        map.forEach((id, r) -> {
            String base = "players." + id;
            y.set(base + ".name", r.name());
            y.set(base + ".last", r.last() == null ? "" : r.last().toString());
            y.set(base + ".streak", r.streak());
            y.set(base + ".best", r.best());
            y.set(base + ".total", r.total());
        });
        if (ipDay != null) {
            y.set("ip.day", ipDay.toString());
            // IP 里的点在 YAML 路径里有特殊含义，键已换成下划线
            ipCounts.forEach((k, n) -> y.set("ip.counts." + k, n));
        }
        return y.saveToString();
    }

    /** 写文件（先写临时文件再替换）。可在任意线程调用。 */
    void write(String text) {
        synchronized (ioLock) {
            try {
                Files.createDirectories(file.getParent());
                Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
                Files.writeString(tmp, text, StandardCharsets.UTF_8);
                try {
                    Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (IOException e) {
                    Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException e) {
                log.log(Level.SEVERE, "保存 data.yml 失败", e);
            }
        }
    }
}
