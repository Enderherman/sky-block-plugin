package pw.mc1800.sg.rpg;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.TileState;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 金币神器（gear.yml 里写了 ability 的装备）：
 * POCKET 百宝袋、NIGHT_VISION 夜明珠、MAGNET 磁石护符、AUTO_SMELT 熔炉镐、DUAL_MODE 双模镐、TREE_FELL 伐木斧、AREA_MINE 开山镐。
 * 只对主人生效；disabled-worlds（params 里没写就用 gear.yml 顶层 shenqi-disabled-worlds）里不生效。
 */
final class Shenqi implements Listener {

    static final NamespacedKey MODE = new NamespacedKey("sgrpg", "shenqi_mode");
    private static final NamespacedKey SPEED_KEY = new NamespacedKey("sgrpg", "shenqi_speed");
    private static final NamespacedKey DMG_KEY = new NamespacedKey("sgrpg", "shenqi_damage");
    private static final NamespacedKey ASPD_KEY = new NamespacedKey("sgrpg", "shenqi_attack_speed");

    private final RpgPlugin plugin;
    /** 正在由神器连带破坏的玩家：他们触发的 BlockBreakEvent 不再触发神器（防递归）。 */
    private final Set<UUID> busy = new HashSet<>();
    /** 开山镐旁边几格：这些位置的填充方块掉落要清掉。 */
    private final Set<Location> noDrop = new HashSet<>();
    private final Map<UUID, BlockFace> lastFace = new HashMap<>();
    private final Map<String, Long> cooldown = new HashMap<>();
    /** 夜明珠给过夜视的玩家（只摘自己给的那层）。 */
    private final Set<UUID> nightGiven = new HashSet<>();

    Shenqi(RpgPlugin plugin) {
        this.plugin = plugin;
    }

    private GearCatalog cat() {
        return plugin.gear();
    }

    // ---------- 物品 ----------

    /** 开山镐的挖掘减速；加了属性修饰后原版镐的攻击力会被覆盖，所以把攻击力/攻速一起补回。 */
    static void applyAttributes(ItemMeta meta, GearCatalog.Piece piece) {
        double speed = piece.num("break-speed", 0);
        if (speed == 0) {
            return;
        }
        meta.removeAttributeModifier(Attribute.BLOCK_BREAK_SPEED);
        meta.addAttributeModifier(Attribute.BLOCK_BREAK_SPEED, new AttributeModifier(SPEED_KEY, speed,
                AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.MAINHAND));
        if (meta.getAttributeModifiers(Attribute.ATTACK_DAMAGE) == null) {
            meta.addAttributeModifier(Attribute.ATTACK_DAMAGE, new AttributeModifier(DMG_KEY, piece.num("attack-damage-bonus", 5),
                    AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
            meta.addAttributeModifier(Attribute.ATTACK_SPEED, new AttributeModifier(ASPD_KEY, piece.num("attack-speed-bonus", -2.8),
                    AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        }
    }

    /** 这件东西是不是 p 自己的某种神器，是就返回它的配置。 */
    private GearCatalog.Piece own(Player p, ItemStack it, String ability) {
        if (!GearItems.isGear(it) || !GearItems.ownedBy(it, p.getUniqueId())) {
            return null;
        }
        GearCatalog.Piece piece = cat().pieces().get(GearItems.pieceId(it));
        if (piece == null || piece.ability() == null || !piece.ability().equalsIgnoreCase(ability)) {
            return null;
        }
        if (plugin.shenqiStore() != null && plugin.shenqiStore().isVoid(it)) {
            return null;
        }
        return piece;
    }

    /** 背包里有没有自己的某种神器（夜明珠、磁石放背包任意格即可）。 */
    private ItemStack carried(Player p, String ability) {
        for (ItemStack it : p.getInventory().getContents()) {
            if (own(p, it, ability) != null) {
                return it;
            }
        }
        return null;
    }

    private boolean worldOk(Player p, GearCatalog.Piece piece, World w) {
        String name = w.getName();
        List<String> disabled = piece.list("disabled-worlds");
        if (disabled.isEmpty()) {
            disabled = cat().shenqiDisabledWorlds();
        }
        if (disabled.contains(name)) {
            return false;
        }
        List<String> only = piece.list("worlds");
        return only.isEmpty() || only.contains(name);
    }

    private boolean toggledOff(ItemStack it) {
        return it.hasItemMeta() && "off".equals(it.getItemMeta().getPersistentDataContainer().get(MODE, PersistentDataType.STRING));
    }

    private String mode(ItemStack it) {
        return it.hasItemMeta() ? it.getItemMeta().getPersistentDataContainer().get(MODE, PersistentDataType.STRING) : null;
    }

    private void setMode(ItemStack it, String m) {
        ItemMeta meta = it.getItemMeta();
        meta.getPersistentDataContainer().set(MODE, PersistentDataType.STRING, m);
        it.setItemMeta(meta);
    }

    private boolean cooling(Player p, String what, long ms) {
        String k = p.getUniqueId() + ":" + what;
        long now = System.currentTimeMillis();
        Long until = cooldown.get(k);
        if (until != null && until > now) {
            return true;
        }
        cooldown.put(k, now + ms);
        return false;
    }

    private void bar(Player p, String mm) {
        plugin.sendActionBar(p, mm);
    }

    // ---------- 右键：百宝袋、夜明珠/磁石开关、双模镐切换 ----------

    @EventHandler(priority = EventPriority.LOW)
    public void onUse(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (e.getAction() == Action.LEFT_CLICK_BLOCK) {
            lastFace.put(p.getUniqueId(), e.getBlockFace());
            return;
        }
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        ItemStack it = e.getItem();
        if (it == null || !GearItems.isGear(it)) {
            return;
        }
        GearCatalog.Piece piece = cat().pieces().get(GearItems.pieceId(it));
        if (piece == null || piece.ability() == null) {
            return;
        }
        String ab = piece.ability().toUpperCase(Locale.ROOT);
        boolean mine = GearItems.ownedBy(it, p.getUniqueId());
        switch (ab) {
            case "POCKET" -> {
                e.setCancelled(true);   // 不要原版收纳袋倒东西
                if (e.getHand() != EquipmentSlot.HAND) {
                    return;
                }
                if (!mine) {
                    bar(p, "<red>这不是你的神器");
                    return;
                }
                if (p.isSneaking()) {
                    p.openWorkbench(null, true);
                } else {
                    p.openInventory(p.getEnderChest());
                }
            }
            case "NIGHT_VISION", "MAGNET" -> {
                e.setCancelled(true);   // 末影之眼不要扔出去
                if (e.getHand() != EquipmentSlot.HAND || !mine || cooling(p, "toggle", 500)) {
                    return;
                }
                boolean off = !toggledOff(it);
                setMode(it, off ? "off" : "on");
                p.getInventory().setItemInMainHand(it);
                bar(p, "<gold>" + piece.name() + "</gold> " + (off ? "<red>已关闭"
                        : !worldOk(p, piece, p.getWorld()) ? "<green>已开启<yellow>，但这个世界里不生效"
                        : ab.equals("MAGNET") ? "<green>已开启<gray>（玩家扔出来的不吸）" : "<green>已开启"));
                if (off && ab.equals("NIGHT_VISION")) {
                    clearNight(p);
                }
            }
            case "DUAL_MODE" -> {
                if (!p.isSneaking() || e.getHand() != EquipmentSlot.HAND || !mine) {
                    return;
                }
                e.setCancelled(true);
                if (cooling(p, "dual", (long) piece.num("switch-cooldown-ms", 1000))) {
                    return;
                }
                ItemMeta meta = it.getItemMeta();
                Enchantment fortune = GearItems.enchant("fortune");
                Enchantment silk = GearItems.enchant("silk_touch");
                boolean toSilk = !"silk".equals(meta.getPersistentDataContainer().get(MODE, PersistentDataType.STRING));
                meta.removeEnchant(fortune);
                meta.removeEnchant(silk);
                if (toSilk) {
                    meta.addEnchant(silk, 1, true);
                } else {
                    meta.addEnchant(fortune, (int) piece.num("fortune", 3), true);
                }
                meta.getPersistentDataContainer().set(MODE, PersistentDataType.STRING, toSilk ? "silk" : "fortune");
                it.setItemMeta(meta);
                p.getInventory().setItemInMainHand(it);
                p.playSound(p.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.6f, 1.4f);
                bar(p, "<gold>双模镐</gold> 切换为 " + (toSilk ? "<aqua>精准采集" : "<green>时运 III"));
            }
            default -> {
            }
        }
    }

    /** 百宝袋不能当收纳袋往里塞东西。 */
    @EventHandler(priority = EventPriority.LOW)
    public void onBundleClick(InventoryClickEvent e) {
        ItemStack cur = e.getCurrentItem();
        ItemStack cursor = e.getCursor();
        boolean curBag = cur != null && cur.getType() == Material.BUNDLE && GearItems.isGear(cur);
        boolean cursorBag = cursor != null && cursor.getType() == Material.BUNDLE && GearItems.isGear(cursor);
        if ((curBag && cursor != null && !cursor.getType().isAir())
                || (cursorBag && cur != null && !cur.getType().isAir() && e.isRightClick())) {
            e.setCancelled(true);
        }
    }

    /** 双模镐：铁砧不能再加时运/精准采集。 */
    @EventHandler
    public void onAnvil(PrepareAnvilEvent e) {
        ItemStack first = e.getInventory().getFirstItem();
        ItemStack result = e.getResult();
        if (first == null || result == null || !GearItems.isGear(first)) {
            return;
        }
        GearCatalog.Piece piece = cat().pieces().get(GearItems.pieceId(first));
        if (piece == null || piece.ability() == null || !piece.ability().equalsIgnoreCase("DUAL_MODE")) {
            return;
        }
        Enchantment fortune = GearItems.enchant("fortune");
        Enchantment silk = GearItems.enchant("silk_touch");
        if (result.getEnchantmentLevel(fortune) != first.getEnchantmentLevel(fortune)
                || result.getEnchantmentLevel(silk) != first.getEnchantmentLevel(silk)) {
            e.setResult(null);
        }
    }

    // ---------- 定时：夜明珠、磁石 ----------

    void tickNight() {
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            ItemStack it = carried(p, "NIGHT_VISION");
            GearCatalog.Piece piece = it == null ? null : own(p, it, "NIGHT_VISION");
            if (piece == null || toggledOff(it) || !worldOk(p, piece, p.getWorld())) {
                clearNight(p);
                continue;
            }
            PotionEffect cur = p.getPotionEffect(PotionEffectType.NIGHT_VISION);
            if (cur != null && !nightGiven.contains(p.getUniqueId()) && cur.getDuration() > 20 * 20) {
                continue;   // 自己喝了更长的药水，不覆盖
            }
            p.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, 20 * 15, 0, true, false, false));
            nightGiven.add(p.getUniqueId());
        }
    }

    private void clearNight(Player p) {
        if (nightGiven.remove(p.getUniqueId())) {
            PotionEffect cur = p.getPotionEffect(PotionEffectType.NIGHT_VISION);
            if (cur != null && cur.getDuration() <= 20 * 15 && cur.isAmbient()) {
                p.removePotionEffect(PotionEffectType.NIGHT_VISION);
            }
        }
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        clearNight(e.getPlayer());
        plugin.getServer().getScheduler().runTask(plugin, this::tickNight);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        nightGiven.remove(e.getPlayer().getUniqueId());
        lastFace.remove(e.getPlayer().getUniqueId());
    }

    void tickMagnet() {
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            if (p.isDead()) {
                continue;
            }
            ItemStack it = carried(p, "MAGNET");
            GearCatalog.Piece piece = it == null ? null : own(p, it, "MAGNET");
            if (piece == null || toggledOff(it) || !worldOk(p, piece, p.getWorld())) {
                continue;
            }
            double r = piece.num("radius", 6);
            Location to = p.getLocation();
            for (org.bukkit.entity.Entity en : p.getNearbyEntities(r, r, r)) {
                if (en instanceof Item item) {
                    if (item.getThrower() != null) {
                        continue;   // 玩家扔的都不吸：别人的不抢，自己扔掉的也不吸回来
                    }
                    if (item.getPickupDelay() > 0 || !item.canPlayerPickup() || !allowedHere(p, piece, item.getLocation())) {
                        continue;
                    }
                    item.teleport(to);
                } else if (en instanceof ExperienceOrb orb && piece.flag("xp-orbs", true)
                        && allowedHere(p, piece, orb.getLocation())) {
                    orb.teleport(to);
                }
            }
        }
    }

    /** 领地世界除了别人的领地都吸；地皮、岛屿世界只在自己（主人或被加入的成员）的地皮、岛上吸，免得在别人家吸走农场产物。 */
    private boolean allowedHere(Player p, GearCatalog.Piece piece, Location loc) {
        String world = loc.getWorld().getName();
        if (piece.list("own-plot-worlds").contains(world)) {
            return PlotHook.isMember(p, loc);
        }
        if (piece.list("own-island-worlds").contains(world)) {
            return IslandHook.isMember(p, loc);
        }
        if (piece.list("own-res-worlds").contains(world)) {
            return ResidenceHook.isOpen(p, loc);
        }
        return true;
    }

    // ---------- 挖掘：熔炉镐、伐木斧、开山镐 ----------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        if (busy.contains(p.getUniqueId())) {
            return;
        }
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (!GearItems.isGear(hand)) {
            return;
        }
        GearCatalog.Piece piece = cat().pieces().get(GearItems.pieceId(hand));
        if (piece == null || piece.ability() == null || !GearItems.ownedBy(hand, p.getUniqueId())
                || !worldOk(p, piece, e.getBlock().getWorld())) {
            return;
        }
        switch (piece.ability().toUpperCase(Locale.ROOT)) {
            case "TREE_FELL" -> fellTree(p, piece, e.getBlock());
            case "AREA_MINE" -> areaMine(p, piece, e.getBlock());
            default -> {
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(BlockDropItemEvent e) {
        if (noDrop.remove(e.getBlock().getLocation())) {
            e.getItems().clear();
            return;
        }
        Player p = e.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        GearCatalog.Piece piece = own(p, hand, "AUTO_SMELT");
        if (piece == null || !worldOk(p, piece, e.getBlock().getWorld())
                || hand.getEnchantmentLevel(GearItems.enchant("silk_touch")) > 0) {
            return;
        }
        Map<String, String> map = piece.map("map");
        double xpEach = piece.num("xp-per-item", 0.7);
        double xp = 0;
        for (Item item : e.getItems()) {
            ItemStack st = item.getItemStack();
            String to = map.get(st.getType().name());
            Material m = to == null ? null : Material.matchMaterial(to);
            if (m != null) {
                item.setItemStack(new ItemStack(m, st.getAmount()));
                xp += xpEach * st.getAmount();
            }
        }
        int whole = (int) xp;
        if (Math.random() < xp - whole) {
            whole++;
        }
        if (whole > 0) {
            p.giveExp(whole, true);
        }
    }

    private static boolean isLog(Material m) {
        return Tag.LOGS.isTagged(m) && !m.name().startsWith("STRIPPED_") && !m.name().endsWith("_WOOD")
                && !m.name().endsWith("_HYPHAE") || m == Material.CRIMSON_STEM || m == Material.WARPED_STEM;
    }

    private static boolean naturalLeaf(Block b) {
        Material m = b.getType();
        if (m == Material.NETHER_WART_BLOCK || m == Material.WARPED_WART_BLOCK || m == Material.SHROOMLIGHT) {
            return true;
        }
        return b.getBlockData() instanceof Leaves l && !l.isPersistent();
    }

    /** 树的木头部分：同一种原木；红树的根也算（根和原木是同一棵）。 */
    private static boolean sameTree(Material type, Material m) {
        return m == type || type == Material.MANGROVE_LOG && m == Material.MANGROVE_ROOTS;
    }

    /**
     * 整棵树：从砍的那块往上下左右（含斜角）找连着的同种原木，一次全倒，掉落物和自己一块块砍一样。
     * 至少要碰到 min-leaves 片自然树叶才算树，免得把原木房子一起砍了。
     */
    private void fellTree(Player p, GearCatalog.Piece piece, Block start) {
        Material type = start.getType();
        if (!isLog(type) || p.isSneaking() || cooling(p, "tree", (long) piece.num("cooldown-ms", 500))) {
            return;
        }
        int max = (int) piece.num("max-logs", 1024);
        int radius = (int) piece.num("radius", 16);
        int height = (int) piece.num("height", 48);
        int minLeaves = Math.max(1, (int) piece.num("min-leaves", 5));
        List<Block> logs = new ArrayList<>();
        Set<Block> leaves = new java.util.LinkedHashSet<>();
        Set<Block> seen = new HashSet<>();
        ArrayDeque<Block> q = new ArrayDeque<>();
        q.add(start);
        seen.add(start);
        while (!q.isEmpty() && logs.size() < max) {
            Block b = q.poll();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) {
                            continue;
                        }
                        Block n = b.getRelative(dx, dy, dz);
                        if (Math.abs(n.getX() - start.getX()) > radius || Math.abs(n.getZ() - start.getZ()) > radius
                                || Math.abs(n.getY() - start.getY()) > height) {
                            continue;
                        }
                        if (naturalLeaf(n)) {
                            leaves.add(n);
                        } else if (sameTree(type, n.getType()) && seen.add(n)) {
                            logs.add(n);
                            q.add(n);
                        }
                    }
                }
            }
        }
        if (leaves.size() < minLeaves) {
            return;   // 碰不到自然树叶：可能是玩家用原木盖的东西，只砍这一块
        }
        // 最低的那层原木（补种用）：起点本身已经被砍了；2×2 的大树要补四棵
        int low = start.getY();
        for (Block b : logs) {
            if (b.getType() == type) {
                low = Math.min(low, b.getY());
            }
        }
        List<Block> roots = new ArrayList<>();
        if (start.getY() == low) {
            roots.add(start);
        }
        for (Block b : logs) {
            if (b.getY() == low && b.getType() == type && roots.size() < 4) {
                roots.add(b);
            }
        }
        logs.sort(java.util.Comparator.comparingInt(Block::getY));
        int perTick = Math.max(1, (int) piece.num("blocks-per-tick", 128));
        ArrayDeque<Block> todo = new ArrayDeque<>(logs);
        UUID id = p.getUniqueId();
        new org.bukkit.scheduler.BukkitRunnable() {
            @Override
            public void run() {
                if (!p.isOnline() || own(p, p.getInventory().getItemInMainHand(), "TREE_FELL") == null) {
                    cancel();
                    decayLeaves(piece, leaves);
                    return;
                }
                busy.add(id);
                try {
                    for (int i = 0; i < perTick && !todo.isEmpty(); i++) {
                        Block b = todo.poll();
                        if (sameTree(type, b.getType())) {
                            p.breakBlock(b);
                        }
                    }
                } finally {
                    busy.remove(id);
                }
                if (todo.isEmpty()) {
                    cancel();
                    if (piece.flag("replant", true)) {
                        for (Block r : roots) {
                            replant(p, type, r);
                        }
                    }
                    decayLeaves(piece, leaves);
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /**
     * 树叶加速掉落，节奏照 FastLeafDecay：砍完等 5 tick（leaf-start-ticks），之后每 2 tick（leaf-step-ticks）往外掉一圈。
     * 和原版同一个标准：离原木 7 格以上（distance = 7）、不是玩家放的才掉，旁边别的树的叶子不动；
     * 照样触发 LeavesDecayEvent（地皮、领地能拦），掉落物也是原版自然凋落的（树苗、苹果、木棍）。
     */
    private void decayLeaves(GearCatalog.Piece piece, Set<Block> first) {
        if (!piece.flag("fast-leaves", true) || first.isEmpty()) {
            return;
        }
        int limit = (int) piece.num("max-leaves", 4096);
        int perStep = Math.max(1, (int) piece.num("leaves-per-step", 200));
        Set<Block> known = new HashSet<>(first);
        final List<Block> pending = new ArrayList<>(first);
        // 先把连着的树叶（离原木 6 步以内）都收进来
        List<Block> ring = new ArrayList<>(first);
        for (int step = 0; step < 10 && known.size() < limit; step++) {
            List<Block> next = new ArrayList<>();
            for (Block b : ring) {
                for (BlockFace f : SIX) {
                    Block n = b.getRelative(f);
                    if (known.size() < limit && n.getBlockData() instanceof Leaves l && !l.isPersistent() && known.add(n)) {
                        next.add(n);
                    }
                }
            }
            pending.addAll(next);
            ring = next;
        }
        new org.bukkit.scheduler.BukkitRunnable() {
            private int idle;

            @Override
            public void run() {
                int done = 0;
                java.util.Iterator<Block> it = pending.iterator();
                while (it.hasNext() && done < perStep) {
                    Block b = it.next();
                    if (!b.getWorld().isChunkLoaded(b.getX() >> 4, b.getZ() >> 4)
                            || !(b.getBlockData() instanceof Leaves l) || l.isPersistent()) {
                        it.remove();
                        continue;
                    }
                    if (l.getDistance() < 7) {
                        continue;   // 还连着原木，或者距离还没更新到（原版每 tick 往外传一格）
                    }
                    it.remove();
                    done++;
                    org.bukkit.event.block.LeavesDecayEvent ev = new org.bukkit.event.block.LeavesDecayEvent(b);
                    plugin.getServer().getPluginManager().callEvent(ev);
                    if (!ev.isCancelled()) {
                        b.breakNaturally(true);
                    }
                }
                idle = done == 0 ? idle + 1 : 0;
                if (pending.isEmpty() || idle > 10) {
                    cancel();   // 剩下的都还连着别的树
                }
            }
        }.runTaskTimer(plugin, Math.max(1, (long) piece.num("leaf-start-ticks", 5)), Math.max(1, (long) piece.num("leaf-step-ticks", 2)));
    }

    private static final BlockFace[] SIX = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};

    private void replant(Player p, Material log, Block root) {
        Block spot = root;
        // 找到树根那一列最低的空位
        while (spot.getRelative(BlockFace.DOWN).getType().isAir() && spot.getY() > spot.getWorld().getMinHeight()) {
            spot = spot.getRelative(BlockFace.DOWN);
        }
        if (!spot.getType().isAir()) {
            return;
        }
        String n = log.name();
        Material sap;
        if (log == Material.CRIMSON_STEM) {
            sap = Material.CRIMSON_FUNGUS;
        } else if (log == Material.WARPED_STEM) {
            sap = Material.WARPED_FUNGUS;
        } else if (log == Material.MANGROVE_LOG) {
            sap = Material.MANGROVE_PROPAGULE;
        } else {
            sap = Material.matchMaterial(n.replace("_LOG", "_SAPLING"));
        }
        if (sap == null) {
            return;
        }
        Material ground = spot.getRelative(BlockFace.DOWN).getType();
        boolean ok = sap == Material.CRIMSON_FUNGUS || sap == Material.WARPED_FUNGUS
                ? ground == Material.CRIMSON_NYLIUM || ground == Material.WARPED_NYLIUM
                : Tag.DIRT.isTagged(ground) || Set.of(Material.GRASS_BLOCK, Material.PODZOL, Material.MYCELIUM, Material.COARSE_DIRT,
                Material.ROOTED_DIRT, Material.MUD, Material.MOSS_BLOCK, Material.PALE_MOSS_BLOCK).contains(ground);
        if (!ok) {
            return;
        }
        // 走正常放置检查：地皮/公会地不让放就算了
        org.bukkit.block.BlockState before = spot.getState();
        spot.setType(sap, true);
        org.bukkit.event.block.BlockPlaceEvent ev = new org.bukkit.event.block.BlockPlaceEvent(spot, before,
                spot.getRelative(BlockFace.DOWN), new ItemStack(sap), p, true, EquipmentSlot.HAND);
        plugin.getServer().getPluginManager().callEvent(ev);
        if (ev.isCancelled()) {
            before.update(true, false);
        }
    }

    private void areaMine(Player p, GearCatalog.Piece piece, Block center) {
        if (p.isSneaking() || cooling(p, "area", (long) piece.num("cooldown-ms", 200))) {
            return;
        }
        BlockFace face = lastFace.getOrDefault(p.getUniqueId(), BlockFace.UP);
        float hardness = center.getType().getHardness();
        double ratio = piece.num("max-hardness-ratio", 2.0);
        Set<String> sideNoDrop = new HashSet<>(piece.list("side-no-drop"));
        Set<String> deny = new HashSet<>(piece.list("deny-blocks"));
        ItemStack hand = p.getInventory().getItemInMainHand();
        List<Block> targets = new ArrayList<>();
        for (int a = -1; a <= 1; a++) {
            for (int b = -1; b <= 1; b++) {
                if (a == 0 && b == 0) {
                    continue;
                }
                Block n = switch (face) {
                    case UP, DOWN -> center.getRelative(a, 0, b);
                    case NORTH, SOUTH -> center.getRelative(a, b, 0);
                    default -> center.getRelative(0, a, b);
                };
                Material m = n.getType();
                if (m.isAir() || n.isLiquid() || deny.contains(m.name())) {
                    continue;
                }
                float h = m.getHardness();
                if (h < 0 || h > Math.max(hardness, 0.5f) * ratio) {
                    continue;   // 基岩之类、比中间硬太多的（黑曜石）
                }
                if (n.getState() instanceof TileState) {
                    continue;   // 箱子、刷怪笼、告示牌……
                }
                if (!n.isPreferredTool(hand)) {
                    continue;   // 镐挖不动的（泥土、木头等）不带
                }
                targets.add(n);
            }
        }
        if (targets.isEmpty()) {
            return;
        }
        busy.add(p.getUniqueId());
        try {
            for (Block n : targets) {
                boolean filler = sideNoDrop.contains(n.getType().name());
                Location key = n.getLocation();
                if (filler) {
                    noDrop.add(key);
                }
                boolean broke = p.breakBlock(n);
                if (!broke || filler) {
                    noDrop.remove(key);   // 没破坏成功的不留标记；破坏成功时掉落事件已经同步处理过
                }
            }
        } finally {
            busy.remove(p.getUniqueId());
        }
    }

    /** 买神器前：同一种每人只能有一件（登记表里有有效的一件，或背包、末影箱里有）。 */
    static boolean alreadyOwns(Player p, GearCatalog.Piece piece) {
        if (piece.ability() == null || !piece.flag("one-per-player", true)) {
            return false;
        }
        RpgPlugin pl = org.bukkit.plugin.java.JavaPlugin.getPlugin(RpgPlugin.class);
        if (pl.shenqiStore() != null && pl.shenqiStore().activeOf(p.getUniqueId(), piece.id()) != null) {
            return true;
        }
        for (ItemStack[] inv : new ItemStack[][]{p.getInventory().getContents(), p.getEnderChest().getContents()}) {
            for (ItemStack it : inv) {
                if (piece.id().equals(GearItems.pieceId(it)) && GearItems.ownedBy(it, p.getUniqueId())) {
                    return true;
                }
            }
        }
        return false;
    }
}
