package pw.mc1800.sg.pve;

import io.lumine.mythic.bukkit.MythicBukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

import java.util.HashMap;
import java.util.Map;

/**
 * 按怪固定普攻伤害（config 的 mob-damage）。近战、箭、火球、药水各走各的原版算法，数值差很多，还受世界难度影响；
 * 这里在最前面把减伤之前的伤害统一改成配置的数，之后装备减伤、护甲、保护、血月、狂暴照常再算。
 */
final class MobDamage implements Listener {
    private final PvePlugin plugin;
    private final Map<String, Map<String, Double>> table = new HashMap<>();

    MobDamage(PvePlugin plugin) {
        this.plugin = plugin;
    }

    void load() {
        table.clear();
        ConfigurationSection c = plugin.getConfig().getConfigurationSection("mob-damage");
        if (c == null) {
            return;
        }
        for (String id : c.getKeys(false)) {
            ConfigurationSection s = c.getConfigurationSection(id);
            if (s != null) {
                Map<String, Double> m = new HashMap<>();
                s.getKeys(false).forEach(k -> m.put(k, s.getDouble(k)));
                table.put(id, m);
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (table.isEmpty() || !(e.getEntity() instanceof Player) || e.getDamage() <= 0 || e.getDamage() >= 9999) {
            return; // 10000 是首领大招致命的那一下
        }
        String kind = switch (e.getCause()) {
            case ENTITY_ATTACK, ENTITY_SWEEP_ATTACK, CONTACT -> "hit";
            case PROJECTILE -> "projectile";
            case ENTITY_EXPLOSION -> "explosion";
            case MAGIC -> "magic";
            case SONIC_BOOM -> "sonic";
            default -> null;
        };
        Entity src = kind == null ? null : MobPeaceListener.source(e.getDamager());
        if (src == null) {
            return;
        }
        MythicBukkit.inst().getMobManager().getActiveMob(src.getUniqueId()).ifPresent(am -> {
            Map<String, Double> m = table.get(Tower.baseId(am.getMobType()));
            Double d = m == null ? null : m.getOrDefault(kind, "magic".equals(kind) || "sonic".equals(kind) ? null : m.get("hit"));
            if (d != null) {
                e.setDamage(d);
            }
        });
    }
}
