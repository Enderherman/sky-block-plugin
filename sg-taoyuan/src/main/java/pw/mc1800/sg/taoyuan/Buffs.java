package pw.mc1800.sg.taoyuan;

import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * 吃喝的加成。菜和酒各占一格，可以同时生效；泡温泉另算一格。
 * 剩余时间存在玩家身上，只在在线时走；演武场和深渊之塔里不生效，时间也停着。
 */
final class Buffs {

    enum Kind {
        FARM("种田", null, 0, null),
        MINE("挖矿", "block_break_speed", 0.4, AttributeModifier.Operation.ADD_SCALAR),
        HEART("加血", "max_health", 8, AttributeModifier.Operation.ADD_NUMBER),
        FISH("钓鱼", "luck", 2, AttributeModifier.Operation.ADD_NUMBER),
        ROAD("赶路", "movement_speed", 0.2, AttributeModifier.Operation.ADD_SCALAR),
        REGEN("回血", null, 0, null),
        WALK("走路", "movement_speed", 0.1, AttributeModifier.Operation.ADD_SCALAR),
        LUCK("手气", "luck", 1, AttributeModifier.Operation.ADD_NUMBER),
        DIG("挖掘", "block_break_speed", 0.2, AttributeModifier.Operation.ADD_SCALAR),
        SIGHT("夜视", null, 0, null),
        FULL("耐饿", null, 0, null);

        final String label;
        final String attribute;
        final double amount;
        final AttributeModifier.Operation op;

        Kind(String label, String attribute, double amount, AttributeModifier.Operation op) {
            this.label = label;
            this.attribute = attribute;
            this.amount = amount;
            this.op = op;
        }
    }

    /** 菜和酒两格；键名一旦上线不能改，玩家身上存着。 */
    enum Slot {
        DISH("dish", "left", "dish_buff", "&6[食肆]"), DRINK("drink", "drink_left", "drink_buff", "&6[酒坊]");

        final String id;
        final String left;
        final String mod;
        final String tag;

        Slot(String id, String left, String mod, String tag) {
            this.id = id;
            this.left = left;
            this.mod = mod;
            this.tag = tag;
        }
    }

    /** 夜视给 15 秒，快到 11 秒就续，屏幕不会闪；比这长的是别处给的，不碰。 */
    private static final int SIGHT_TICKS = 300;

    private final TaoyuanPlugin plugin;
    private final NamespacedKey bathKey;
    private int tick;

    Buffs(TaoyuanPlugin plugin) {
        this.plugin = plugin;
        bathKey = new NamespacedKey(plugin, "bath_left");
    }

    private NamespacedKey key(String name) {
        return new NamespacedKey(plugin, name);
    }

    void eat(Player p, Dish d) {
        start(p, Slot.DISH, d, d.seconds(), "吃了");
    }

    void drink(Player p, Drink d, double score) {
        start(p, Slot.DRINK, d, d.secondsFor(score), "喝了");
    }

    private void start(Player p, Slot s, Meal m, int seconds, String verb) {
        boolean sight = active(p, Kind.SIGHT);
        PersistentDataContainer c = p.getPersistentDataContainer();
        c.set(key(s.id), PersistentDataType.STRING, m.id());
        c.set(key(s.left), PersistentDataType.INTEGER, seconds);
        if (sight && !active(p, Kind.SIGHT)) {
            endSight(p);
        }
        refresh(p);
        p.sendMessage(Text.c(s.tag + " &f" + verb + " " + m.name() + "&f：" + plugin.effect(m.kind()) + "&f，管 &e" + Text.minutes(seconds) + "&f。"));
        if (off(p)) {
            p.sendMessage(Text.c("&7演武场和深渊之塔里不生效，出去以后才开始算时间。"));
        }
    }

    Meal current(Player p, Slot s) {
        String id = p.getPersistentDataContainer().get(key(s.id), PersistentDataType.STRING);
        return id == null ? null : s == Slot.DISH ? plugin.dishes().get(id) : plugin.drinks().get(id);
    }

    int left(Player p, Slot s) {
        return p.getPersistentDataContainer().getOrDefault(key(s.left), PersistentDataType.INTEGER, 0);
    }

    private boolean active(Player p, Slot s, Kind k) {
        Meal m = current(p, s);
        return m != null && m.kind() == k && left(p, s) > 0;
    }

    boolean active(Player p, Kind k) {
        return (active(p, Slot.DISH, k) || active(p, Slot.DRINK, k)) && !off(p);
    }

    // ---------- 温泉 ----------

    int bathLeft(Player p) {
        return p.getPersistentDataContainer().getOrDefault(bathKey, PersistentDataType.INTEGER, 0);
    }

    void bathed(Player p, int seconds) {
        p.getPersistentDataContainer().set(bathKey, PersistentDataType.INTEGER, seconds);
    }

    boolean bathing(Player p) {
        return bathLeft(p) > 0 && !off(p);
    }

    // ---------- 每秒一次 ----------

    void nextSecond() {
        tick++;
    }

    void tick(Player p) {
        boolean off = off(p);
        if (!off && !p.isDead()) {
            for (Slot s : Slot.values()) {
                Meal m = current(p, s);
                if (m != null) {
                    count(p, s, m);
                }
            }
            int bath = bathLeft(p);
            if (bath == 1) {
                p.getPersistentDataContainer().remove(bathKey);
                p.sendMessage(Text.c("&6[温泉] &7泡温泉的好处过去了，累了再来泡一会儿。"));
            } else if (bath > 1) {
                bathed(p, bath - 1);
            }
            if (tick % 5 == 0 && active(p, Kind.REGEN)) {
                p.heal(1);
            }
            if (active(p, Kind.SIGHT)) {
                PotionEffect now = p.getPotionEffect(PotionEffectType.NIGHT_VISION);
                if (now == null || now.getDuration() != PotionEffect.INFINITE_DURATION && now.getDuration() < SIGHT_TICKS - 60) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, SIGHT_TICKS, 0, true, false, true));
                }
            }
        }
        refresh(p);
    }

    private void count(Player p, Slot s, Meal m) {
        int left = left(p, s) - 1;
        if (left <= 0) {
            clear(p, s);
            p.sendMessage(Text.c(s.tag + " &7" + m.name() + " &7的效果过去了。"));
            return;
        }
        p.getPersistentDataContainer().set(key(s.left), PersistentDataType.INTEGER, left);
        if (left == 300) {
            p.sendMessage(Text.c(s.tag + " &7" + m.name() + " &7的效果还剩 5 分钟。"));
        }
    }

    private void clear(Player p, Slot s) {
        if (active(p, s, Kind.SIGHT)) {
            endSight(p);
        }
        p.getPersistentDataContainer().remove(key(s.id));
        p.getPersistentDataContainer().remove(key(s.left));
        refresh(p);
    }

    private static void endSight(Player p) {
        PotionEffect now = p.getPotionEffect(PotionEffectType.NIGHT_VISION);
        if (now != null && now.getDuration() != PotionEffect.INFINITE_DURATION && now.getDuration() <= SIGHT_TICKS) {
            p.removePotionEffect(PotionEffectType.NIGHT_VISION);
        }
    }

    /** 每一格同一时间最多一种属性加成：先拿掉不是现在这种的，再补上现在这种。 */
    void refresh(Player p) {
        boolean off = off(p);
        for (Slot s : Slot.values()) {
            Meal m = off || left(p, s) <= 0 ? null : current(p, s);
            set(p, s, m == null ? null : m.kind());
        }
    }

    /** 关服、卸载时把加成拿掉；剩余时间还在。 */
    void remove(Player p) {
        for (Slot s : Slot.values()) {
            set(p, s, null);
        }
    }

    private void set(Player p, Slot s, Kind want) {
        for (String name : new String[]{"block_break_speed", "max_health", "luck", "movement_speed"}) {
            apply(p, key(s.mod), name, want != null && name.equals(want.attribute) ? want : null);
        }
    }

    private void apply(Player p, NamespacedKey mod, String attribute, Kind k) {
        Attribute type = Registry.ATTRIBUTE.get(NamespacedKey.minecraft(attribute));
        AttributeInstance in = type == null ? null : p.getAttribute(type);
        if (in == null) {
            return;
        }
        double amount = k == null ? 0 : k.amount;
        AttributeModifier now = in.getModifier(mod);
        if (now == null ? amount == 0 : now.getAmount() == amount) {
            return;
        }
        if (now != null) {
            in.removeModifier(mod);
        }
        if (amount != 0) {
            in.addTransientModifier(new AttributeModifier(mod, amount, k.op));
        }
        if (attribute.equals("max_health") && !p.isDead() && p.getHealth() > in.getValue()) {
            p.setHealth(in.getValue());
        }
    }

    boolean off(Player p) {
        Location l = p.getLocation();
        return plugin.getConfig().getStringList("disabled-worlds").contains(l.getWorld().getName())
                || plugin.getConfig().getStringList("disabled-regions").stream().anyMatch(s -> Text.inside(s, l));
    }
}
