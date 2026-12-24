package pw.mc1800.sg.guild;

import dev.aurelium.auraskills.api.event.skill.XpGainEvent;
import dev.aurelium.auraskills.api.skill.Skill;
import dev.aurelium.auraskills.api.skill.Skills;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

/** 公会技能经验加成。单独一个类：没装 AuraSkills 的区不会加载它。 */
final class AuraXpListener implements Listener {

    private final GuildPerks perks;

    AuraXpListener(GuildPerks perks) {
        this.perks = perks;
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onXp(XpGainEvent e) {
        Skill s = e.getSkill();
        double mult = perks.xpMultiplier(e.getPlayer(), s == Skills.FIGHTING || s == Skills.ARCHERY);
        if (mult != 1) {
            e.setAmount(e.getAmount() * mult);
        }
    }
}
