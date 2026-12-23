package pw.mc1800.sg.yewai;

import dev.aurelium.auraskills.api.AuraSkillsApi;
import dev.aurelium.auraskills.api.skill.Skills;
import dev.aurelium.auraskills.api.user.SkillsUser;
import org.bukkit.entity.Player;

/** 单独放一个类，AuraSkills 没装时不会加载到这些类。 */
final class AuraHook {
    private AuraHook() {
    }

    static void addFighting(Player p, double xp) {
        SkillsUser u = AuraSkillsApi.get().getUser(p.getUniqueId());
        if (u != null && u.isLoaded()) {
            u.addSkillXp(Skills.FIGHTING, xp);
        }
    }

    static int fightingLevel(Player p) {
        SkillsUser u = AuraSkillsApi.get().getUser(p.getUniqueId());
        return u == null ? 0 : u.getSkillLevel(Skills.FIGHTING);
    }
}
