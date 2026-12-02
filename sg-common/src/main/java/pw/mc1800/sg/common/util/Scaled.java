package pw.mc1800.sg.common.util;

import org.bukkit.configuration.ConfigurationSection;

/** 配置里的 {@code { base: 12, per-level: 1 }} 或直接写数字。值 = base + per-level × 等级。 */
public record Scaled(double base, double perLevel) {

    public static final Scaled ZERO = new Scaled(0, 0);

    public double at(int level) {
        return base + perLevel * level;
    }

    public static Scaled read(ConfigurationSection parent, String key, double def) {
        if (parent == null || !parent.contains(key)) {
            return new Scaled(def, 0);
        }
        if (parent.isConfigurationSection(key)) {
            ConfigurationSection s = parent.getConfigurationSection(key);
            return new Scaled(s.getDouble("base", def), s.getDouble("per-level", 0));
        }
        return new Scaled(parent.getDouble(key, def), 0);
    }
}
