package pw.mc1800.sg.yewai;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.block.Container;
import org.bukkit.block.DoubleChest;
import org.bukkit.block.ShulkerBox;
import org.bukkit.block.Sign;
import org.bukkit.block.data.type.Bed;
import org.bukkit.block.sign.Side;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/** 野外遗迹的箱子：建筑由 BetterStructures 生成，箱子里放什么、开箱冒什么由这里管。标记存在箱子方块自己身上，资源世界重置就跟着没了。 */
final class Ruins implements Listener {

    private final YewaiPlugin plugin;
    private static final Set<Material> BOXES = EnumSet.noneOf(Material.class);

    static {
        for (Material m : Material.values()) {
            if (!m.isLegacy() && (m.name().endsWith("CHEST") && m != Material.ENDER_CHEST || m.name().endsWith("SHULKER_BOX"))) {
                BOXES.add(m);
            }
        }
    }

    /** 值是「种类:倍数」；倍数 0 是只放杂物的箱子。 */
    private final NamespacedKey key;
    /** 宝箱所在建筑的模板名（不带 .schem），提示时换成中文名。 */
    private final NamespacedKey nameKey;
    /** 建筑里 FreeMinecraftModels 摆件的底座。没装那个插件时只剩一个看不见、打不掉的盔甲架，占着格子放不了方块。 */
    private static final NamespacedKey PROP = new NamespacedKey("freeminecraftmodels", "prop");
    private final boolean clean;
    private int cleaned;
    private int signs;
    private int beds;
    /** 因为会盖到原版建筑而没放的次数，按原版建筑种类记。 */
    private final Map<String, Integer> skips = new TreeMap<>();
    private int built;
    private int boxes;
    private String last = "";
    private final Map<String, Integer> kinds = new HashMap<>();
    /** 每个人最近收到过提示的位置和时间，同一座不会一直刷屏。 */
    private final Map<UUID, Map<Location, Long>> hinted = new HashMap<>();

    Ruins(YewaiPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "ruin");
        this.nameKey = new NamespacedKey(plugin, "ruin-name");
        this.clean = plugin.getServer().getPluginManager().getPlugin("FreeMinecraftModels") == null;
    }

    /** 新贴的建筑和以前存下的区块都走这里；晚一刻再看，等标记写好。 */
    @EventHandler
    public void onAdd(EntityAddToWorldEvent e) {
        if (clean && e.getEntity() instanceof ArmorStand && plugin.allowed(e.getWorld())) {
            plugin.getServer().getScheduler().runTask(plugin, () -> dropProp(e.getEntity()));
        }
    }

    /** 插件启用前就已经加载的区块补一遍。 */
    void cleanLoaded() {
        for (World w : plugin.getServer().getWorlds()) {
            if (clean && plugin.allowed(w)) {
                w.getEntitiesByClass(ArmorStand.class).forEach(this::dropProp);
            }
        }
    }

    private void dropProp(Entity e) {
        if (e.isValid() && e.getPersistentDataContainer().getKeys().contains(PROP)) {
            e.remove();
            cleaned++;
        }
    }

    /** 一座建筑贴完：最多挑两个箱子当宝箱，只有一个箱子就放双份，其余放杂物。 */
    void tag(String kind, String build, List<Location> containers) {
        built++;
        kinds.merge(kind, 1, Integer::sum);
        if (!containers.isEmpty()) {
            Location l = containers.get(0);
            last = "，最近一座 " + title(build) + "（" + kind + "）" + l.getWorld().getName() + " " + l.getBlockX() + "," + l.getBlockY() + "," + l.getBlockZ();
        }
        List<Location> chests = new ArrayList<>(containers.stream().filter(l -> isBox(l.getBlock().getState(false))).toList());
        Collections.shuffle(chests, plugin.rnd());
        for (int i = 0; i < chests.size(); i++) {
            int mult = i >= 2 ? 0 : chests.size() == 1 ? 2 : 1;
            Container c = (Container) chests.get(i).getBlock().getState(false);
            boxes += mult > 0 ? 1 : 0;
            c.getPersistentDataContainer().set(key, PersistentDataType.STRING, kind + ":" + mult);
            c.getPersistentDataContainer().set(nameKey, PersistentDataType.STRING, build);
        }
    }

    /** 模板名换成中文名：ruins.names 里哪个词出现在模板名里就用哪个，都出现时用最长的；没写的叫「遗迹」。 */
    String title(String build) {
        ConfigurationSection names = plugin.section("ruins.names");
        String best = "";
        for (String k : names.getKeys(false)) {
            if (k.length() > best.length() && build != null && build.contains(k)) {
                best = k;
            }
        }
        return names.getString(best.isEmpty() ? "default" : best, "遗迹");
    }

    /** 刚贴好的建筑收拾一下：模板里有作者忘了写字的立牌（本来是刷怪点）和只有一半的床。墙上的空牌子是装饰，不动。 */
    void tidy(BoundingBox box, World w, List<Location> bedSpots) {
        for (Location l : bedSpots) {
            if (l.getBlock().getBlockData() instanceof Bed && mend(l.getBlock())) {
                beds++;
            }
        }
        for (int x = (int) Math.floor(box.getMinX()) >> 4; x <= (int) Math.floor(box.getMaxX()) >> 4; x++) {
            for (int z = (int) Math.floor(box.getMinZ()) >> 4; z <= (int) Math.floor(box.getMaxZ()) >> 4; z++) {
                for (BlockState s : w.getChunkAt(x, z).getTileEntities(b -> box.contains(b.getX() + 0.5, b.getY() + 0.5, b.getZ() + 0.5), false)) {
                    if (s instanceof Sign sign && s.getBlockData() instanceof org.bukkit.block.data.type.Sign && blank(sign)) {
                        s.getBlock().setType(Material.AIR, false);
                        signs++;
                    }
                }
            }
        }
    }

    private static boolean blank(Sign s) {
        for (Side side : Side.values()) {
            for (Component line : s.getSide(side).lines()) {
                if (!PlainTextComponentSerializer.plainText().serialize(line).isBlank()) {
                    return false;
                }
            }
        }
        return true;
    }

    /** 床缺了另一半就补上：先补在它该在的那格，被墙占着就把这半当成另一半、往反方向补，两边都没地方就拆掉。 */
    private static boolean mend(Block b) {
        Bed bed = (Bed) b.getBlockData();
        boolean head = bed.getPart() == Bed.Part.HEAD;
        BlockFace toOther = head ? bed.getFacing().getOppositeFace() : bed.getFacing();
        Bed.Part other = head ? Bed.Part.FOOT : Bed.Part.HEAD;
        Block spot = b.getRelative(toOther);
        if (spot.getBlockData() instanceof Bed o && spot.getType() == b.getType() && o.getPart() == other && o.getFacing() == bed.getFacing()) {
            return false;
        }
        Bed half = (Bed) bed.clone();
        if (spot.getType().isAir()) {
            half.setPart(other);
            spot.setBlockData(half, false);
        } else if (b.getRelative(toOther.getOppositeFace()).getType().isAir()) {
            b.getRelative(toOther.getOppositeFace()).setBlockData(half, false);
            half.setPart(other);
            b.setBlockData(half, false);
        } else {
            b.setType(Material.AIR, false);
        }
        return true;
    }

    /** 走近还没开过的地下遗迹时说一声在哪边。只看已经加载的区块，宝箱被开过标记就没了，自然不再提示。 */
    void hint() {
        ConfigurationSection cfg = plugin.section("ruins.hint");
        if (!cfg.getBoolean("enabled")) {
            return;
        }
        int range = Math.min(cfg.getInt("distance", 48), 96);
        long now = System.currentTimeMillis();
        long repeat = cfg.getLong("repeat-minutes", 10) * 60_000L;
        for (Player p : plugin.players()) {
            if (p.getGameMode() == GameMode.SPECTATOR || p.isDead()) {
                continue;
            }
            Map<Location, Long> seen = hinted.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>());
            seen.values().removeIf(t -> now - t > repeat);
            Location at = p.getLocation();
            Location box = nearestBox(at, range, cfg.getStringList("kinds"), seen.keySet());
            if (box != null) {
                seen.put(box, now);
                plugin.msg(p, "&f附近地下有&6「" + title(nameOf(box)) + "」&f，里面有没开过的宝箱：&e" + where(box.getBlockX() - at.getBlockX(), box.getBlockY() - at.getBlockY(), box.getBlockZ() - at.getBlockZ()));
                p.playSound(at, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.8f, 0.8f);
            }
        }
    }

    private String nameOf(Location box) {
        return box.getBlock().getState(false) instanceof Container c ? c.getPersistentDataContainer().get(nameKey, PersistentDataType.STRING) : null;
    }

    void forget(UUID id) {
        hinted.remove(id);
    }

    /** 水平 range 格内最近的宝箱；离提示过的位置 48 格内的当成同一座，跳过。 */
    private Location nearestBox(Location at, int range, List<String> want, Collection<Location> seen) {
        World w = at.getWorld();
        Location best = null;
        double bestD = (double) range * range;
        for (int x = (at.getBlockX() - range) >> 4; x <= (at.getBlockX() + range) >> 4; x++) {
            for (int z = (at.getBlockZ() - range) >> 4; z <= (at.getBlockZ() + range) >> 4; z++) {
                if (!w.isChunkLoaded(x, z)) {
                    continue;
                }
                for (BlockState s : w.getChunkAt(x, z).getTileEntities(b -> BOXES.contains(b.getType()), false)) {
                    String tag = s instanceof Container c ? c.getPersistentDataContainer().get(key, PersistentDataType.STRING) : null;
                    if (tag == null || tag.endsWith(":0") || !want.contains(tag.substring(0, tag.lastIndexOf(':')))) {
                        continue;
                    }
                    Location l = s.getLocation();
                    double d = Math.pow(l.getX() - at.getX(), 2) + Math.pow(l.getZ() - at.getZ(), 2);
                    if (d < bestD && seen.stream().noneMatch(o -> o.getWorld() == w && o.distanceSquared(l) < 48 * 48)) {
                        best = l;
                        bestD = d;
                    }
                }
            }
        }
        return best;
    }

    /** 「东北方约 30 格，往下约 20 格」，都取整到十；北是 -Z，东是 +X。 */
    static String where(int dx, int dy, int dz) {
        long far = Math.round(Math.hypot(dx, dz) / 10) * 10;
        long deep = Math.round(Math.abs(dy) / 10.0) * 10;
        String[] names = {"南", "西南", "西", "西北", "北", "东北", "东", "东南"};
        int i = (int) Math.floorMod(Math.round(Math.atan2(-dx, dz) / (Math.PI / 4)), 8L);
        String flat = far == 0 ? "就在你" + (deep == 0 ? "旁边" : dy < 0 ? "脚下" : "头顶") : names[i] + "方约 " + far + " 格";
        return flat + (deep == 0 ? "" : "，往" + (dy < 0 ? "下" : "上") + "约 " + deep + " 格");
    }

    void skipped(String structure) {
        skips.merge(structure, 1, Integer::sum);
    }

    /** 箱子、陷阱箱、潜影盒归这里管；木桶留给 BetterStructures 放食物。 */
    static boolean isBox(BlockState s) {
        return s instanceof Chest || s instanceof ShulkerBox;
    }

    String status() {
        return "&f开服以来生成遗迹 " + built + " 座，宝箱 " + boxes + " 个 " + kinds + last + "，清掉隐形摆件 " + cleaned + " 个、空告示牌 " + signs + " 块，修好床 " + beds + " 张，避开原版建筑 " + skips;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent e) {
        if (!(e.getPlayer() instanceof Player p) || p.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        InventoryHolder h = e.getInventory().getHolder(false);
        if (h instanceof DoubleChest d) {
            unlock(p, d.getLeftSide(false));
            unlock(p, d.getRightSide(false));
        } else {
            unlock(p, h);
        }
    }

    /** 不开箱直接砸，也一样触发。 */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (e.getBlock().getState(false) instanceof Container c && isBox(c)) {
            unlock(e.getPlayer(), c);
        }
    }

    private void unlock(Player p, InventoryHolder h) {
        if (!(h instanceof Container c)) {
            return;
        }
        String tag = c.getPersistentDataContainer().get(key, PersistentDataType.STRING);
        if (tag == null) {
            return;
        }
        c.getPersistentDataContainer().remove(key);
        c.getPersistentDataContainer().remove(nameKey);
        String kind = tag.substring(0, tag.lastIndexOf(':'));
        int mult = Integer.parseInt(tag.substring(tag.lastIndexOf(':') + 1));
        Inventory inv = c instanceof Chest ch ? ch.getBlockInventory() : c.getInventory();
        for (String s : plugin.getConfig().getStringList("ruins.filler")) {
            String[] a = s.trim().split("\\s+");
            Material m = Material.matchMaterial(a[0]);
            if (m != null && (a.length < 3 || plugin.rnd().nextDouble() < Double.parseDouble(a[2]))) {
                put(inv, new ItemStack(m, YewaiPlugin.amount(a.length > 1 ? a[1] : "1", plugin.rnd())));
            }
        }
        if (mult == 0) {
            return;
        }
        for (String s : plugin.getConfig().getStringList("ruins.kinds." + kind + ".loot")) {
            ItemStack it = plugin.item(s, mult);
            if (it != null) {
                put(inv, it);
            }
        }
        plugin.codex().light(p, "yj_" + kind);
        Block b = c.getBlock();
        // 等箱子界面开完再出怪
        plugin.getServer().getScheduler().runTask(plugin, () -> plugin.guard(p, b.getLocation()));
    }

    private void put(Inventory inv, ItemStack it) {
        List<Integer> free = new ArrayList<>();
        for (int i = 0; i < inv.getSize(); i++) {
            if (inv.getItem(i) == null) {
                free.add(i);
            }
        }
        if (!free.isEmpty()) {
            inv.setItem(free.get(plugin.rnd().nextInt(free.size())), it);
        }
    }
}
