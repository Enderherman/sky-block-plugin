package pw.mc1800.sg.guild;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Openable;
import org.bukkit.block.data.Powerable;
import org.bukkit.entity.Enderman;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Ravager;
import org.bukkit.entity.Silverfish;
import org.bukkit.entity.Wither;
import org.bukkit.entity.EnderDragon;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketEntityEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.event.vehicle.VehicleEnterEvent;
import org.bukkit.inventory.ItemStack;
import pw.mc1800.sg.guild.land.Access;
import pw.mc1800.sg.guild.model.Land;
import pw.mc1800.sg.guild.model.Member;
import pw.mc1800.sg.guild.model.Role;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 公会世界的保护（只在 land.world 这个世界生效）：
 * 公会地内按职位放行，外人和地外一律不能动；阻止爆炸、活塞/液体越界、火蔓延、末影人搬方块等。
 */
final class ProtectionListener implements Listener {

    private final GuildPlugin plugin;
    /** 同一玩家的拒绝提示限频，避免刷屏。 */
    private final Map<UUID, Long> lastDenyMessage = new ConcurrentHashMap<>();

    ProtectionListener(GuildPlugin plugin) {
        this.plugin = plugin;
    }

    private boolean isGuildWorld(World w) {
        return w != null && w.getName().equals(plugin.settings().worldName());
    }

    private GuildManager gm() {
        return plugin.manager();
    }

    /** 核心判断：玩家能不能在这个位置做这件事。 */
    boolean allowed(Player p, Location loc, Access access) {
        if (!isGuildWorld(loc.getWorld()) || p.hasPermission("sg.guild.bypass")) {
            return true;
        }
        Land land = gm().landAt(loc);
        if (land == null || land.frozen()) {
            return false;
        }
        Member m = gm().member(p.getUniqueId());
        if (m == null || m.guildId() != land.guildId()) {
            return access == Access.DOOR && plugin.settings().outsiderUseDoors();
        }
        if (access == Access.BUILD && m.role() == Role.MEMBER) {
            var g = gm().guild(m.guildId());
            return g != null && g.memberBuild();
        }
        return true;
    }

    private void check(Player p, Location loc, Access access, Cancellable event) {
        if (!allowed(p, loc, access)) {
            event.setCancelled(true);
            deny(p, loc);
        }
    }

    private void deny(Player p, Location loc) {
        long now = System.currentTimeMillis();
        Long last = lastDenyMessage.get(p.getUniqueId());
        if (last != null && now - last < 2000) {
            return;
        }
        lastDenyMessage.put(p.getUniqueId(), now);
        Land land = gm().landAt(loc);
        plugin.messages().actionBar(p, land == null ? "protect.outside" : "protect.denied");
    }

    /** 地块标识：-1 表示不在任何公会地里。 */
    private int landId(Location loc) {
        Land l = gm().landAt(loc);
        return l == null ? -1 : l.guildId();
    }

    // ---------- 方块 ----------

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        check(e.getPlayer(), e.getBlock().getLocation(), Access.BUILD, e);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        check(e.getPlayer(), e.getBlock().getLocation(), Access.BUILD, e);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent e) {
        check(e.getPlayer(), e.getBlock().getLocation(), Access.BUILD, e);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent e) {
        check(e.getPlayer(), e.getBlock().getLocation(), Access.BUILD, e);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFertilize(BlockFertilizeEvent e) {
        if (e.getPlayer() != null) {
            check(e.getPlayer(), e.getBlock().getLocation(), Access.BUILD, e);
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        if (b == null || !isGuildWorld(b.getWorld())) {
            return;
        }
        Player p = e.getPlayer();
        if (e.getAction() == Action.PHYSICAL) {
            Access a = b.getType() == Material.FARMLAND || b.getType() == Material.TURTLE_EGG ? Access.BUILD : Access.DOOR;
            if (!allowed(p, b.getLocation(), a)) {
                e.setUseInteractedBlock(Event.Result.DENY);
                e.setCancelled(true);
            }
            return;
        }
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Access a = classify(b);
        if (a != null && !allowed(p, b.getLocation(), a)) {
            e.setUseInteractedBlock(Event.Result.DENY);
            deny(p, b.getLocation());
        }
        // 刷怪蛋、打火石等「对方块使用物品」：按建造算
        ItemStack item = e.getItem();
        if (item != null && usesOnBlock(item.getType())
                && !allowed(p, b.getRelative(e.getBlockFace()).getLocation(), Access.BUILD)) {
            e.setUseItemInHand(Event.Result.DENY);
            deny(p, b.getLocation());
        }
    }

    /** 右键方块属于哪类操作；普通方块（右键没反应的）返回 null。 */
    private static Access classify(Block b) {
        BlockState state = b.getState(false);
        if (state instanceof Container) {
            return Access.CONTAINER;
        }
        BlockData data = b.getBlockData();
        if (data instanceof Openable || data instanceof Powerable) {
            return Access.DOOR;
        }
        if (changesOnClick(b.getType())) {
            return Access.BUILD; // 中继器、比较器、音符盒、床、炼药锅、蛋糕、告示牌等
        }
        return null;
    }

    private static final java.util.Set<Material> CLICK_CHANGES = java.util.EnumSet.of(
            Material.REPEATER, Material.COMPARATOR, Material.NOTE_BLOCK, Material.DAYLIGHT_DETECTOR,
            Material.JUKEBOX, Material.LECTERN, Material.COMPOSTER, Material.RESPAWN_ANCHOR, Material.CAKE,
            Material.BEEHIVE, Material.BEE_NEST, Material.CHISELED_BOOKSHELF, Material.DECORATED_POT,
            Material.END_PORTAL_FRAME, Material.DRAGON_EGG, Material.SWEET_BERRY_BUSH, Material.CAVE_VINES,
            Material.CAVE_VINES_PLANT, Material.REDSTONE_WIRE, Material.VAULT, Material.CRAFTER);

    /** 右键会改变方块或拿走东西的（不含容器、门、按钮，它们另外分类）。 */
    private static boolean changesOnClick(Material m) {
        return CLICK_CHANGES.contains(m) || Tag.BEDS.isTagged(m) || Tag.ANVIL.isTagged(m)
                || Tag.FLOWER_POTS.isTagged(m) || Tag.CANDLES.isTagged(m) || Tag.CANDLE_CAKES.isTagged(m)
                || Tag.ALL_SIGNS.isTagged(m) || Tag.CAULDRONS.isTagged(m) || Tag.CAMPFIRES.isTagged(m)
                || Tag.COPPER_GOLEM_STATUES.isTagged(m);
    }

    private static boolean usesOnBlock(Material m) {
        String key = m.getKey().getKey();
        return key.endsWith("_spawn_egg") || m == Material.FLINT_AND_STEEL || m == Material.FIRE_CHARGE
                || m == Material.BONE_MEAL || m == Material.ARMOR_STAND || m == Material.END_CRYSTAL
                || key.endsWith("_boat") || key.endsWith("_raft") || key.endsWith("minecart")
                || m == Material.ITEM_FRAME || m == Material.GLOW_ITEM_FRAME || m == Material.PAINTING
                || Tag.ITEMS_HOES.isTagged(m) || Tag.ITEMS_SHOVELS.isTagged(m) || Tag.ITEMS_AXES.isTagged(m);
    }

    // ---------- 实体 ----------

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        Entity t = e.getRightClicked();
        if (isGuildWorld(t.getWorld()) && !(t instanceof Player)) {
            check(e.getPlayer(), t.getLocation(), Access.ENTITY, e);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onArmorStand(PlayerArmorStandManipulateEvent e) {
        check(e.getPlayer(), e.getRightClicked().getLocation(), Access.ENTITY, e);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBucketEntity(PlayerBucketEntityEvent e) {
        check(e.getPlayer(), e.getEntity().getLocation(), Access.ENTITY, e);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityPlace(EntityPlaceEvent e) {
        if (e.getPlayer() != null) {
            check(e.getPlayer(), e.getEntity().getLocation(), Access.BUILD, e);
        } else if (isGuildWorld(e.getEntity().getWorld()) && landId(e.getEntity().getLocation()) < 0) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHangingPlace(HangingPlaceEvent e) {
        if (e.getPlayer() != null) {
            check(e.getPlayer(), e.getEntity().getLocation(), Access.BUILD, e);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakEvent e) {
        if (!isGuildWorld(e.getEntity().getWorld())) {
            return;
        }
        if (e instanceof HangingBreakByEntityEvent be) {
            Player p = playerOf(be.getRemover());
            if (p != null) {
                check(p, e.getEntity().getLocation(), Access.BUILD, e);
                return;
            }
        }
        if (e.getCause() == HangingBreakEvent.RemoveCause.EXPLOSION || e.getCause() == HangingBreakEvent.RemoveCause.ENTITY) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDamageEntity(EntityDamageByEntityEvent e) {
        Entity victim = e.getEntity();
        if (!isGuildWorld(victim.getWorld()) || victim instanceof Player || victim instanceof Monster) {
            return;
        }
        Player p = playerOf(e.getDamager());
        if (p != null) {
            check(p, victim.getLocation(), Access.ENTITY, e);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onVehicleEnter(VehicleEnterEvent e) {
        if (e.getEntered() instanceof Player p) {
            check(p, e.getVehicle().getLocation(), Access.ENTITY, e);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onVehicleDestroy(VehicleDestroyEvent e) {
        Player p = playerOf(e.getAttacker());
        if (p != null) {
            check(p, e.getVehicle().getLocation(), Access.BUILD, e);
        }
    }

    private static Player playerOf(Entity e) {
        if (e instanceof Player p) {
            return p;
        }
        if (e instanceof Projectile pr && pr.getShooter() instanceof Player p) {
            return p;
        }
        return null;
    }

    // ---------- 环境 ----------

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent e) {
        if (isGuildWorld(e.getEntity().getWorld())) {
            e.blockList().clear();
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        if (isGuildWorld(e.getBlock().getWorld())) {
            e.blockList().clear();
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent e) {
        if (isGuildWorld(e.getBlock().getWorld()) && crossesBorder(e.getBlock(), e.getBlocks(), e.getDirection())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent e) {
        if (isGuildWorld(e.getBlock().getWorld()) && crossesBorder(e.getBlock(), e.getBlocks(), e.getDirection())) {
            e.setCancelled(true);
        }
    }

    /** 被推/拉的方块以及它两侧（沿活塞方向）都必须和活塞在同一块地里。 */
    private boolean crossesBorder(Block piston, List<Block> blocks, BlockFace dir) {
        int id = landId(piston.getLocation());
        if (id < 0 || landId(piston.getRelative(dir).getLocation()) != id) {
            return true;
        }
        for (Block b : blocks) {
            if (landId(b.getLocation()) != id
                    || landId(b.getRelative(dir).getLocation()) != id
                    || landId(b.getRelative(dir.getOppositeFace()).getLocation()) != id) {
                return true;
            }
        }
        return false;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFlow(BlockFromToEvent e) {
        if (isGuildWorld(e.getBlock().getWorld())
                && landId(e.getBlock().getLocation()) != landId(e.getToBlock().getLocation())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onSpread(BlockSpreadEvent e) {
        if (isGuildWorld(e.getBlock().getWorld()) && e.getNewState().getType() == Material.FIRE) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) {
        if (isGuildWorld(e.getBlock().getWorld())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent e) {
        if (!isGuildWorld(e.getBlock().getWorld())) {
            return;
        }
        if (e.getPlayer() != null) {
            check(e.getPlayer(), e.getBlock().getLocation(), Access.BUILD, e);
            return;
        }
        switch (e.getCause()) {
            case SPREAD, LAVA, LIGHTNING, EXPLOSION -> e.setCancelled(true);
            default -> {
                if (landId(e.getBlock().getLocation()) < 0) {
                    e.setCancelled(true);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onChangeBlock(EntityChangeBlockEvent e) {
        Entity en = e.getEntity();
        if (!isGuildWorld(e.getBlock().getWorld()) || en instanceof FallingBlock) {
            return;
        }
        if (en instanceof Player p) {
            check(p, e.getBlock().getLocation(), Access.BUILD, e);
            return;
        }
        if (en instanceof Enderman || en instanceof Wither || en instanceof EnderDragon
                || en instanceof Ravager || en instanceof Silverfish) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        if (!plugin.settings().blockMonsterSpawn() || !isGuildWorld(e.getLocation().getWorld())) {
            return;
        }
        if (e.getEntity() instanceof Monster && e.getSpawnReason() == CreatureSpawnEvent.SpawnReason.NATURAL) {
            e.setCancelled(true);
        }
    }
}
