package pw.mc1800.sg.rpg;

import dev.aurelium.auraskills.api.event.skill.XpGainEvent;
import dev.aurelium.auraskills.api.skill.Skill;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** 技能等级到了军衔上限就不再给经验。 */
final class SkillCapListener implements Listener {

    private static final Locale ZH = Locale.forLanguageTag("zh-CN");

    private final RpgPlugin plugin;
    private final Map<UUID, Long> lastMessage = new HashMap<>();

    SkillCapListener(RpgPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onXp(XpGainEvent e) {
        RpgSettings s = plugin.settings();
        if (!s.capEnabled()) {
            return;
        }
        Player p = e.getPlayer();
        Skill skill = e.getSkill();
        int level = e.getUser().getSkillLevel(skill);
        int rank = plugin.rankLevel(p);
        int cap = s.capFor(rank);
        if (level < cap) {
            return;
        }
        e.setCancelled(true);
        long now = System.currentTimeMillis();
        Long last = lastMessage.get(p.getUniqueId());
        if (last != null && now - last < s.capMessageCooldownMillis()) {
            return;
        }
        lastMessage.put(p.getUniqueId(), now);
        String name = skill.getDisplayName(ZH, false);
        Integer next = s.nextCapRank(rank);
        if (next == null || cap >= skill.getMaxLevel()) {
            plugin.send(p, s.capMessageMax(), RpgPlugin.text("skill", name), RpgPlugin.text("cap", cap));
        } else {
            plugin.send(p, s.capMessage(), RpgPlugin.text("skill", name), RpgPlugin.text("cap", cap),
                    RpgPlugin.text("next", "军衔 " + next + " 级"), RpgPlugin.text("next_cap", s.capFor(next)));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        lastMessage.remove(e.getPlayer().getUniqueId());
    }
}
