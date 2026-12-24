package pw.mc1800.sg.pve;

import io.lumine.mythic.bukkit.MythicBukkit;
import io.lumine.mythic.bukkit.events.MythicMobDeathEvent;
import io.lumine.mythic.bukkit.events.MythicMobSpawnEvent;
import io.lumine.mythic.core.mobs.ActiveMob;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.entity.Projectile;
import org.bukkit.persistence.PersistentDataType;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import java.util.regex.Pattern;

/** B+ 怪物词缀：塔里普通怪刷出时按概率带一个词缀，掉落和经验翻倍。 */
final class AffixManager implements Listener {

    record Affix(String key, String prefix, String desc, int weight) {
    }

    private final PvePlugin plugin;
    private final NamespacedKey keyAffix, keySplit;
    private final Random rnd = new Random();
    private final Map<String, Affix> types = new LinkedHashMap<>();
    private boolean enabled;
    private double chance;
    private Pattern pattern;
    private int lootMult;
    private double expBonus;
    private String forced;

    AffixManager(PvePlugin plugin) {
        this.plugin = plugin;
        keyAffix = new NamespacedKey(plugin, "affix");
        keySplit = new NamespacedKey(plugin, "split");
    }

    void load() {
        var c = plugin.getConfig();
        enabled = c.getBoolean("affix.enabled", true);
        chance = c.getDouble("affix.chance", 0.08);
        pattern = Pattern.compile(c.getString("affix.pattern", "^SG_T\\d+_(?!JY)[A-Za-z]+_[NSWE]$"));
        lootMult = c.getInt("affix.loot-mult", 2);
        expBonus = c.getDouble("affix.exp-bonus", 1.0);
        types.clear();
        ConfigurationSection s = c.getConfigurationSection("affix.types");
        if (s != null) {
            for (String k : s.getKeys(false)) {
                types.put(k, new Affix(k, s.getString(k + ".prefix", k), s.getString(k + ".desc", ""), s.getInt(k + ".weight", 1)));
            }
        }
    }

    int lootMult() {
        return lootMult;
    }

    double expBonus() {
        return expBonus;
    }

    void forceNext(String key) {
        forced = key;
    }

    String affixOf(Entity e) {
        return e.getPersistentDataContainer().get(keyAffix, PersistentDataType.STRING);
    }

    boolean isSplitChild(Entity e) {
        return e.getPersistentDataContainer().has(keySplit, PersistentDataType.BYTE);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(MythicMobSpawnEvent e) {
        if (!enabled || types.isEmpty() || !(e.getEntity() instanceof LivingEntity le)) {
            return;
        }
        String id = e.getMobType().getInternalName();
        if (!pattern.matcher(id).matches() || !plugin.inWorld(e.getLocation())) {
            return;
        }
        Affix a;
        if (forced != null && types.containsKey(forced)) {
            a = types.get(forced);
            forced = null;
        } else {
            if (rnd.nextDouble() >= chance) {
                return;
            }
            a = pick();
        }
        Affix fa = a;
        // 等 MythicMobs 把血量、名字设好以后再改
        Bukkit.getScheduler().runTask(plugin, () -> apply(le, e.getMob(), fa));
    }

    private Affix pick() {
        int total = types.values().stream().mapToInt(Affix::weight).sum();
        int r = rnd.nextInt(Math.max(1, total));
        for (Affix a : types.values()) {
            r -= a.weight();
            if (r < 0) {
                return a;
            }
        }
        return types.values().iterator().next();
    }

    private void apply(LivingEntity le, ActiveMob am, Affix a) {
        if (!le.isValid()) {
            return;
        }
        le.getPersistentDataContainer().set(keyAffix, PersistentDataType.STRING, a.key());
        switch (a.key()) {
            case "xunjie" -> mult(le, Attribute.MOVEMENT_SPEED, 1.4);
            case "jianren" -> {
                mult(le, Attribute.MAX_HEALTH, 2.0);
                AttributeInstance mh = le.getAttribute(Attribute.MAX_HEALTH);
                if (mh != null) {
                    le.setHealth(mh.getValue());
                }
            }
            default -> {
            }
        }
        String name = am.getDisplayName();
        if (name == null || name.isEmpty()) {
            name = am.getMobType();
        }
        le.customName(PvePlugin.c(a.prefix() + name));
        le.setCustomNameVisible(true);
    }

    private static void mult(LivingEntity le, Attribute at, double m) {
        AttributeInstance ai = le.getAttribute(at);
        if (ai != null) {
            ai.setBaseValue(ai.getBaseValue() * m);
        }
    }

    /** 吸血：带吸血词缀的怪打人时回复造成伤害的 50%。 */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        Entity d = e.getDamager();
        if (d instanceof Projectile p && p.getShooter() instanceof Entity s) {
            d = s;
        }
        if (d instanceof LivingEntity le && "xixue".equals(affixOf(le))) {
            AttributeInstance mh = le.getAttribute(Attribute.MAX_HEALTH);
            if (mh != null) {
                le.setHealth(Math.min(mh.getValue(), le.getHealth() + e.getFinalDamage() * 0.5));
            }
        }
    }

    /** 爆裂、分裂在死亡时触发（掉落加成在 KillListener）。 */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(MythicMobDeathEvent e) {
        Entity ent = e.getEntity();
        String a = affixOf(ent);
        if (a == null) {
            return;
        }
        Location l = ent.getLocation();
        if (a.equals("baolie")) {
            Bukkit.getScheduler().runTask(plugin, () -> l.getWorld().createExplosion(l, 2.5f, false, false));
        } else if (a.equals("fenlie")) {
            String id = e.getMobType().getInternalName();
            Bukkit.getScheduler().runTask(plugin, () -> {
                for (int i = 0; i < 2; i++) {
                    Location sl = l.clone().add(rnd.nextDouble() - 0.5, 0, rnd.nextDouble() - 0.5);
                    ActiveMob child = MythicBukkit.inst().getMobManager().spawnMob(id, sl);
                    if (child != null && child.getEntity().getBukkitEntity() instanceof LivingEntity cle) {
                        cle.getPersistentDataContainer().set(keySplit, PersistentDataType.BYTE, (byte) 1);
                        cle.getPersistentDataContainer().remove(keyAffix);
                        mult(cle, Attribute.SCALE, 0.65);
                        AttributeInstance mh = cle.getAttribute(Attribute.MAX_HEALTH);
                        if (mh != null) {
                            mh.setBaseValue(Math.max(1, mh.getBaseValue() * 0.4));
                            cle.setHealth(mh.getValue());
                        }
                        cle.customName(PvePlugin.c("&d分裂体"));
                    }
                }
            });
        }
    }
}
