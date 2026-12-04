package pw.mc1800.sg.hub;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

/** 大厅模式：出生点、防虚空、不掉血不饿、保护方块、锁背包、右键道具开菜单。 */
final class LobbyListener implements Listener {

    private static final String BUILD = "sg.hub.build";

    private final HubPlugin plugin;
    private final NamespacedKey itemKey;

    LobbyListener(HubPlugin plugin) {
        this.plugin = plugin;
        this.itemKey = new NamespacedKey(plugin, "item");
    }

    private HubSettings.Lobby lobby() {
        return plugin.settings().lobby();
    }

    private static boolean builder(Player p) {
        return p.hasPermission(BUILD);
    }

    private static Location spawn(Player p) {
        Location l = p.getWorld().getSpawnLocation();
        if (l.getX() == l.getBlockX() && l.getZ() == l.getBlockZ()) {
            l.add(0.5, 0, 0.5);
        }
        return l;
    }

    // ---------- 进服 ----------

    @EventHandler(priority = EventPriority.NORMAL)
    public void onJoin(PlayerJoinEvent e) {
        HubSettings.Lobby l = lobby();
        if (!l.enabled()) {
            return;
        }
        Player p = e.getPlayer();
        if (l.teleportOnJoin()) {
            p.teleport(spawn(p));
        }
        if (l.gamemode() != null && !builder(p)) {
            p.setGameMode(l.gamemode());
        }
        if (l.noHunger()) {
            p.setFoodLevel(20);
            p.setSaturation(20f);
        }
        giveItems(p);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        if (lobby().enabled()) {
            e.setRespawnLocation(spawn(e.getPlayer()));
            plugin.getServer().getScheduler().runTask(plugin, () -> giveItems(e.getPlayer()));
        }
    }

    void giveItems(Player p) {
        HubSettings.Lobby l = lobby();
        PlayerInventory inv = p.getInventory();
        if (l.clearOnJoin()) {
            inv.clear();
        }
        for (HubSettings.HubItem it : l.items()) {
            inv.setItem(it.slot(), build(p, it));
        }
    }

    private ItemStack build(Player p, HubSettings.HubItem it) {
        ItemStack stack = new ItemStack(it.material());
        stack.editMeta(meta -> {
            meta.displayName(noItalic(Text.of(p, it.name())));
            if (!it.lore().isEmpty()) {
                List<Component> lore = new ArrayList<>();
                for (String line : it.lore()) {
                    lore.add(noItalic(Text.of(p, line)));
                }
                meta.lore(lore);
            }
            meta.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, it.id());
        });
        return stack;
    }

    private static Component noItalic(Component c) {
        return c.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    private HubSettings.HubItem itemOf(ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) {
            return null;
        }
        String id = stack.getItemMeta().getPersistentDataContainer().get(itemKey, PersistentDataType.STRING);
        if (id == null) {
            return null;
        }
        for (HubSettings.HubItem it : lobby().items()) {
            if (it.id().equals(id)) {
                return it;
            }
        }
        return null;
    }

    // ---------- 道具右键 ----------

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (!lobby().enabled()) {
            return;
        }
        Action a = e.getAction();
        if (a != Action.RIGHT_CLICK_AIR && a != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        HubSettings.HubItem it = itemOf(e.getItem());
        if (it == null) {
            return;
        }
        e.setCancelled(true);
        String cmd = HubSettings.stripSlash(it.command());
        if (!cmd.isEmpty()) {
            e.getPlayer().performCommand(cmd);
        }
    }

    // ---------- 保护 ----------

    /** 不让普通玩家和方块交互（门、按钮、箱子、压力板等）；手里的道具照样能用。 */
    @EventHandler(priority = EventPriority.LOW)
    public void onUseBlock(PlayerInteractEvent e) {
        if (!lobby().enabled() || !lobby().protectInteract() || builder(e.getPlayer()) || e.getClickedBlock() == null) {
            return;
        }
        if (e.getAction() == Action.PHYSICAL) {
            // 压力板放行（大厅地上的金质压力板，普通玩家跑过也能踩响），其它踩踏（耕地、绊线等）照样拦
            if (plugin.getConfig().getBoolean("lobby.allow-pressure-plates", true)
                    && e.getClickedBlock().getType().name().endsWith("_PRESSURE_PLATE")) {
                return;
            }
            e.setCancelled(true);
        } else {
            e.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onUseEntity(org.bukkit.event.player.PlayerInteractEntityEvent e) {
        if (lobby().enabled() && lobby().protectInteract() && !builder(e.getPlayer())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onArmorStand(org.bukkit.event.player.PlayerArmorStandManipulateEvent e) {
        if (lobby().enabled() && lobby().protectInteract() && !builder(e.getPlayer())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onHangingBreak(org.bukkit.event.hanging.HangingBreakByEntityEvent e) {
        if (lobby().enabled() && lobby().protectBlocks() && e.getRemover() instanceof Player p && !builder(p)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onHitEntity(org.bukkit.event.entity.EntityDamageByEntityEvent e) {
        if (lobby().enabled() && lobby().protectBlocks() && e.getDamager() instanceof Player p && !builder(p)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (lobby().enabled() && lobby().noDamage() && e.getEntity() instanceof Player) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onFood(FoodLevelChangeEvent e) {
        if (lobby().enabled() && lobby().noHunger()) {
            e.setCancelled(true);
            e.getEntity().setFoodLevel(20);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        HubSettings.Lobby l = lobby();
        if (l.enabled() && e.getTo().getY() < l.voidY()) {
            Player p = e.getPlayer();
            p.setFallDistance(0);
            e.setTo(spawn(p));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (lobby().enabled() && lobby().protectBlocks() && !builder(e.getPlayer())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (lobby().enabled() && lobby().protectBlocks() && !builder(e.getPlayer())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (lobby().enabled() && lobby().lockInventory() && !builder(e.getPlayer())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        // 只锁玩家自己的背包；菜单（zMenu 等）的点击由菜单插件自己处理
        if (lobby().enabled() && lobby().lockInventory() && e.getWhoClicked() instanceof Player p && !builder(p)
                && (e.getClickedInventory() instanceof PlayerInventory || e.getClick().isShiftClick()
                || e.getClick() == org.bukkit.event.inventory.ClickType.NUMBER_KEY
                || e.getClick() == org.bukkit.event.inventory.ClickType.SWAP_OFFHAND)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrag(InventoryDragEvent e) {
        if (lobby().enabled() && lobby().lockInventory() && e.getWhoClicked() instanceof Player p && !builder(p)
                && e.getView().getBottomInventory() instanceof PlayerInventory) {
            int top = e.getView().getTopInventory().getSize();
            for (int raw : e.getRawSlots()) {
                if (raw >= top) {
                    e.setCancelled(true);
                    return;
                }
            }
        }
    }

    // 普通 F 键：大厅里不让把道具换到副手（Shift+F 由 CommonListener 先处理并取消）
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (lobby().enabled() && lobby().lockInventory() && !builder(e.getPlayer())) {
            e.setCancelled(true);
        }
    }
}
