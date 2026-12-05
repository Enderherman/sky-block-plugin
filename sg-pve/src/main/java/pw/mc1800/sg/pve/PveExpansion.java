package pw.mc1800.sg.pve;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.List;

/** %sgpve_streak% 当前连杀；%sgpve_top_1_name% / %sgpve_top_1_value% 今日连杀榜；%sgpve_event% 当前事件；%sgpve_codex% 图鉴进度 */
final class PveExpansion extends PlaceholderExpansion {
    private final PvePlugin plugin;

    PveExpansion(PvePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() {
        return "sgpve";
    }

    @Override
    public String getAuthor() {
        return "shengguang";
    }

    @Override
    public String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer op, String params) {
        if (params.equals("event")) {
            return plugin.events.currentName();
        }
        if (params.startsWith("top_")) {
            String[] p = params.split("_");
            if (p.length == 3) {
                int i = Integer.parseInt(p[1]) - 1;
                List<Object[]> t = plugin.streak.top(10);
                if (i < 0 || i >= t.size()) {
                    return p[2].equals("name") ? "---" : "0";
                }
                return p[2].equals("name") ? String.valueOf(t.get(i)[0]) : String.valueOf(t.get(i)[1]);
            }
        }
        Player pl = op == null ? null : op.getPlayer();
        if (pl == null) {
            return "";
        }
        return switch (params) {
            case "streak" -> String.valueOf(plugin.streak.current(pl));
            case "codex" -> plugin.codex.progress(pl);
            default -> null;
        };
    }
}
