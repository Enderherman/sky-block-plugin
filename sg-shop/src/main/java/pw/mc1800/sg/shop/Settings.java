package pw.mc1800.sg.shop;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

/** config.yml 里除数据库外的设置。 */
final class Settings {

    ZoneId zone;
    List<Pricing.Tier> tiers;
    double recoverHours;
    double globalFactor;
    double remoteFee;
    double buyFee;
    List<String> freeWorlds;

    boolean dynamicEnabled;
    int dynamicStartAfterDays;
    double dynamicBaselineFactor;
    double dynamicMin;
    double dynamicMax;
    int statsMinutes;

    boolean anomalyEnabled;
    double anomalyRatio;
    double anomalyMinQuota;

    LocalDate openDate;

    boolean flyEnabled;
    double flyCostPerMinute;
    List<String> flyWorlds;

    boolean gateEnabled;
    double gateHours;
    List<String> gateCommands;
    List<String> sameIpCommands;
    boolean blockSpawnerEggs;

    static Settings load(FileConfiguration c, Logger log) {
        Settings s = new Settings();
        try {
            s.zone = ZoneId.of(c.getString("timezone", "Asia/Shanghai"));
        } catch (DateTimeException e) {
            log.warning("timezone 不认识，改用 Asia/Shanghai");
            s.zone = ZoneId.of("Asia/Shanghai");
        }
        s.tiers = new ArrayList<>();
        for (Map<?, ?> m : c.getMapList("recycle.decay-tiers")) {
            Object up = m.get("up-to");
            Object f = m.get("factor");
            double upTo = up == null || up.toString().toLowerCase(Locale.ROOT).startsWith("inf")
                    ? Double.POSITIVE_INFINITY : Double.parseDouble(up.toString());
            s.tiers.add(new Pricing.Tier(upTo, f == null ? 1.0 : Double.parseDouble(f.toString())));
        }
        if (s.tiers.isEmpty()) {
            s.tiers = List.of(new Pricing.Tier(1, 1.0), new Pricing.Tier(3, 0.6), new Pricing.Tier(8, 0.4),
                    new Pricing.Tier(Double.POSITIVE_INFINITY, 0.2));
        }
        s.recoverHours = c.getDouble("recycle.recover-hours", 24);
        s.globalFactor = c.getDouble("recycle.global-factor", 1.0);
        s.remoteFee = c.getDouble("recycle.remote-fee", 0.06);
        s.buyFee = c.getDouble("shop.remote-fee", 0.06);
        s.freeWorlds = c.getStringList("recycle.free-worlds");

        ConfigurationSection d = c.getConfigurationSection("recycle.dynamic");
        s.dynamicEnabled = d == null || d.getBoolean("enabled", true);
        s.dynamicStartAfterDays = d == null ? 7 : d.getInt("start-after-days", 7);
        s.dynamicBaselineFactor = d == null ? 0.5 : d.getDouble("baseline-factor", 0.5);
        s.dynamicMin = d == null ? 0.5 : d.getDouble("min", 0.5);
        s.dynamicMax = d == null ? 1.5 : d.getDouble("max", 1.5);
        s.statsMinutes = Math.max(1, c.getInt("recycle.stats-refresh-minutes", 10));

        ConfigurationSection a = c.getConfigurationSection("recycle.anomaly");
        s.anomalyEnabled = a == null || a.getBoolean("enabled", true);
        s.anomalyRatio = a == null ? 3 : a.getDouble("ratio", 3);
        s.anomalyMinQuota = a == null ? 2 : a.getDouble("min-quota-multiple", 2);

        String od = c.getString("shop.open-date", "");
        if (od != null && !od.isBlank()) {
            try {
                s.openDate = LocalDate.parse(od.trim());
            } catch (DateTimeParseException e) {
                log.warning("shop.open-date 格式应为 2026-12-20，现在是 " + od + "，按未设置处理");
            }
        }

        s.flyEnabled = c.getBoolean("fly.enabled", true);
        s.flyCostPerMinute = c.getDouble("fly.cost-per-minute", 2);
        s.flyWorlds = c.getStringList("fly.worlds");

        s.gateEnabled = c.getBoolean("newbie-gate.enabled", true);
        s.gateHours = c.getDouble("newbie-gate.hours", 5);
        s.gateCommands = lower(c.getStringList("newbie-gate.commands"));
        s.sameIpCommands = lower(c.getStringList("same-ip-block.commands"));
        s.blockSpawnerEggs = c.getBoolean("block-spawn-egg-on-spawner", true);
        return s;
    }

    private static List<String> lower(List<String> in) {
        List<String> out = new ArrayList<>();
        for (String s : in) {
            String t = s.trim().toLowerCase(Locale.ROOT);
            if (t.startsWith("/")) {
                t = t.substring(1);
            }
            if (!t.isEmpty()) {
                out.add(t);
            }
        }
        return out;
    }
}
