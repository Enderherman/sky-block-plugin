package pw.mc1800.sg.rpg;

import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import dev.aurelium.auraskills.api.AuraSkillsApi;
import dev.aurelium.auraskills.api.skill.Skills;
import dev.aurelium.auraskills.api.user.SkillsUser;
import io.lumine.mythic.bukkit.MythicBukkit;
import io.lumine.mythic.bukkit.events.MythicMobDeathEvent;
import io.lumine.mythic.core.mobs.ActiveMob;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** 记录每只有奖励的 MythicMobs 怪被谁打了多少，死亡时按伤害占比给奖励。 */
final class MobRewardListener implements Listener {

    private final RpgPlugin plugin;
    /** 怪 UUID → (玩家 UUID → 造成的有效伤害) */
    private final Map<UUID, Map<UUID, Double>> damage = new HashMap<>();

    MobRewardListener(RpgPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof LivingEntity target)) {
            return;
        }
        Player attacker = attacker(e.getDamager());
        if (attacker == null) {
            return;
        }
        RpgSettings s = plugin.settings();
        if (!s.rewardsEnabled()) {
            return;
        }
        Optional<ActiveMob> am = MythicBukkit.inst().getMobManager().getActiveMob(target.getUniqueId());
        if (am.isEmpty()) {
            return;
        }
        boolean worldBoss = plugin.worldBoss().isCurrent(target.getUniqueId());
        if (!worldBoss && !s.mobs().containsKey(am.get().getMobType())) {
            return;
        }
        // 只算真正扣掉的血，避免一刀溢出伤害把比例拉歪
        double dealt = Math.min(e.getFinalDamage(), Math.max(0, target.getHealth()));
        if (dealt <= 0) {
            return;
        }
        damage.computeIfAbsent(target.getUniqueId(), k -> new HashMap<>())
                .merge(attacker.getUniqueId(), dealt, Double::sum);
    }

    @EventHandler
    public void onDeath(MythicMobDeathEvent e) {
        Map<UUID, Double> byPlayer = damage.remove(e.getEntity().getUniqueId());
        if (plugin.worldBoss().isCurrent(e.getEntity().getUniqueId())) {
            plugin.worldBoss().onDeath(byPlayer);
            return;
        }
        RpgSettings s = plugin.settings();
        if (!worldOk(s, e.getEntity())) {
            return;
        }
        if (!s.rewardsEnabled() || byPlayer == null || byPlayer.isEmpty()) {
            return;
        }
        RpgSettings.MobReward r = s.mobs().get(e.getMobType().getInternalName());
        if (r == null) {
            return;
        }
        double total = byPlayer.values().stream().mapToDouble(Double::doubleValue).sum();
        List<String> names = new ArrayList<>();
        Map<UUID, Double> sorted = new LinkedHashMap<>();
        byPlayer.entrySet().stream().sorted(Map.Entry.<UUID, Double>comparingByValue().reversed())
                .forEach(en -> sorted.put(en.getKey(), en.getValue()));
        for (Map.Entry<UUID, Double> en : sorted.entrySet()) {
            if (en.getValue() / total < s.shareThreshold()) {
                continue;
            }
            Player p = Bukkit.getPlayer(en.getKey());
            if (p == null) {
                continue;
            }
            reward(p, r, s);
            names.add(p.getName() + "(" + Math.round(en.getValue() * 100 / total) + "%)");
        }
        if (r.broadcast() && !names.isEmpty()) {
            plugin.broadcast(s.broadcast(), RpgPlugin.text("mob", r.name()),
                    RpgPlugin.text("players", String.join("、", names)));
        }
    }

    private void reward(Player p, RpgSettings.MobReward r, RpgSettings s) {
        if (r.rankExp() > 0) {
            String cmd = s.rankCommand().replace("{player}", p.getName()).replace("{exp}", String.valueOf(r.rankExp()));
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
        }
        if (r.fightingXp() > 0) {
            SkillsUser user = AuraSkillsApi.get().getUser(p.getUniqueId());
            boolean capped = s.capEnabled()
                    && user != null && user.getSkillLevel(Skills.FIGHTING) >= s.capFor(plugin.rankLevel(p));
            if (user != null && user.isLoaded() && !capped) {
                user.addSkillXp(Skills.FIGHTING, r.fightingXp());
            }
        }
        TagResolver[] tags = {RpgPlugin.text("mob", r.name()),
                RpgPlugin.text("rank_exp", r.rankExp()), RpgPlugin.text("fighting_xp", Math.round(r.fightingXp()))};
        if ("actionbar".equals(r.notice())) {
            plugin.sendActionBar(p, s.rewardMessage(), tags);
        } else if (!"none".equals(r.notice())) {
            plugin.send(p, s.rewardMessage(), tags);
        }
    }

    void forget(UUID entity) {
        damage.remove(entity);
    }

    /** 每分钟清掉已经不存在的怪（被清怪、卸载区块等没触发死亡的情况）。 */
    void cleanup() {
        damage.keySet().removeIf(id -> {
            Entity en = Bukkit.getEntity(id);
            return en == null || !en.isValid();
        });
    }

    private static boolean worldOk(RpgSettings s, Entity en) {
        return s.rewardWorlds().isEmpty() || s.rewardWorlds().contains(en.getWorld().getName());
    }

    private static Player attacker(Entity damager) {
        if (damager instanceof Player p) {
            return p;
        }
        if (damager instanceof Projectile proj && proj.getShooter() instanceof Player p) {
            return p;
        }
        if (damager instanceof Tameable t && t.getOwner() instanceof Player p) {
            return p;
        }
        return null;
    }
}
