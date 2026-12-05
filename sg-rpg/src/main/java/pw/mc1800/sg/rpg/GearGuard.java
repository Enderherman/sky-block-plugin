package pw.mc1800.sg.rpg;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.lang.reflect.Method;
import java.util.Enumeration;
import java.util.Locale;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/** 兑换装备绑定：不能丢、不能上拍卖、不能拿去锻造台/合成台。 */
final class GearGuard implements Listener {

    private final RpgPlugin plugin;

    GearGuard(RpgPlugin plugin) {
        this.plugin = plugin;
    }

    private void deny(Player p, String why) {
        plugin.sendActionBar(p, "<red>兑换装备已绑定，" + why);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (GearItems.isGear(e.getItemDrop().getItemStack())) {
            e.setCancelled(true);
            deny(e.getPlayer(), "不能丢弃");
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        String[] a = e.getMessage().substring(1).trim().split("\\s+");
        if (a.length < 2) {
            return;
        }
        String root = a[0].toLowerCase(Locale.ROOT);
        int c = root.indexOf(':');
        if (c >= 0) {
            root = root.substring(c + 1);
        }
        if (!plugin.gear().auctionCommands().contains(root)
                || !plugin.gear().auctionSubcommands().contains(a[1].toLowerCase(Locale.ROOT))) {
            return;
        }
        // /pm sell 已被 commands.yml 改成拍卖；手上拿着兑换装备就拦下
        if (GearItems.isGear(e.getPlayer().getInventory().getItemInMainHand())) {
            e.setCancelled(true);
            deny(e.getPlayer(), "不能上架拍卖");
        }
    }

    /** 拍卖行/菜单插件（maxlego08 的 zAuctionHouse、zMenu）的界面里不许把兑换装备放进去。 */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p) || !auctionGui(e.getView().getTopInventory().getHolder())) {
            return;
        }
        boolean top = e.getRawSlot() >= 0 && e.getRawSlot() < e.getView().getTopInventory().getSize();
        ItemStack moving = null;
        if (e.isShiftClick() && !top) {
            moving = e.getCurrentItem();
        } else if (top) {
            moving = e.getCursor();
            if (e.getHotbarButton() >= 0) {
                moving = p.getInventory().getItem(e.getHotbarButton());
            }
        }
        if (GearItems.isGear(moving)) {
            e.setCancelled(true);
            deny(p, "不能上架拍卖");
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent e) {
        if (auctionGui(e.getView().getTopInventory().getHolder()) && GearItems.isGear(e.getOldCursor())) {
            e.setCancelled(true);
        }
    }

    private static boolean auctionGui(InventoryHolder h) {
        if (h == null) {
            return false;
        }
        String n = h.getClass().getName().toLowerCase(Locale.ROOT);
        return n.contains("maxlego08") || n.contains("auction");
    }

    /** 兑换装备（比如烈焰棒做的「辣条」）不能被熔炉当燃料烧掉。 */
    @EventHandler(ignoreCancelled = true)
    public void onBurn(org.bukkit.event.inventory.FurnaceBurnEvent e) {
        if (GearItems.isGear(e.getFuel())) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onSmith(PrepareSmithingEvent e) {
        for (ItemStack it : e.getInventory().getContents()) {
            if (GearItems.isGear(it)) {
                e.setResult(null);
                return;
            }
        }
    }

    @EventHandler
    public void onCraft(PrepareItemCraftEvent e) {
        for (ItemStack it : e.getInventory().getMatrix()) {
            if (GearItems.isGear(it)) {
                e.getInventory().setResult(null);
                return;
            }
        }
    }

    // ---------- zAuctionHouse 上架事件（不同版本包名不同，用反射找） ----------

    /** 在 zAuctionHouse 的 jar 里找名叫 AuctionPreSellEvent 的事件类，找到就监听，上架兑换装备时取消。 */
    void hookAuction() {
        Plugin ah = plugin.getServer().getPluginManager().getPlugin("zAuctionHouse");
        if (ah == null) {
            return;
        }
        try {
            File f = new File(ah.getClass().getProtectionDomain().getCodeSource().getLocation().toURI());
            String found = null;
            try (JarFile jar = new JarFile(f)) {
                Enumeration<JarEntry> en = jar.entries();
                while (en.hasMoreElements()) {
                    String n = en.nextElement().getName();
                    if (n.endsWith("/AuctionPreSellEvent.class")) {
                        found = n.substring(0, n.length() - 6).replace('/', '.');
                        break;
                    }
                }
            }
            if (found == null) {
                plugin.getLogger().warning("zAuctionHouse 里没找到 AuctionPreSellEvent，只靠指令和界面拦截上架");
                return;
            }
            Class<?> cls = Class.forName(found, true, ah.getClass().getClassLoader());
            if (!Event.class.isAssignableFrom(cls) || !Cancellable.class.isAssignableFrom(cls)) {
                plugin.getLogger().warning(found + " 不是可取消事件，跳过");
                return;
            }
            @SuppressWarnings("unchecked")
            Class<? extends Event> ec = (Class<? extends Event>) cls;
            plugin.getServer().getPluginManager().registerEvent(ec, this, EventPriority.LOWEST, (l, ev) -> {
                if (!ec.isInstance(ev)) {
                    return;
                }
                ItemStack it = null;
                Player who = null;
                for (Method m : ev.getClass().getMethods()) {
                    if (m.getParameterCount() != 0) {
                        continue;
                    }
                    try {
                        if (ItemStack.class.isAssignableFrom(m.getReturnType()) && it == null) {
                            it = (ItemStack) m.invoke(ev);
                        } else if (Player.class.isAssignableFrom(m.getReturnType()) && who == null) {
                            who = (Player) m.invoke(ev);
                        }
                    } catch (ReflectiveOperationException | RuntimeException ignored) {
                        // 读不到就算了
                    }
                }
                if (GearItems.isGear(it)) {
                    ((Cancellable) ev).setCancelled(true);
                    if (who != null) {
                        deny(who, "不能上架拍卖");
                    }
                }
            }, plugin, false);
            plugin.getLogger().info("已监听 zAuctionHouse 上架事件 " + found);
        } catch (Exception | LinkageError ex) {
            plugin.getLogger().warning("监听 zAuctionHouse 上架事件失败（" + ex + "），只靠指令和界面拦截上架");
        }
    }
}
