package pw.mc1800.sg.taoyuan;

import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** 温泉：在池子的水里待满一分钟，两小时里种田、砍树多收三成，技能经验多四分之一。 */
final class Bath {

    private final TaoyuanPlugin plugin;
    private final Map<UUID, Integer> soaked = new HashMap<>();

    Bath(TaoyuanPlugin plugin) {
        this.plugin = plugin;
    }

    boolean open() {
        return plugin.project().opened(plugin.getConfig().getString("bath.need-phase", "wenquan"));
    }

    /** 每秒一次。 */
    void tick(Player p) {
        if (!open()) {
            return;
        }
        if (!p.isInWater() || plugin.getConfig().getStringList("bath.pools").stream().noneMatch(b -> Text.inside(b, p.getLocation()))) {
            soaked.remove(p.getUniqueId());
            return;
        }
        p.setRemainingAir(p.getMaximumAir()); // 站在池底挂着也不会淹死
        int full = plugin.getConfig().getInt("bath.soak-seconds", 60);
        int lasts = plugin.getConfig().getInt("bath.minutes", 120) * 60;
        int n = soaked.merge(p.getUniqueId(), 1, Integer::sum);
        if (n < full) {
            p.sendActionBar(Text.c("&b泡温泉 " + Text.bar((double) n / full) + " &f还要 " + (full - n) + " 秒"));
        } else if (n == full || plugin.buffs().bathLeft(p) < lasts - 60) {
            plugin.buffs().bathed(p, lasts);
            if (n == full) {
                p.sendMessage(Text.c("&6[温泉] &f浑身舒坦！&a种田、砍树多收 30%，技能经验 +25%&f，管 &e" + lasts / 60 + " 分钟&f。"));
                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_SPLASH, 0.6f, 1.3f);
            }
        }
    }

    void left(Player p) {
        soaked.remove(p.getUniqueId());
    }

    double xp(Player p) {
        return plugin.buffs().bathing(p) ? plugin.getConfig().getDouble("bath.xp", 0.25) : 0;
    }

    double harvest(Player p) {
        return plugin.buffs().bathing(p) ? plugin.getConfig().getDouble("bath.harvest", 0.3) : 0;
    }
}
