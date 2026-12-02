package pw.mc1800.sg.hub;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

/**
 * 菜单物品（如时钟）：右键打开菜单；进服自动发；不能丢、死亡不掉；丢了用 /sghub menuitem <玩家> 补发（背包里有就不发）。
 * 和大厅道具分开，用于各区。
 */
final class MenuItem implements Listener {

    private final HubPlugin plugin;
    private final NamespacedKey key;

    private volatile boolean enabled;
    private volatile int slot;
    private volatile Material material = Material.CLOCK;
    private volatile String name = "";
    private volatile List<String> lore = List.of();
    private volatile String command = "";
    private volatile boolean giveOnJoin;
    private volatile boolean keepOnDeath;
    private volatile boolean noDrop;

    MenuItem(HubPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "menu_item");
    }

    void load(ConfigurationSection root) {
        ConfigurationSection c = root.getConfigurationSection("menu-item");
        enabled = c != null && c.getBoolean("enabled", false);
        if (c == null) {
            return;
        }
        slot = Math.max(0, Math.min(35, c.getInt("slot", 8)));
        Material m = Material.matchMaterial(c.getString("material", "CLOCK"));
        if (m == null || !m.isItem()) {
            plugin.getLogger().warning("menu-item.material 不认识，改用 CLOCK");
            m = Material.CLOCK;
        }
        material = m;
        name = c.getString("name", "&e&l菜单 &7(右键)");
        lore = List.copyOf(c.getStringList("lore"));
        command = HubSettings.stripSlash(c.getString("command", "caidan"));
        giveOnJoin = c.getBoolean("give-on-join", true);
        keepOnDeath = c.getBoolean("keep-on-death", true);
        noDrop = c.getBoolean("no-drop", true);
    }

    boolean enabled() {
        return enabled;
    }

    boolean isMenuItem(ItemStack stack) {
        return stack != null && stack.hasItemMeta()
                && stack.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    private boolean has(Player p) {
        PlayerInventory inv = p.getInventory();
        for (ItemStack s : inv.getContents()) {
            if (isMenuItem(s)) {
                return true;
            }
        }
        return isMenuItem(p.getItemOnCursor());
    }

    /** 背包里没有就发一个；返回是否发了。 */
    boolean give(Player p) {
        if (!enabled || has(p)) {
            return false;
        }
        ItemStack stack = build(p);
        PlayerInventory inv = p.getInventory();
        ItemStack inSlot = inv.getItem(slot);
        if (inSlot == null || inSlot.getType().isAir()) {
            inv.setItem(slot, stack);
        } else {
            // 指定格被占了就放别处；背包满了掉在脚下
            inv.addItem(stack).values().forEach(left -> p.getWorld().dropItem(p.getLocation(), left));
        }
        return true;
    }

    private ItemStack build(Player p) {
        ItemStack stack = new ItemStack(material);
        stack.editMeta(meta -> {
            meta.displayName(noItalic(Text.of(p, name)));
            if (!lore.isEmpty()) {
                List<Component> lines = new ArrayList<>();
                for (String l : lore) {
                    lines.add(noItalic(Text.of(p, l)));
                }
                meta.lore(lines);
            }
            meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        });
        return stack;
    }

    private static Component noItalic(Component c) {
        return c.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        if (enabled && giveOnJoin) {
            give(e.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent e) {
        if (!enabled) {
            return;
        }
        Action a = e.getAction();
        if ((a != Action.RIGHT_CLICK_AIR && a != Action.RIGHT_CLICK_BLOCK) || !isMenuItem(e.getItem())) {
            return;
        }
        e.setCancelled(true);
        if (!command.isEmpty()) {
            e.getPlayer().performCommand(command);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (enabled && noDrop && isMenuItem(e.getItemDrop().getItemStack())) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        if (enabled && keepOnDeath) {
            e.getDrops().removeIf(this::isMenuItem);
        }
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        if (enabled && keepOnDeath) {
            Player p = e.getPlayer();
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (p.isOnline()) {
                    give(p);
                }
            });
        }
    }
}
