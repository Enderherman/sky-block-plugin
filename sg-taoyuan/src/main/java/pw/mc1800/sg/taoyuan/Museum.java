package pw.mc1800.sg.taoyuan;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** 珍宝阁的万物图鉴：每种东西捐一件，全服一起点亮，图鉴上留名。 */
final class Museum {

    /** 生存里拿不到，或者拿到手就带着附加内容、说不清是哪一种的。 */
    private static final Set<String> OUT = Set.of("BEDROCK", "BARRIER", "LIGHT", "JIGSAW", "DEBUG_STICK", "KNOWLEDGE_BOOK", "END_PORTAL_FRAME",
            "REINFORCED_DEEPSLATE", "PETRIFIED_OAK_SLAB", "PLAYER_HEAD", "FARMLAND", "DIRT_PATH", "SPAWNER", "TRIAL_SPAWNER", "VAULT",
            "BUDDING_AMETHYST", "CHORUS_PLANT", "FROGSPAWN", "POTION", "SPLASH_POTION", "LINGERING_POTION", "TIPPED_ARROW", "ENCHANTED_BOOK",
            "WRITTEN_BOOK", "FILLED_MAP", "SUSPICIOUS_STEW", "GOAT_HORN", "OMINOUS_BOTTLE", "SUSPICIOUS_SAND", "SUSPICIOUS_GRAVEL",
            "FIREWORK_STAR", "BUNDLE");

    private final TaoyuanPlugin plugin;
    private final YamlConfiguration state;
    private final List<Material> all = new ArrayList<>();
    private final Set<Material> set = EnumSet.noneOf(Material.class);

    Museum(TaoyuanPlugin plugin, YamlConfiguration state) {
        this.plugin = plugin;
        this.state = state;
    }

    /** 第一次用到时才列清单，那时世界已经加载好。 */
    List<Material> all() {
        World w = plugin.world();
        if (all.isEmpty() && w != null) {
            for (Material m : Material.values()) {
                String n = m.name();
                if (!m.isLegacy() && m.isItem() && !m.isAir() && w.isEnabled(m.asItemType()) && !OUT.contains(n) && !n.contains("COMMAND_BLOCK")
                        && !n.startsWith("STRUCTURE_") && !n.startsWith("TEST_") && !n.startsWith("INFESTED_") && !n.endsWith("_SPAWN_EGG")
                        && !plugin.getConfig().getStringList("museum.exclude").contains(n)) {
                    all.add(m);
                    set.add(m);
                }
            }
        }
        return all;
    }

    boolean open() {
        return plugin.project().opened(plugin.getConfig().getString("museum.need-phase", "zhenbao"));
    }

    String donor(Material m) {
        return state.getString("museum.items." + m.name());
    }

    int lit() {
        ConfigurationSection s = state.getConfigurationSection("museum.items");
        return s == null ? 0 : s.getKeys(false).size();
    }

    int mine(Player p) {
        return state.getInt("museum.count." + p.getUniqueId());
    }

    private boolean wanted(ItemStack it) {
        String id = plugin.items().id(it);
        Material m = id == null || id.contains(":") ? null : Material.getMaterial(id);
        return m != null && set.contains(m) && donor(m) == null;
    }

    /** 背包里有几种是图鉴还没有的（不算快捷栏）。 */
    int ready(Player p) {
        all();
        Set<Material> s = EnumSet.noneOf(Material.class);
        ItemStack[] inv = p.getInventory().getStorageContents();
        for (int i = 9; i < inv.length; i++) {
            if (wanted(inv[i])) {
                s.add(inv[i].getType());
            }
        }
        return s.size();
    }

    /** 背包里图鉴还没有的，每种捐一件；快捷栏里的不动，免得把手上用的捐掉。 */
    void donate(Player p) {
        if (!open()) {
            return;
        }
        int before = lit();
        int total = all().size();
        List<Material> gave = new ArrayList<>();
        ItemStack[] inv = p.getInventory().getStorageContents();
        for (int i = 9; i < inv.length; i++) {
            if (wanted(inv[i])) {
                Material m = inv[i].getType();
                state.set("museum.items." + m.name(), p.getName());
                gave.add(m);
                inv[i].subtract();
            }
        }
        if (gave.isEmpty()) {
            p.sendMessage(Text.c("&6[珍宝阁] &7背包里没有图鉴还缺的东西。快捷栏里的不收，附过魔、改过名、用旧了的也不收。"));
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.8f);
            return;
        }
        p.getInventory().setStorageContents(inv);
        int had = mine(p);
        int now = had + gave.size();
        state.set("museum.count." + p.getUniqueId(), now);
        plugin.saveNow(); // 东西已经收走，马上落盘
        ConfigurationSection c = plugin.getConfig().getConfigurationSection("museum");
        long money = c.getLong("money", 50) * gave.size();
        plugin.deposit(p, money);
        Component line = Text.c("&6[珍宝阁] &f点亮了 ");
        for (int i = 0; i < Math.min(5, gave.size()); i++) {
            line = line.append(Text.c(i == 0 ? "&e" : "&f、&e").append(Text.name(gave.get(i))));
        }
        p.sendMessage(line.append(Text.c((gave.size() > 5 ? " &f等 " + gave.size() + " 种" : "") + "&f，得到 &6" + Text.num(money) + " 金币&f，你一共捐了 &e" + now + " &f种。")));
        p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.2f);
        int each = Math.max(1, c.getInt("personal-every", 20));
        for (int n = had / each; n < now / each; n++) {
            plugin.reward(p.getUniqueId(), c.getString("personal-command", ""));
        }
        int title = c.getInt("title-at", 60);
        if (had < title && now >= title) {
            plugin.reward(p.getUniqueId(), c.getString("title-command", ""));
        }
        // 全服每亮一成，技能经验加成一天
        int step = 10 * lit() / total;
        if (step > 10 * before / total) {
            plugin.project().addXp(c.getInt("step-xp-hours", 24));
            Bukkit.broadcast(Text.c("&6[珍宝阁] &f万物图鉴点亮了 &e" + step * 10 + "%&f！&a全服技能经验 +50%，再加 " + c.getInt("step-xp-hours", 24) + " 小时&f。"));
        }
    }

    ItemStack icon(Material m) {
        String by = donor(m);
        return by == null
                ? Text.icon(Material.GRAY_DYE, Text.c("&7").append(Text.name(m)), List.of(Text.c("&8还没有人捐")), false)
                : Text.icon(m, Text.c("&e").append(Text.name(m)), List.of(Text.c("&f由 &a" + by + " &f捐出")), false);
    }
}
