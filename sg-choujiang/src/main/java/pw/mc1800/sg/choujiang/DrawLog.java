package pw.mc1800.sg.choujiang;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

/** 抽奖记录，一天一个文件，留满天数就删。 */
final class DrawLog {

    static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(ZONE);

    record Line(String time, String prize, String paid) {
    }

    private final Path dir;
    private final int days;
    private final Logger log;

    DrawLog(File dir, int days, Logger log) {
        this.dir = dir.toPath();
        this.days = days;
        this.log = log;
    }

    void add(UUID id, String name, String prize, String paid) {
        try {
            Files.createDirectories(dir);
            Files.writeString(dir.resolve(LocalDate.now(ZONE) + ".log"),
                    String.join("\t", TIME.format(Instant.now()), id.toString(), name, prize, paid) + "\n",
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            log.log(Level.WARNING, "抽奖记录没写进去：" + name + " " + prize, e);
        }
    }

    /** 这个人的记录，新的在前。 */
    List<Line> of(UUID id, int max) {
        List<Line> out = new ArrayList<>();
        for (Path f : files().reversed()) {
            try {
                for (String s : Files.readAllLines(f).reversed()) {
                    String[] a = s.split("\t");
                    if (a.length == 5 && a[1].equals(id.toString())) {
                        out.add(new Line(a[0], a[3], a[4]));
                        if (out.size() >= max) {
                            return out;
                        }
                    }
                }
            } catch (IOException e) {
                log.log(Level.WARNING, "读不了抽奖记录 " + f.getFileName(), e);
            }
        }
        return out;
    }

    void clean() {
        String oldest = LocalDate.now(ZONE).minusDays(days) + ".log";
        for (Path f : files()) {
            if (f.getFileName().toString().compareTo(oldest) < 0) {
                try {
                    Files.delete(f);
                } catch (IOException e) {
                    log.log(Level.WARNING, "删不掉旧的抽奖记录 " + f.getFileName(), e);
                }
            }
        }
    }

    private List<Path> files() {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(f -> f.getFileName().toString().matches("\\d{4}-\\d\\d-\\d\\d\\.log")).sorted().toList();
        } catch (IOException e) {
            log.log(Level.WARNING, "读不了抽奖记录", e);
            return List.of();
        }
    }
}
