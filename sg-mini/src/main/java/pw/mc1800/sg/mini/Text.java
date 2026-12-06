package pw.mc1800.sg.mini;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

public final class Text {
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();

    private Text() {
    }

    public static Component c(String s) {
        return LEGACY.deserialize(s == null ? "" : s);
    }

    /** 物品名/说明用：去掉默认斜体 */
    public static Component item(String s) {
        return c(s).decoration(TextDecoration.ITALIC, false);
    }

    /** 毫秒 → 1:02:03.4 / 2:03.4 */
    public static String time(long ms) {
        if (ms < 0) ms = 0;
        long tenth = (ms / 100) % 10;
        long s = ms / 1000;
        long h = s / 3600, m = (s / 60) % 60, sec = s % 60;
        if (h > 0) return String.format("%d:%02d:%02d.%d", h, m, sec, tenth);
        return String.format("%d:%02d.%d", m, sec, tenth);
    }
}
