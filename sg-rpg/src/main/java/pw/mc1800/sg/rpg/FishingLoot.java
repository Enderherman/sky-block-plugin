package pw.mc1800.sg.rpg;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerFishEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/** 钓鱼时有小概率额外钓到刷怪战利品（gear.yml 的 fishing 段）。 */
final class FishingLoot implements Listener {

    record Entry(String id, double chance) {
    }

    private final RpgPlugin plugin;
    private boolean enabled;
    private Set<String> worlds = Set.of();
    private List<Entry> entries = List.of();
    private String message = "";
    private double luckBonus;

    FishingLoot(RpgPlugin plugin) {
        this.plugin = plugin;
    }

    void load(YamlConfiguration y) {
        ConfigurationSection s = y.getConfigurationSection("fishing");
        enabled = s != null && s.getBoolean("enabled", false);
        if (s == null) {
            entries = List.of();
            return;
        }
        worlds = new HashSet<>(s.getStringList("worlds"));
        message = s.getString("message", "");
        luckBonus = s.getDouble("luck-of-the-sea-bonus", 0);
        List<Entry> list = new ArrayList<>();
        ConfigurationSection d = s.getConfigurationSection("drops");
        if (d != null) {
            for (String k : d.getKeys(false)) {
                list.add(new Entry(k, d.getDouble(k)));
            }
        }
        entries = List.copyOf(list);
    }

    int size() {
        return enabled ? entries.size() : 0;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent e) {
        if (!enabled || e.getState() != PlayerFishEvent.State.CAUGHT_FISH) {
            return;
        }
        Player p = e.getPlayer();
        if (!worlds.isEmpty() && !worlds.contains(p.getWorld().getName())) {
            return;
        }
        // 海之眷顾：每级概率 ×(1 + luckBonus)
        org.bukkit.inventory.ItemStack rod = p.getInventory().getItemInMainHand();
        if (rod.getType() != org.bukkit.Material.FISHING_ROD) {
            rod = p.getInventory().getItemInOffHand();
        }
        int luck = rod.getType() == org.bukkit.Material.FISHING_ROD
                ? rod.getEnchantmentLevel(org.bukkit.enchantments.Enchantment.LUCK_OF_THE_SEA) : 0;
        double mult = (1 + luckBonus * luck) * plugin.abilities().fishLootMultiplier(p);
        // 每次上钩最多额外给一样：按表依次掷骰
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (Entry en : entries) {
            if (r.nextDouble() < en.chance() * mult) {
                if (GearItems.giveMythic(p, en.id(), 1)) {
                    plugin.sendActionBar(p, message.replace("<item>",
                            plugin.gear().materialName(en.id()).replaceAll("&[0-9a-fk-orA-FK-OR]", "")));
                }
                return;
            }
        }
    }
}
