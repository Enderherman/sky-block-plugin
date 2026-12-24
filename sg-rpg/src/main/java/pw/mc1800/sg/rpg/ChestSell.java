package pw.mc1800.sg.rpg;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.block.Barrel;
import org.bukkit.block.Chest;
import org.bukkit.block.ShulkerBox;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

/** 旋风棒：左键箱子 → 聊天框估价 → 点「确认出售」把箱里能回收的东西按 /hs 价格卖掉。 */
final class ChestSell implements Listener {

    private record Pending(String token, Location loc, long expires) {
    }

    private static final long CONFIRM_MS = 30_000;
    private final RpgPlugin plugin;
    private final ShopBridge shop;
    private final Map<UUID, Pending> pending = new HashMap<>();
    private final Map<UUID, Long> spam = new HashMap<>();

    ChestSell(RpgPlugin plugin, ShopBridge shop) {
        this.plugin = plugin;
        this.shop = shop;
    }

    private GearCatalog cat() {
        return plugin.gear();
    }

    private static Inventory inventoryOf(Block b) {
        BlockState st = b.getState();
        if (st instanceof Chest c) return c.getInventory();   // 大箱子会拿到整个双箱
        if (st instanceof Barrel || st instanceof ShulkerBox) return ((Container) st).getInventory();
        return null;
    }

    /** 用一次「假右键」让领地/岛屿保护插件判断能不能开这个箱子。 */
    private static boolean canOpen(Player p, Block b) {
        PlayerInteractEvent probe = new PlayerInteractEvent(p, Action.RIGHT_CLICK_BLOCK,
                new ItemStack(Material.AIR), b, org.bukkit.block.BlockFace.UP, EquipmentSlot.HAND);
        org.bukkit.Bukkit.getPluginManager().callEvent(probe);
        return probe.useInteractedBlock() != Event.Result.DENY;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onLeftClick(PlayerInteractEvent e) {
        if (e.getAction() != Action.LEFT_CLICK_BLOCK || e.getHand() != EquipmentSlot.HAND || e.getClickedBlock() == null) {
            return;
        }
        Player p = e.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (!GearItems.isGear(hand)) return;
        GearCatalog.Piece piece = cat().pieces().get(GearItems.pieceId(hand));
        if (piece == null || !piece.chestSell()) return;
        e.setCancelled(true);
        long now = System.currentTimeMillis();
        Long last = spam.get(p.getUniqueId());
        if (last != null && now - last < 500) return;   // 左键按住会连发
        spam.put(p.getUniqueId(), now);
        if (!GearItems.ownedBy(hand, p.getUniqueId())) {
            plugin.sendActionBar(p, "<red>这不是你的，用不了");
            return;
        }
        Block b = e.getClickedBlock();
        Inventory inv = inventoryOf(b);
        if (inv == null) {
            plugin.sendActionBar(p, "<yellow>对着箱子、木桶或潜影盒左键，就能卖掉里面能回收的东西");
            return;
        }
        if (!shop.available()) {
            plugin.send(p, "<red>系统回收暂时不可用");
            return;
        }
        if (!shop.loaded(p.getUniqueId())) {
            plugin.send(p, "<yellow>回收数据还在加载，稍后再试");
            return;
        }
        if (!canOpen(p, b)) {
            plugin.send(p, "<red>你没有权限打开这个箱子");
            return;
        }
        List<ItemStack> items = new ArrayList<>();
        for (ItemStack it : inv.getContents()) {
            if (shop.sellable(it) && !GearItems.isGear(it)) items.add(it);
        }
        if (items.isEmpty()) {
            plugin.send(p, "<yellow>这个箱子里没有能回收的东西");
            return;
        }
        ShopBridge.Quote q = shop.quote(items);
        boolean remote = shop.remote(p);
        double fee = remote ? q.value() * shop.remoteFee(p) : 0;
        String token = Long.toString(now, 36) + Integer.toString((int) (Math.random() * 1296), 36);
        pending.put(p.getUniqueId(), new Pending(token, b.getLocation(), now + CONFIRM_MS));
        plugin.send(p, "<gradient:#7fdbff:#b19cd9>━━━━━━ 旋风棒 · 卖箱子 ━━━━━━</gradient>");
        plugin.send(p, "<gray>能回收的物品 <white><n></white> 个，约 <gold><money></gold> 金币"
                        + (fee > 0 ? "（已扣远程手续费 <red><fee></red>，在主城卖免手续费）" : ""),
                unparsed("n", String.valueOf(q.items())),
                unparsed("money", GearItems.fmt(Math.floor(q.value() - fee))),
                unparsed("fee", GearItems.fmt(Math.round(fee * 10) / 10.0)));
        plugin.send(p, "<click:run_command:'/dh sellchest " + token + "'><hover:show_text:'<green>点击卖出'>"
                + "<green><bold>[确认出售]</bold></green></hover></click> <gray>30 秒内有效，不能回收的东西留在箱子里");
    }

    void confirm(Player p, String token) {
        Pending pd = pending.remove(p.getUniqueId());
        if (pd == null || !pd.token().equals(token) || pd.expires() < System.currentTimeMillis()) {
            plugin.send(p, "<red>确认已过期，请再用旋风棒左键箱子");
            return;
        }
        if (!pd.loc().getWorld().equals(p.getWorld()) || pd.loc().distanceSquared(p.getLocation()) > 12 * 12) {
            plugin.send(p, "<red>离箱子太远了");
            return;
        }
        Block b = pd.loc().getBlock();
        Inventory inv = inventoryOf(b);
        if (inv == null || !canOpen(p, b)) {
            plugin.send(p, "<red>箱子不在了或没有权限");
            return;
        }
        if (!shop.available() || !shop.loaded(p.getUniqueId())) {
            plugin.send(p, "<red>系统回收暂时不可用");
            return;
        }
        List<ItemStack> items = new ArrayList<>();
        ItemStack[] contents = inv.getContents();
        for (int i = 0; i < contents.length; i++) {
            if (shop.sellable(contents[i]) && !GearItems.isGear(contents[i])) {
                items.add(contents[i].clone());
                inv.setItem(i, null);
            }
        }
        if (items.isEmpty()) {
            plugin.send(p, "<yellow>箱子里已经没有能回收的东西了");
            return;
        }
        boolean remote = shop.remote(p);
        ShopBridge.Result r = shop.sell(p, items, remote);
        int back = 0;
        for (ItemStack it : r.rejected()) {
            back += it.getAmount();
            for (ItemStack left : inv.addItem(it).values()) {
                b.getWorld().dropItemNaturally(b.getLocation().add(0.5, 1, 0.5), left);
            }
        }
        if (r.error() != null) {
            plugin.send(p, "<red>出售失败（" + r.error() + "），物品已放回箱子");
            return;
        }
        int sold = items.stream().mapToInt(ItemStack::getAmount).sum() - back;
        plugin.send(p, "<green>卖出 <white><n></white> 个物品，获得 <gold><money></gold> 金币"
                        + (r.fee() > 0 ? "<gray>（远程手续费 <fee>）" : "")
                        + (back > 0 ? " <yellow>有 <back> 个暂停回收，已放回箱子" : ""),
                unparsed("n", String.valueOf(sold)), unparsed("money", String.valueOf(r.payout())),
                unparsed("fee", GearItems.fmt(Math.round(r.fee() * 10) / 10.0)), unparsed("back", String.valueOf(back)));
        b.getWorld().playSound(b.getLocation(), org.bukkit.Sound.ENTITY_BREEZE_WIND_BURST, 0.8f, 1.2f);
        b.getWorld().spawnParticle(org.bukkit.Particle.GUST, b.getLocation().add(0.5, 1, 0.5), 3, 0.3, 0.3, 0.3, 0);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        pending.remove(e.getPlayer().getUniqueId());
        spam.remove(e.getPlayer().getUniqueId());
    }
}
