package pw.mc1800.sg.carry;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class CarryListener implements Listener {

    /** ClickMobs 写在物品上的标记。 */
    private static final NamespacedKey CM_ENTITY = new NamespacedKey("clickmobs", "entity");
    private static final NamespacedKey CM_TYPE = new NamespacedKey("clickmobs", "type");
    private static final NamespacedKey CM_NBT = new NamespacedKey("clickmobs", "nbt");

    private static final Set<CreatureSpawnEvent.SpawnReason> PLAYER_SPAWNS = Set.of(CreatureSpawnEvent.SpawnReason.BREEDING,
            CreatureSpawnEvent.SpawnReason.EGG, CreatureSpawnEvent.SpawnReason.SPAWNER_EGG, CreatureSpawnEvent.SpawnReason.DISPENSE_EGG);

    private final CarryPlugin plugin;
    private final Map<UUID, Long> lastMsg = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastFull = new ConcurrentHashMap<>();
    private Method mythicInst;
    private boolean mythicTried;

    CarryListener(CarryPlugin plugin) {
        this.plugin = plugin;
    }

    /** ClickMobs 会尝试抱的情况：主手、蹲下、空手、点的是非玩家生物。 */
    private static boolean isPickupAttempt(PlayerInteractEntityEvent e) {
        return e.getHand() == EquipmentSlot.HAND
                && e.getPlayer().isSneaking()
                && e.getPlayer().getInventory().getItemInMainHand().getType().isAir()
                && e.getRightClicked() instanceof LivingEntity
                && !(e.getRightClicked() instanceof HumanEntity);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPickup(PlayerInteractEntityEvent e) {
        if (!isPickupAttempt(e)) {
            return;
        }
        Player p = e.getPlayer();
        Entity target = e.getRightClicked();
        if (isMythic(target)) {
            e.setCancelled(true);
            tell(p, plugin.settings().mythicDenied());
            return;
        }
        if (p.hasPermission("sg.carry.bypass")) {
            return;
        }
        if (!plugin.settings().worldAllowed(target.getWorld().getName())) {
            e.setCancelled(true);
            tell(p, plugin.settings().worldDenied());
            return;
        }
        if (plugin.settings().plotWorld(target.getWorld().getName())) {
            if (!Bukkit.getPluginManager().isPluginEnabled("PlotSquared") || !PlotHook.canCarry(p, target.getLocation())) {
                e.setCancelled(true);
                tell(p, plugin.settings().plotDenied());
            }
            return;
        }
        if (plugin.settings().residenceWorld(target.getWorld().getName())) {
            if (!ResidenceHook.canCarry(plugin, p, target.getLocation())) {
                e.setCancelled(true);
                tell(p, plugin.settings().residenceDenied());
            }
            return;
        }
        if (BentoBoxHook.hooked() && BentoBoxHook.isGameWorld(target.getLocation())) {
            BentoBoxHook.check(e, p, target.getLocation());
        }
        // 公会世界：SG-Guild 在 LOW 已按公会成员拦截外人
    }

    /** ClickMobs 抱起成功后（事件被它取消、生物已移除），把物品名换成中文。 */
    @EventHandler(priority = EventPriority.MONITOR)
    public void afterPickup(PlayerInteractEntityEvent e) {
        if (!e.isCancelled() || !isPickupAttempt(e) || e.getRightClicked().isValid()) {
            return;
        }
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline()) {
                return;
            }
            ItemStack hand = p.getInventory().getItemInMainHand();
            Component name = mobName(hand);
            if (name == null) {
                return;
            }
            if (plugin.settings().chineseNames()) {
                rename(hand, name);
                p.getInventory().setItemInMainHand(hand);
            }
            p.sendActionBar(CarrySettings.msg(plugin.settings().pickedUp(), name));
        });
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (!isMobItem(e.getItemInHand()) || e.getPlayer().hasPermission("sg.carry.bypass")) {
            return;
        }
        String world = e.getBlock().getWorld().getName();
        if (!plugin.settings().worldAllowed(world)) {
            e.setCancelled(true);
            tell(e.getPlayer(), plugin.settings().placeDenied());
            return;
        }
        if (plugin.settings().plotWorld(world)) {
            if (!Bukkit.getPluginManager().isPluginEnabled("PlotSquared") || !PlotHook.canCarry(e.getPlayer(), e.getBlock().getLocation())) {
                e.setCancelled(true);
                tell(e.getPlayer(), plugin.settings().plotDenied());
                return;
            }
            // 地皮满了还放的话，PlotSquared 会取消生成，但物品已经用掉，生物就没了，所以先拦下
            int cap = plotCap(world, mobType(e.getItemInHand()), e.getBlock().getLocation());
            if (cap >= 0) {
                e.setCancelled(true);
                tellFull(e.getPlayer(), cap);
            }
            return;
        }
        if (plugin.settings().residenceWorld(world) && !ResidenceHook.canCarry(plugin, e.getPlayer(), e.getBlock().getLocation())) {
            e.setCancelled(true);
            tell(e.getPlayer(), plugin.settings().residenceDenied());
        }
        // 岛上/公会地由 BentoBox「放置方块」和 SG-Guild 建造权限管
    }

    /** 发射器也能放出抱着的生物：不许抱、放的世界一律不行，免得绕过上面的检查。 */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDispense(org.bukkit.event.block.BlockDispenseEvent e) {
        if (!isMobItem(e.getItem())) {
            return;
        }
        Location loc = e.getBlock().getLocation();
        String world = loc.getWorld().getName();
        if (!plugin.settings().worldAllowed(world)) {
            e.setCancelled(true);
            return;
        }
        int cap = plotCap(world, mobType(e.getItem()), loc);
        if (cap >= 0) {
            e.setCancelled(true);
            loc.getNearbyPlayers(8).forEach(p -> tellFull(p, cap));
        }
    }

    /** 地皮满了时 PlotSquared 拦下繁殖、刷怪蛋不会出声，这里告诉旁边的人。 */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onCapBlocked(CreatureSpawnEvent e) {
        if (!e.isCancelled() || !PLAYER_SPAWNS.contains(e.getSpawnReason())) {
            return;
        }
        Location loc = e.getLocation();
        int cap = plotCap(loc.getWorld().getName(), e.getEntityType(), loc);
        if (cap >= 0) {
            loc.getNearbyPlayers(8).forEach(p -> tellFull(p, cap));
        }
    }

    // ---------- 工具 ----------

    private int plotCap(String world, EntityType type, Location loc) {
        if (type == null || !plugin.settings().plotWorld(world) || !Bukkit.getPluginManager().isPluginEnabled("PlotSquared")) {
            return -1;
        }
        return PlotHook.fullCap(type, loc);
    }

    /** 发聊天框：动作栏被 AuraSkills 占着。 */
    private void tellFull(Player p, int cap) {
        long now = System.currentTimeMillis();
        Long last = lastFull.get(p.getUniqueId());
        if (last == null || now - last >= 5000) {
            lastFull.put(p.getUniqueId(), now);
            p.sendMessage(CarrySettings.full(plugin.settings().plotFull(), cap));
        }
    }

    private static EntityType mobType(ItemStack item) {
        String name = item.getItemMeta().getPersistentDataContainer().get(CM_TYPE, PersistentDataType.STRING);
        try {
            return name == null ? null : EntityType.valueOf(name);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    static boolean isMobItem(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer().has(CM_ENTITY, PersistentDataType.BOOLEAN);
    }

    /** 中文生物名（客户端翻译）；被命名牌命名过、或带乘客的不改，返回 null。 */
    private static Component mobName(ItemStack item) {
        if (!isMobItem(item)) {
            return null;
        }
        ItemMeta meta = item.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        String typeName = pdc.get(CM_TYPE, PersistentDataType.STRING);
        if (typeName == null) {
            return null;
        }
        EntityType type;
        try {
            type = EntityType.valueOf(typeName);
        } catch (IllegalArgumentException ex) {
            return null;
        }
        Component dn = meta.displayName();
        String old = dn == null ? "" : net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(dn);
        if (old.startsWith("\"") || old.contains("(+")) {
            return null; // 有自定义名字或叠了乘客，保留原名
        }
        Component base = Component.translatable(type.translationKey());
        String nbt = pdc.get(CM_NBT, PersistentDataType.STRING);
        boolean baby = old.startsWith("幼年") || (nbt != null && nbt.matches("(?s).*\\bAge:\\s*-\\d.*"));
        return baby ? Component.text("幼年").append(base) : base;
    }

    private static void rename(ItemStack item, Component name) {
        ItemMeta meta = item.getItemMeta();
        meta.displayName(name.colorIfAbsent(NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
        item.setItemMeta(meta);
    }

    private boolean isMythic(Entity en) {
        for (NamespacedKey k : en.getPersistentDataContainer().getKeys()) {
            if (k.getNamespace().equals("mythicmobs")) {
                return true;
            }
        }
        if (!Bukkit.getPluginManager().isPluginEnabled("MythicMobs")) {
            return false;
        }
        try {
            if (!mythicTried) {
                mythicTried = true;
                mythicInst = Class.forName("io.lumine.mythic.bukkit.MythicBukkit").getMethod("inst");
            }
            if (mythicInst == null) {
                return false;
            }
            Object inst = mythicInst.invoke(null);
            Object mobManager = inst.getClass().getMethod("getMobManager").invoke(inst);
            Object r = mobManager.getClass().getMethod("isMythicMob", Entity.class).invoke(mobManager, en);
            return Boolean.TRUE.equals(r);
        } catch (ReflectiveOperationException | LinkageError ex) {
            return false;
        }
    }

    private void tell(Player p, String msg) {
        long now = System.currentTimeMillis();
        Long last = lastMsg.get(p.getUniqueId());
        if (last != null && now - last < 1500) {
            return;
        }
        lastMsg.put(p.getUniqueId(), now);
        p.sendActionBar(CarrySettings.msg(msg));
    }
}
