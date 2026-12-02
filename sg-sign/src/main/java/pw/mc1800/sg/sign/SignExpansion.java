package pw.mc1800.sg.sign;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

import java.time.LocalDate;

/**
 * %sgsign_streak%：当前连续天数（断签显示 0）
 * %sgsign_signed%：今天是否已签（已签到/未签到，带颜色）
 * %sgsign_signed_raw%：true/false
 * %sgsign_best%、%sgsign_total%：最长连续、累计天数
 * %sgsign_next_money%：今天（或明天）签到能拿的金币
 */
final class SignExpansion extends PlaceholderExpansion {

    private final SignPlugin plugin;

    SignExpansion(SignPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() {
        return "sgsign";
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
    public String onRequest(OfflinePlayer player, String params) {
        if (player == null) {
            return "";
        }
        LocalDate today = plugin.today();
        SignData.Rec r = plugin.data().get(player.getUniqueId());
        return switch (params) {
            case "streak" -> String.valueOf(r.currentStreak(today));
            case "signed" -> plugin.msg(r.signedOn(today) ? "today-yes" : "today-no");
            case "signed_raw" -> String.valueOf(r.signedOn(today));
            case "best" -> String.valueOf(r.best());
            case "total" -> String.valueOf(r.total());
            case "next_money" -> {
                int day = r.signedOn(today) ? r.streak() + 1 : r.nextStreak(today);
                yield String.valueOf(plugin.rewards().daily(day).money());
            }
            default -> null;
        };
    }
}
