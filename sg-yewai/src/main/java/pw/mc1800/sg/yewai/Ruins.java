package pw.mc1800.sg.yewai;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.block.Container;
import org.bukkit.block.DoubleChest;
import org.bukkit.block.ShulkerBox;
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

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 野外遗迹的箱子：建筑由 BetterStructures 生成，箱子里放什么、开箱冒什么由这里管。标记存在箱子方块自己身上，资源世界重置就跟着没了。 */
final class Ruins implements Listener {

    private final YewaiPlugin plugin;
    /** 值是「种类:倍数」；倍数 0 是只放杂物的箱子。 */
    private final NamespacedKey key;
    /** 建筑里 FreeMinecraftModels 摆件的底座。没装那个插件时只剩一个看不见、打不掉的盔甲架，占着格子放不了方块。 */
    private static final NamespacedKey PROP = new NamespacedKey("freeminecraftmodels", "prop");
    private final boolean clean;
    private int cleaned;
    private int built;
    private int boxes;
    private String last = "";
    private final Map<String, Integer> kinds = new HashMap<>();

    Ruins(YewaiPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "ruin");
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
    void tag(String kind, List<Location> containers) {
        built++;
        kinds.merge(kind, 1, Integer::sum);
        if (!containers.isEmpty()) {
            Location l = containers.get(0);
            last = "，最近一座 " + kind + " " + l.getWorld().getName() + " " + l.getBlockX() + "," + l.getBlockY() + "," + l.getBlockZ();
        }
        List<Location> chests = new ArrayList<>(containers.stream().filter(l -> isBox(l.getBlock().getState(false))).toList());
        Collections.shuffle(chests, plugin.rnd());
        for (int i = 0; i < chests.size(); i++) {
            int mult = i >= 2 ? 0 : chests.size() == 1 ? 2 : 1;
            Container c = (Container) chests.get(i).getBlock().getState(false);
            boxes += mult > 0 ? 1 : 0;
            c.getPersistentDataContainer().set(key, PersistentDataType.STRING, kind + ":" + mult);
        }
    }

    /** 箱子、陷阱箱、潜影盒归这里管；木桶留给 BetterStructures 放食物。 */
    static boolean isBox(BlockState s) {
        return s instanceof Chest || s instanceof ShulkerBox;
    }

    String status() {
        return "&f开服以来生成遗迹 " + built + " 座，宝箱 " + boxes + " 个 " + kinds + last + "，清掉隐形摆件 " + cleaned + " 个";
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
