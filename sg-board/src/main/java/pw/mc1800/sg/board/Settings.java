package pw.mc1800.sg.board;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

/** config.yml 读出来的设定（/ggl reload 重读，数据库段除外）。 */
public record Settings(
        ZoneId zone,
        double price,
        int days,
        int renewWithinDays,
        int graceDays,
        List<Integer> remindBeforeDays,
        int pendingPickMinutes,
        long daySeconds,
        List<String> plotWorlds,
        boolean allowTrusted,
        List<String> guildWorlds,
        String guildMinRole,
        List<String> residenceWorlds,
        boolean residenceTpMode,
        boolean residenceRequireTpFlag,
        int setwarpCooldown,
        Set<Material> unsafeFloor,
        int warmup,
        int tpCooldown,
        boolean cancelOnMove,
        boolean cancelOnDamage,
        int combatTag,
        List<String> menuTeleportWorlds,
        List<String> denyWorlds,
        boolean arenaFromSgSurv,
        int editCooldown,
        int maxLineWidth,
        int cjkWidth,
        List<DyeColor> colors,
        boolean allowGlow,
        List<String> blockedWords,
        List<String> blockedPrefixes,
        boolean blockUrls,
        boolean blockIps,
        int maxDigitRun,
        List<String> digitWhitelist,
        boolean labelLine4,
        double[] labelOffset,
        float labelScale,
        Material signMaterial,
        String prefix) {

    public static Settings load(FileConfiguration c) {
        ConfigurationSection r = c.getConfigurationSection("rent");
        ConfigurationSection l = c.getConfigurationSection("land");
        ConfigurationSection t = c.getConfigurationSection("teleport");
        ConfigurationSection x = c.getConfigurationSection("text");
        ConfigurationSection d = c.getConfigurationSection("display");
        Set<Material> unsafe = EnumSet.noneOf(Material.class);
        for (String s : l.getStringList("unsafe-floor")) {
            Material m = Material.matchMaterial(s);
            if (m != null) {
                unsafe.add(m);
            }
        }
        List<DyeColor> colors = new ArrayList<>();
        for (String s : x.getStringList("colors")) {
            try {
                colors.add(DyeColor.valueOf(s.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ignored) {
                // 配置写错的颜色跳过
            }
        }
        if (colors.isEmpty()) {
            colors.add(DyeColor.BLACK);
        }
        List<Double> off = d.getDoubleList("label-offset");
        double[] offset = off.size() == 3 ? new double[] {off.get(0), off.get(1), off.get(2)} : new double[] {0, -0.55, 0};
        Material sign = Material.matchMaterial(d.getString("sign-material", "DARK_OAK_WALL_SIGN"));
        if (sign == null) {
            sign = Material.DARK_OAK_WALL_SIGN;
        }
        return new Settings(
                ZoneId.of(c.getString("timezone", "Asia/Shanghai")),
                r.getDouble("price", 1000),
                r.getInt("days", 14),
                r.getInt("renew-within-days", 7),
                r.getInt("grace-days", 3),
                r.getIntegerList("remind-before-days"),
                r.getInt("pending-pick-minutes", 10),
                Math.max(1, r.getLong("day-seconds", 86400)),
                l.getStringList("plot-worlds"),
                l.getBoolean("allow-trusted", false),
                l.getStringList("guild-worlds"),
                l.getString("guild-min-role", "MEMBER").toUpperCase(Locale.ROOT),
                l.getStringList("residence-worlds"),
                !"feet".equalsIgnoreCase(l.getString("residence-warp-mode", "res-tp")),
                l.getBoolean("residence-require-tp-flag", true),
                l.getInt("setwarp-cooldown-seconds", 300),
                unsafe,
                t.getInt("warmup-seconds", 3),
                t.getInt("cooldown-seconds", 10),
                t.getBoolean("cancel-on-move", true),
                t.getBoolean("cancel-on-damage", true),
                t.getInt("combat-tag-seconds", 10),
                t.getStringList("menu-teleport-worlds"),
                t.getStringList("deny-worlds"),
                t.getBoolean("arena-from-sgsurv", true),
                x.getInt("edit-cooldown-seconds", 60),
                x.getInt("max-line-width", 90),
                x.getInt("cjk-width", 9),
                colors,
                x.getBoolean("allow-glow", true),
                x.getStringList("blocked-words"),
                x.getStringList("blocked-prefixes"),
                x.getBoolean("block-urls", true),
                x.getBoolean("block-ips", true),
                x.getInt("max-digit-run", 5),
                x.getStringList("digit-whitelist"),
                "line4".equalsIgnoreCase(d.getString("label-mode", "display")),
                offset,
                (float) d.getDouble("label-scale", 0.5),
                sign,
                c.getString("messages.prefix", "<gold>[公告栏]</gold> "));
    }

    /** 一「天」的毫秒数（测试时可以把一天缩成一分钟）。 */
    public long dayMillis() {
        return daySeconds * 1000L;
    }
}
