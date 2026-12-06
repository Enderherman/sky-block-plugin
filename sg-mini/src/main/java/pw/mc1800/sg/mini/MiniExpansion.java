package pw.mc1800.sg.mini;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.List;

/**
 * %sgmini_course% %sgmini_level% %sgmini_levels% %sgmini_leveltime% %sgmini_total% %sgmini_best%
 * %sgmini_poolwins%
 * %sgmini_toplevel_<图>_<名次>% %sgmini_toptime_<图>_<名次>% %sgmini_toppool_<名次>%
 */
public final class MiniExpansion extends PlaceholderExpansion {

    private final MiniPlugin plugin;

    public MiniExpansion(MiniPlugin plugin) {
        this.plugin = plugin;
    }

    @Override public String getIdentifier() { return "sgmini"; }
    @Override public String getAuthor() { return "shengguang"; }
    @Override public String getVersion() { return plugin.getPluginMeta().getVersion(); }
    @Override public boolean persist() { return true; }

    @Override
    public String onRequest(OfflinePlayer off, String params) {
        String[] a = params.split("_");
        switch (a[0]) {
            case "toplevel", "toptime" -> {
                if (a.length < 3) return "";
                List<Store.Row> rows = "toplevel".equals(a[0]) ? plugin.topLevel(a[1]) : plugin.topTime(a[1]);
                return line(rows, a[0], a[1], parse(a[2]));
            }
            case "toppool" -> {
                if (a.length < 2) return "";
                return line(plugin.topPool(), "toppool", null, parse(a[1]));
            }
            default -> { }
        }
        if (!(off instanceof Player p)) return "";
        if ("poolwins".equals(a[0])) return String.valueOf(plugin.parkour().poolWins(p));
        if ("eggs".equals(a[0])) return plugin.hub().foundCount(p) + "/" + plugin.hub().eggTotal();
        Course c = plugin.courseIn(p.getWorld());
        if (c == null) return "";
        Progress pr = plugin.parkour().progress(p, c);
        boolean act = pr != null && pr.active;
        return switch (a[0]) {
            case "course" -> c.name;
            case "level" -> act ? String.valueOf(pr.level) : "-";
            case "levels" -> String.valueOf(c.levels());
            case "leveltime" -> act ? Text.time(pr.runMs - pr.levelStartMs) : "-";
            case "total" -> act ? Text.time(pr.runMs) : "未开始";
            case "best" -> pr != null && pr.bestMs > 0 ? Text.time(pr.bestMs) : "暂无";
            default -> null;
        };
    }

    private static int parse(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private String line(List<Store.Row> rows, String type, String course, int rank) {
        if (rank < 1) return "";
        String color = switch (rank) { case 1 -> "&6"; case 2 -> "&e"; case 3 -> "&b"; default -> "&f"; };
        if (rows == null || rank > rows.size()) return color + rank + ". &3—— 虚位以待 ——";
        Store.Row r = rows.get(rank - 1);
        String val;
        if ("toplevel".equals(type)) {
            Course c = plugin.courses().get(course);
            int total = c == null ? 0 : c.levels();
            val = r.value() > total ? "&d已通关" : "&a第 " + r.value() + " 关";
        } else if ("toptime".equals(type)) {
            val = "&a" + Text.time(r.value());
        } else {
            val = "&a" + r.value() + " 胜";
        }
        return color + rank + ". &f" + r.name() + " &5· " + val;
    }
}
