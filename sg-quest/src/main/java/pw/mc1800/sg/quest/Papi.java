package pw.mc1800.sg.quest;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

/**
 * %sgquest_fish_state% %sgquest_fish_top_1% %sgquest_fish_last_1% %sgquest_fish_me%
 * %sgquest_build_top_1% %sgquest_build_last_1% %sgquest_build_next%
 * %sgquest_daily_done% %sgquest_daily_total% %sgquest_city_name% %sgquest_city_state%
 * %sgquest_bounty_1% %sgquest_bounty_1_top% %sgquest_bounty_left% %sgquest_progress%
 */
final class Papi extends PlaceholderExpansion {

    private final QuestPlugin pl;

    Papi(QuestPlugin pl) {
        this.pl = pl;
    }

    @Override
    public String getIdentifier() {
        return "sgquest";
    }

    @Override
    public String getAuthor() {
        return "shengguang";
    }

    @Override
    public String getVersion() {
        return pl.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    private static String or(String s) {
        return s == null || s.isEmpty() ? "虚位以待" : s;
    }

    @Override
    public String onRequest(OfflinePlayer player, String p) {
        try {
            if (p.equals("fish_state")) {
                return pl.fishing.stateText();
            }
            if (p.startsWith("fish_top_")) {
                return or(pl.fishing.top(Integer.parseInt(p.substring(9))));
            }
            if (p.startsWith("fish_last_")) {
                return or(pl.fishing.lastTop(Integer.parseInt(p.substring(10))));
            }
            if (p.equals("fish_me")) {
                return player == null ? "0" : String.valueOf(pl.fishing.score(player.getUniqueId()));
            }
            if (p.startsWith("build_top_")) {
                return or(pl.contest.top(Integer.parseInt(p.substring(10))));
            }
            if (p.startsWith("build_last_")) {
                return or(pl.contest.last(Integer.parseInt(p.substring(11))));
            }
            if (p.equals("build_next")) {
                return Text.dur(pl.contest.nextSettle() - System.currentTimeMillis());
            }
            if (p.equals("build_theme")) {
                return pl.contest.theme();
            }
            if (p.equals("build_raters")) {
                return String.valueOf(pl.contest.raterCount());
            }
            if (p.equals("daily_total") || p.equals("daily_done")) {
                org.bukkit.entity.Player on = player == null ? null : player.getPlayer();
                return on == null || !pl.daily.enabled() ? "0" : String.valueOf(p.endsWith("done") ? pl.daily.claimed(on) : pl.daily.size(on));
            }
            if (p.equals("city_name")) {
                return pl.daily.cityName();
            }
            if (p.equals("city_state")) {
                return pl.daily.cityState();
            }
            if (p.equals("bounty_left")) {
                return Text.dur(pl.bounty.endsAt() - System.currentTimeMillis());
            }
            if (p.startsWith("bounty_")) {
                String rest = p.substring(7);
                boolean top = rest.endsWith("_top");
                int n = Integer.parseInt(top ? rest.substring(0, rest.length() - 4) : rest);
                var act = pl.bounty.active();
                if (n < 1 || n > act.size()) {
                    return "";
                }
                Bounty.Def d = act.get(n - 1);
                if (!top) {
                    return d.name();
                }
                var w = pl.bounty.winners(d);
                if (w.isEmpty()) {
                    return "还没人完成";
                }
                StringBuilder b = new StringBuilder();
                for (int i = 0; i < Math.min(3, w.size()); i++) {
                    if (i > 0) {
                        b.append("、");
                    }
                    b.append(Bounty.nameOf(w.get(i)));
                }
                return b.toString();
            }
        } catch (NumberFormatException ignored) {
            return "";
        }
        return null;
    }
}
