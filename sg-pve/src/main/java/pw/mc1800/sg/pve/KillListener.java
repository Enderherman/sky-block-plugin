package pw.mc1800.sg.pve;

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
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** 击杀总入口：连杀、掉落加成、额外经验（词缀 / 经验之夜 / 组队）、悬赏进度、图鉴解锁、组队参与奖。 */
final class KillListener implements Listener {

    private final PvePlugin plugin;
    private final Random rnd = new Random();
    /** 精英 / 首领：怪 UUID → 玩家 → 伤害 */
    private final Map<UUID, Map<UUID, Double>> damage = new HashMap<>();

    /** MythicMobs 的掉落不走死亡事件的掉落列表，所以在死亡后 3 tick 内、死亡位置附近刷出的战利品上改数量。 */
    record Pending(org.bukkit.Location loc, int mult, double chance, int untilTick) {
    }

    private final List<Pending> pending = new ArrayList<>();

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onItemSpawn(org.bukkit.event.entity.ItemSpawnEvent e) {
        if (pending.isEmpty()) {
            return;
        }
        int now = Bukkit.getCurrentTick();
        pending.removeIf(p -> p.untilTick() < now);
        org.bukkit.Location l = e.getLocation();
        for (Pending p : pending) {
            if (p.loc().getWorld() != l.getWorld() || p.loc().distanceSquared(l) > 9) {
                continue;
            }
            ItemStack it = e.getEntity().getItemStack();
            if (p.mult() == 0) {
                e.setCancelled(true); // 分裂体不掉东西
                return;
            }
            String type = MythicBukkit.inst().getItemManager().getMythicTypeFromItem(it);
            if (type == null || !plugin.getConfig().getStringList("loot-items").contains(type)) {
                return;
            }
            int amt = it.getAmount() * p.mult();
            if (p.chance() > 0 && rnd.nextDouble() < p.chance()) {
                amt += 1;
            }
            it.setAmount(Math.min(amt, it.getMaxStackSize()));
            e.getEntity().setItemStack(it);
            return;
        }
    }

    KillListener(PvePlugin plugin) {
        this.plugin = plugin;
    }

    static boolean isBig(String baseId) {
        return baseId.contains("_JY") || baseId.contains("_Boss_") && !baseId.contains("_Xiao") && !baseId.contains("Summoner")
                && !baseId.contains("HuoLing") && !baseId.contains("YingWei") && !baseId.contains("ShiWei") || baseId.startsWith("SG_World_DuoLuo");
    }

    static Player attacker(Entity damager) {
        if (damager instanceof Player p) {
            return p;
        }
        if (damager instanceof Projectile pr && pr.getShooter() instanceof Player p) {
            return p;
        }
        if (damager instanceof Tameable t && t.getOwner() instanceof Player p) {
            return p;
        }
        return null;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof LivingEntity target) || !plugin.inWorld(target.getLocation())) {
            return;
        }
        Player p = attacker(e.getDamager());
        if (p == null) {
            return;
        }
        Optional<ActiveMob> am = MythicBukkit.inst().getMobManager().getActiveMob(target.getUniqueId());
        if (am.isEmpty() || !isBig(Tower.baseId(am.get().getMobType()))) {
            return;
        }
        double dealt = Math.min(e.getFinalDamage(), Math.max(0, target.getHealth()));
        if (dealt > 0) {
            damage.computeIfAbsent(target.getUniqueId(), k -> new HashMap<>()).merge(p.getUniqueId(), dealt, Double::sum);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(MythicMobDeathEvent e) {
        Entity ent = e.getEntity();
        Map<UUID, Double> dmg = damage.remove(ent.getUniqueId());
        if (!plugin.inWorld(ent.getLocation())) {
            return;
        }
        String id = e.getMobType().getInternalName();
        if (!id.startsWith("SG_") || id.contains("Summoner")) {
            return;
        }
        String base = Tower.baseId(id);
        Player killer = e.getKiller() instanceof Player kp ? kp : null;
        String affixKey = plugin.affix.affixOf(ent);
        boolean split = plugin.affix.isSplitChild(ent);

        // ---- 掉落加成 ----
        int mult = 1;
        if (affixKey != null) {
            mult *= plugin.affix.lootMult();
        }
        mult *= plugin.events.lootMult();
        double streakChance = 0;
        int n = 0;
        if (killer != null) {
            n = plugin.streak.onKill(killer);
            streakChance = plugin.streak.lootChance(n);
        }
        if (split || mult > 1 || streakChance > 0) {
            pending.add(new Pending(ent.getLocation().clone(), split ? 0 : mult, streakChance, Bukkit.getCurrentTick() + 3));
        }
        plugin.events.onMobDeath(e, ent);

        if (killer == null) {
            return;
        }
        // ---- 额外经验 ----
        double factor = 0;
        List<String> why = new ArrayList<>();
        if (affixKey != null && !split) {
            factor += plugin.affix.expBonus();
            why.add("变异怪");
        }
        double ev = plugin.events.expBonus();
        if (ev > 0) {
            factor += ev;
            why.add("经验之夜");
        }
        var cfg = plugin.getConfig();
        boolean party = false;
        if (cfg.getBoolean("party.enabled", true)) {
            double r = cfg.getDouble("party.radius", 20);
            for (Player o : killer.getWorld().getPlayers()) {
                if (o != killer && o.getLocation().distanceSquared(killer.getLocation()) <= r * r && !o.isDead()) {
                    party = true;
                    break;
                }
            }
            if (party) {
                factor += cfg.getDouble("party.exp-bonus", 0.2);
                why.add("组队");
            }
        }
        int[] baseR = plugin.baseReward(id);
        if (baseR != null && factor > 0) {
            int rk = (int) Math.round(baseR[0] * factor);
            double fx = Math.round(baseR[1] * factor);
            plugin.giveRankExp(killer, rk);
            plugin.giveFightingXp(killer, fx);
            if (rk > 0 || fx > 0) {
                killer.sendMessage(PvePlugin.c(plugin.message("extra").replace("{rank_exp}", String.valueOf(rk))
                        .replace("{fxp}", String.valueOf((long) fx)).replace("{why}", String.join("、", why))));
            }
        }
        if (n > 0) {
            killer.sendActionBar(PvePlugin.c(plugin.streak.actionbar(n, party ? " &a组队" : "")));
        }

        // ---- 悬赏 / 图鉴 ----
        plugin.bounty.onKill(killer, base);
        plugin.codex.unlock(killer, base);
        if (dmg != null) {
            for (UUID u : dmg.keySet()) {
                Player o = Bukkit.getPlayer(u);
                if (o != null && o != killer) {
                    plugin.codex.unlock(o, base);
                    if (isBig(base) && base.contains("_Boss_")) {
                        plugin.bounty.onKill(o, base);
                    }
                }
            }
        }
        // ---- 组队参与奖：两人以上打精英 / 首领，伤害不到门槛的也给基础奖励 ----
        if (dmg != null && dmg.size() >= 2 && cfg.getBoolean("party.assist", true) && baseR != null) {
            double total = dmg.values().stream().mapToDouble(Double::doubleValue).sum();
            double th = cfg.getDouble("party.assist-threshold", 0.10);
            for (var en : dmg.entrySet()) {
                if (en.getValue() / total >= th) {
                    continue; // SG-RPG 已经发过
                }
                Player o = Bukkit.getPlayer(en.getKey());
                if (o == null) {
                    continue;
                }
                plugin.giveRankExp(o, baseR[0]);
                plugin.giveFightingXp(o, baseR[1]);
                o.sendMessage(PvePlugin.c(plugin.message("extra").replace("{rank_exp}", String.valueOf(baseR[0]))
                        .replace("{fxp}", String.valueOf(baseR[1])).replace("{why}", "组队参与奖")));
            }
        }
    }

    void cleanup() {
        damage.keySet().removeIf(u -> {
            Entity en = Bukkit.getEntity(u);
            return en == null || !en.isValid();
        });
    }
}
