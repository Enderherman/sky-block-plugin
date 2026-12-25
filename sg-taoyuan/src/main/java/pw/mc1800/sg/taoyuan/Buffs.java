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

import java.util.List;

/** 菜的加成。剩余时间存在玩家身上，只在在线时走；演武场和深渊之塔里不生效，时间也停着。 */
final class Buffs {

    enum Kind {
        FARM("种田", null, 0, null),
        MINE("挖矿", "block_break_speed", 0.4, AttributeModifier.Operation.ADD_SCALAR),
        HEART("加血", "max_health", 8, AttributeModifier.Operation.ADD_NUMBER),
        FISH("钓鱼", "luck", 2, AttributeModifier.Operation.ADD_NUMBER),
        ROAD("赶路", "movement_speed", 0.2, AttributeModifier.Operation.ADD_SCALAR);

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

    private final TaoyuanPlugin plugin;
    private final NamespacedKey dishKey;
    private final NamespacedKey leftKey;
    private final NamespacedKey modKey;

    Buffs(TaoyuanPlugin plugin) {
        this.plugin = plugin;
        dishKey = new NamespacedKey(plugin, "dish");
        leftKey = new NamespacedKey(plugin, "left");
        modKey = new NamespacedKey(plugin, "dish_buff");
    }

    void eat(Player p, Dish d) {
        PersistentDataContainer c = p.getPersistentDataContainer();
        c.set(dishKey, PersistentDataType.STRING, d.id());
        c.set(leftKey, PersistentDataType.INTEGER, d.seconds());
        refresh(p);
        p.sendMessage(Text.c("&6[食肆] &f吃了 " + d.name() + "&f：" + plugin.effect(d.kind()) + "&f，管 &e" + Text.minutes(d.seconds()) + "&f。"));
        if (off(p)) {
            p.sendMessage(Text.c("&7演武场和深渊之塔里不生效，出去以后才开始算时间。"));
        }
    }

    Dish current(Player p) {
        String id = p.getPersistentDataContainer().get(dishKey, PersistentDataType.STRING);
        return id == null ? null : plugin.dishes().get(id);
    }

    int left(Player p) {
        return p.getPersistentDataContainer().getOrDefault(leftKey, PersistentDataType.INTEGER, 0);
    }

    boolean active(Player p, Kind k) {
        Dish d = current(p);
        return d != null && d.kind() == k && left(p) > 0 && !off(p);
    }

    /** 每秒一次。 */
    void tick(Player p) {
        Dish d = current(p);
        if (d != null && !off(p) && !p.isDead()) {
            int left = left(p) - 1;
            if (left <= 0) {
                clear(p);
                p.sendMessage(Text.c("&6[食肆] &7" + d.name() + " &7的效果过去了。"));
            } else {
                p.getPersistentDataContainer().set(leftKey, PersistentDataType.INTEGER, left);
                if (left == 300) {
                    p.sendMessage(Text.c("&6[食肆] &7" + d.name() + " &7的效果还剩 5 分钟。"));
                }
            }
        }
        refresh(p);
    }

    void clear(Player p) {
        p.getPersistentDataContainer().remove(dishKey);
        p.getPersistentDataContainer().remove(leftKey);
        refresh(p);
    }

    void refresh(Player p) {
        for (Kind k : Kind.values()) {
            if (k.attribute != null) {
                apply(p, k, active(p, k) ? k.amount : 0);
            }
        }
    }

    /** 关服、卸载时把加成拿掉；剩余时间还在。 */
    void remove(Player p) {
        for (Kind k : Kind.values()) {
            if (k.attribute != null) {
                apply(p, k, 0);
            }
        }
    }

    private void apply(Player p, Kind k, double amount) {
        Attribute type = Registry.ATTRIBUTE.get(NamespacedKey.minecraft(k.attribute));
        AttributeInstance in = type == null ? null : p.getAttribute(type);
        if (in == null) {
            return;
        }
        AttributeModifier now = in.getModifier(modKey);
        if (now == null ? amount == 0 : now.getAmount() == amount) {
            return;
        }
        if (now != null) {
            in.removeModifier(modKey);
        }
        if (amount != 0) {
            in.addTransientModifier(new AttributeModifier(modKey, amount, k.op));
        }
        if (k == Kind.HEART && !p.isDead() && p.getHealth() > in.getValue()) {
            p.setHealth(in.getValue());
        }
    }

    boolean off(Player p) {
        Location l = p.getLocation();
        String w = l.getWorld().getName();
        if (plugin.getConfig().getStringList("disabled-worlds").contains(w)) {
            return true;
        }
        List<String> regions = plugin.getConfig().getStringList("disabled-regions");
        for (String s : regions) { // 世界 x1 z1 x2 z2
            String[] a = s.trim().split("\\s+");
            if (a.length == 5 && a[0].equals(w) && l.getX() >= Double.parseDouble(a[1]) && l.getZ() >= Double.parseDouble(a[2])
                    && l.getX() < Double.parseDouble(a[3]) + 1 && l.getZ() < Double.parseDouble(a[4]) + 1) {
                return true;
            }
        }
        return false;
    }
}
