package pw.mc1800.sg.quest;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Statistic;
import org.bukkit.advancement.Advancement;
import org.bukkit.advancement.AdvancementProgress;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 一个完成条件。type：
 * stat（原版统计，可带 materials / entities 求和，scale 显示时除以几）、advancement（原版进度）、
 * advancement-criteria（进度里完成了几个条目，如走过的群系）、placeholder（PAPI 数值 ≥ min）、
 * plots（拥有地皮块数）、respawn-world（床/锚设在某世界）、world（去过某世界）、structure（进过某结构）、
 * depth（到过 y ≤ 某值）、level（经验等级）、item（背包里有，take: true 时交掉）、
 * command（用过某指令，key 或 keys 列表，不带斜杠；可以带一个子指令，如 pm buy）；placeholder 带 value 时按文字相等判断（如 "true"）
 */
final class Cond {

    /** 任务里用到的「指令 子指令」，QuestPlugin 只记这些，不把玩家打过的每个子指令都存下来 */
    static final Set<String> SUB_COMMANDS = new HashSet<>();

    final String type;
    final String text;
    final long min;
    final long scale;
    final String key;
    final Statistic stat;
    final List<Material> materials = new ArrayList<>();
    final List<EntityType> entities = new ArrayList<>();
    final Material item;
    final boolean take;
    final String value;
    final List<String> keys = new ArrayList<>();

    Cond(ConfigurationSection s) {
        type = s.getString("type", "stat").toLowerCase(Locale.ROOT);
        text = s.getString("text", type);
        min = s.getLong("min", s.getLong("amount", 1));
        scale = Math.max(1, s.getLong("scale", 1));
        key = s.getString("key", s.getString("placeholder", s.getString("world", "")));
        Statistic st = null;
        if (s.contains("statistic")) {
            try {
                st = Statistic.valueOf(s.getString("statistic").toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                Bukkit.getLogger().warning("[SG-Quest] 未知统计 " + s.getString("statistic"));
            }
        }
        stat = st;
        for (String m : s.getStringList("materials")) {
            Material mm = Material.matchMaterial(m);
            if (mm != null) {
                materials.add(mm);
            } else {
                Bukkit.getLogger().warning("[SG-Quest] 未知物品 " + m);
            }
        }
        for (String e : s.getStringList("entities")) {
            try {
                entities.add(EntityType.valueOf(e.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ex) {
                Bukkit.getLogger().warning("[SG-Quest] 未知生物 " + e);
            }
        }
        item = Text.mat(s.getString("material"), null);
        take = s.getBoolean("take", false);
        value = s.getString("value");
        for (String k : s.getStringList("keys")) {
            keys.add(k.toLowerCase(Locale.ROOT));
        }
        if (keys.isEmpty() && !key.isEmpty()) {
            keys.add(key.toLowerCase(Locale.ROOT));
        }
        if (type.equals("command")) {
            keys.stream().filter(k -> k.contains(" ")).forEach(SUB_COMMANDS::add);
        }
        if (type.equals("structure") && !Structures.known(key)) {
            Bukkit.getLogger().warning("[SG-Quest] 没有这种结构 " + key + "（" + text + "）");
        }
        if (type.startsWith("advancement") && adv(key) == null) {
            Bukkit.getLogger().warning("[SG-Quest] 没有这个进度 " + key + "（" + text + "）");
        }
    }

    /** 当前进度（≥ need 即完成）。 */
    long current(QuestPlugin pl, Player p, PData d) {
        switch (type) {
            case "stat": {
                if (stat == null) {
                    return 0;
                }
                long sum = 0;
                if (!materials.isEmpty()) {
                    for (Material m : materials) {
                        sum += p.getStatistic(stat, m);
                    }
                } else if (!entities.isEmpty()) {
                    for (EntityType e : entities) {
                        sum += p.getStatistic(stat, e);
                    }
                } else {
                    sum = p.getStatistic(stat);
                }
                return sum;
            }
            case "advancement": {
                Advancement a = adv(key);
                return a != null && p.getAdvancementProgress(a).isDone() ? 1 : 0;
            }
            case "advancement-criteria": {
                Advancement a = adv(key);
                if (a == null) {
                    return 0;
                }
                AdvancementProgress ap = p.getAdvancementProgress(a);
                return ap.getAwardedCriteria().size();
            }
            case "placeholder":
                if (value != null) {
                    return pl.papiText(p, key).equalsIgnoreCase(value) ? 1 : 0;
                }
                return pl.papiNumber(p, key);
            case "command": {
                for (String k : keys) {
                    if (d.commands.contains(k)) {
                        return 1;
                    }
                }
                return 0;
            }
            case "plots":
                return pl.plotCount(p);
            case "respawn-world": {
                Location r = p.getPotentialRespawnLocation();
                return r != null && r.getWorld() != null && r.getWorld().getName().equalsIgnoreCase(key) ? 1 : 0;
            }
            case "world":
                return d.worlds.contains(key.toLowerCase(Locale.ROOT)) ? 1 : 0;
            case "structure":
                return Structures.any(key, d.structures) ? 1 : 0;
            case "depth":
                return d.lowestY <= min ? 1 : 0;
            case "level":
                return p.getLevel();
            case "item": {
                long n = 0;
                for (Material m : itemList()) {
                    n += count(p, m);
                }
                return n;
            }
            default:
                return 0;
        }
    }

    /** item 条件要的物品：material 或 materials（几种都算，比如各种原木）。 */
    List<Material> itemList() {
        return item != null ? List.of(item) : materials;
    }

    void take(Player p) {
        long left = min;
        for (Material m : itemList()) {
            int have = count(p, m);
            int t = (int) Math.min(left, have);
            if (t > 0) {
                takeItems(p, m, t);
                left -= t;
            }
        }
    }

    long need() {
        switch (type) {
            case "advancement", "respawn-world", "world", "structure", "depth", "command":
                return 1;
            case "placeholder":
                return value != null ? 1 : min;
            default:
                return min;
        }
    }

    boolean met(QuestPlugin pl, Player p, PData d) {
        return current(pl, p, d) >= need();
    }

    String line(QuestPlugin pl, Player p, PData d) {
        long cur = current(pl, p, d);
        long need = need();
        boolean ok = cur >= need;
        String mark = ok ? "&a✔ " : "&c✘ ";
        if (need == 1 && !type.equals("item") && !type.equals("plots") && !type.equals("stat")
                && !(type.equals("placeholder") && value == null) && !type.equals("level")) {
            return mark + "&f" + text;
        }
        long shown = Math.min(cur, need);
        return mark + "&f" + text + " &7(" + (ok ? "&a" : "&e") + Text.num(shown / scale) + "&7/" + Text.num(need / scale) + ")";
    }

    static Advancement adv(String k) {
        NamespacedKey nk = NamespacedKey.fromString(k);
        return nk == null ? null : Bukkit.getAdvancement(nk);
    }

    static int count(Player p, Material m) {
        int n = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) {
            if (it != null && it.getType() == m && plain(it)) {
                n += it.getAmount();
            }
        }
        return n;
    }

    /** 只收没改名、没附魔、没说明的普通物品（防止把神器/兑换装备交掉）。 */
    static boolean plain(ItemStack it) {
        if (!it.hasItemMeta()) {
            return true;
        }
        var m = it.getItemMeta();
        return !m.hasDisplayName() && !m.hasLore() && !m.hasEnchants() && m.getPersistentDataContainer().isEmpty();
    }

    static void takeItems(Player p, Material m, int amount) {
        ItemStack[] inv = p.getInventory().getStorageContents();
        for (int i = 0; i < inv.length && amount > 0; i++) {
            ItemStack it = inv[i];
            if (it == null || it.getType() != m || !plain(it)) {
                continue;
            }
            int t = Math.min(amount, it.getAmount());
            it.setAmount(it.getAmount() - t);
            amount -= t;
            inv[i] = it.getAmount() <= 0 ? null : it;
        }
        p.getInventory().setStorageContents(inv);
    }
}
