package pw.mc1800.sg.sign;

import me.clip.placeholderapi.PlaceholderAPI;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/** & 颜色码 + PlaceholderAPI（可选）。 */
final class Text {

    private static final LegacyComponentSerializer AMP = LegacyComponentSerializer.builder()
            .character('&').hexColors().useUnusualXRepeatedCharacterHexFormat().build();

    private Text() {
    }

    static boolean papi() {
        return Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI");
    }

    /** 替换变量，不转颜色。 */
    static String apply(Player p, String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        if (p != null) {
            s = s.replace("%player_name%", p.getName());
            if (papi() && s.indexOf('%') >= 0) {
                s = PlaceholderAPI.setPlaceholders(p, s);
            }
        }
        // PAPI 变量可能返回 § 颜色码，统一成 & 再解析
        return s.replace('§', '&');
    }

    static Component color(String s) {
        return AMP.deserialize(s == null ? "" : s);
    }

    static Component of(Player p, String s) {
        return color(apply(p, s));
    }
}
