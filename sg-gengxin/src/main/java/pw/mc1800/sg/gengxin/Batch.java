package pw.mc1800.sg.gengxin;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** 一批更新，对应 updates 里一个文件。live 是它对玩家生效的时间。 */
record Batch(String id, long live, List<Entry> entries) {

    static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    LocalDate date() {
        return Instant.ofEpochMilli(live).atZone(ZONE).toLocalDate();
    }

    static String time(long millis) {
        return TIME.format(Instant.ofEpochMilli(millis).atZone(ZONE));
    }

    /** 没写 time 时用 firstSeen。写错了抛异常，由调用的人跳过这个文件。 */
    static Batch parse(String id, String yaml, long firstSeen) throws InvalidConfigurationException {
        YamlConfiguration y = new YamlConfiguration();
        y.loadFromString(yaml);
        long live = firstSeen;
        if (y.contains("time")) {
            try {
                live = LocalDateTime.parse(String.valueOf(y.get("time")), TIME).atZone(ZONE).toInstant().toEpochMilli();
            } catch (DateTimeParseException e) {
                throw new InvalidConfigurationException("time 要写成 '2026-12-25 16:18'，带引号");
            }
        }
        List<Entry> list = new ArrayList<>();
        for (Map<?, ?> m : y.getMapList("items")) {
            String name = str(m, "name");
            String text = str(m, "text");
            if (name.isEmpty() || text.isEmpty()) {
                throw new InvalidConfigurationException("第 " + (list.size() + 1) + " 条缺 name 或 text");
            }
            String cmd = str(m, "cmd");
            if (!cmd.isEmpty() && !cmd.startsWith("/")) {
                cmd = "/" + cmd;
            }
            list.add(new Entry(name, text, str(m, "short"), cmd, Boolean.TRUE.equals(m.get("top"))));
        }
        if (list.isEmpty()) {
            throw new InvalidConfigurationException("没有 items");
        }
        return new Batch(id, live, List.copyOf(list));
    }

    private static String str(Map<?, ?> m, String key) {
        return Objects.toString(m.get(key), "").strip();
    }

    /** since 之后上线的、现在已经生效的全部条目：重点在前，同样重要的新的在前。 */
    static List<Entry> missed(List<Batch> all, long since, long now) {
        List<Batch> fresh = all.stream().filter(b -> b.live > since && b.live <= now)
                .sorted(Comparator.comparingLong(Batch::live).reversed()).toList();
        List<Entry> out = new ArrayList<>();
        fresh.forEach(b -> b.entries.stream().filter(Entry::top).forEach(out::add));
        fresh.forEach(b -> b.entries.stream().filter(e -> !e.top()).forEach(out::add));
        return out;
    }
}
