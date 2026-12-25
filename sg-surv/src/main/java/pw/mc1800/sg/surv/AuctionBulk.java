package pw.mc1800.sg.surv;

import fr.maxlego08.zauctionhouse.api.AuctionPlugin;
import fr.maxlego08.zauctionhouse.api.economy.AuctionEconomy;
import fr.maxlego08.zauctionhouse.api.event.events.remove.AuctionPreRemoveExpiredItemEvent;
import fr.maxlego08.zauctionhouse.api.event.events.remove.AuctionPreRemoveListedItemEvent;
import fr.maxlego08.zauctionhouse.api.event.events.remove.AuctionPreRemovePurchasedItemEvent;
import fr.maxlego08.zauctionhouse.api.event.events.remove.CancelledRemoveEvent;
import fr.maxlego08.zauctionhouse.api.item.ItemType;
import fr.maxlego08.zauctionhouse.api.item.items.AuctionItem;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.Plugin;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * /pm sell 价格 数量：数量超过手上那一叠时，从背包里找一模一样的物品凑够，合成一份上架。
 * 拍卖行自己的指令只认手上那一叠，写多了会悄悄改成手上的数量。这里只负责挑格子，
 * 价格、件数上限、黑名单、税和扣物品仍由拍卖行的上架接口做（扣之前它会逐格再核对一次）。
 * 数量不超过手上那一叠时不插手。
 * 取回多组的一份时，拍卖行只看有没有一个空格，放不下的会掉在地上；这里改成整份都放得下才给。
 * 单独一个类：没装拍卖行时不会加载。
 */
final class AuctionBulk implements Listener {

    private static final Set<String> ROOTS = Set.of("pm", "ah", "hdv", "auction", "zauction", "zauctionhouse");
    private static final Set<String> SUBS = Set.of("sell", "s", "vendre");
    private static final String PREFIX = "<gradient:#ffb347:#ffcc33><bold>拍卖行</bold></gradient> <dark_gray>» ";
    /** 背包主体 36 格，不算护甲和副手 */
    private static final int SLOTS = 36;

    private final Plugin plugin;
    /** 正在上架的玩家，上一份处理完才能再来一份 */
    private final Set<UUID> busy = new HashSet<>();

    AuctionBulk(Plugin plugin) {
        this.plugin = plugin;
    }

    // HIGHEST：等在线时长、绑定装备这些拦截先判完
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        String[] a = e.getMessage().substring(1).trim().split("\\s+");
        if (a.length < 4) return;
        String root = a[0].toLowerCase(Locale.ROOT);
        root = root.substring(root.indexOf(':') + 1);
        if (!ROOTS.contains(root) || !SUBS.contains(a[1].toLowerCase(Locale.ROOT))) return;
        int want;
        try {
            want = Integer.parseInt(a[3]);
        } catch (NumberFormatException ex) {
            return;
        }
        Player p = e.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand.getType().isAir() || want <= hand.getAmount()) return;
        if (!p.hasPermission("zauctionhouse.sell")) return;
        if (!(Bukkit.getPluginManager().getPlugin("zAuctionHouse") instanceof AuctionPlugin ah) || !ah.isEnabled()) return;

        BigDecimal price = ah.getConfiguration().getNumberMultiplicationConfiguration().parseNumber(a[2]);
        AuctionEconomy economy = a.length > 4
                ? ah.getEconomyManager().getEconomy(a[4]).orElse(null)
                : ah.getEconomyManager().getDefaultEconomy(ItemType.AUCTION);
        // 价格或货币写错：交给拍卖行自己报错，它不会上架
        if (price == null || economy == null) return;

        e.setCancelled(true);
        sell(p, ah, hand, want, price, economy);
    }

    private void sell(Player p, AuctionPlugin ah, ItemStack hand, int want, BigDecimal price, AuctionEconomy economy) {
        UUID id = p.getUniqueId();
        if (busy.contains(id)) {
            tell(p, "<yellow>上一份还在上架，请稍等一下");
            return;
        }
        Map<Integer, ItemStack> picked = new LinkedHashMap<>();
        int have = pick(p.getInventory(), hand, want, picked);
        if (have < want) {
            tell(p, "<red>背包里一样的物品只有 <white>" + have + "<red> 个，还差 <white>" + (want - have) + "<red> 个，没有上架");
            return;
        }
        long expiration = ah.getConfiguration().getSellExpiration().getExpiration(p);
        long expiredAt = expiration > 0 ? System.currentTimeMillis() + expiration * 1000L : 0L;
        busy.add(id);
        try {
            ah.getAuctionManager().getSellService().sellAuctionItems(p, price, expiredAt, picked, economy)
                    .whenComplete((r, ex) -> done(id));
        } catch (RuntimeException ex) {
            busy.remove(id);
            throw ex;
        }
    }

    private static void tell(Player p, String text) {
        p.sendMessage(MiniMessage.miniMessage().deserialize(PREFIX + text));
    }

    private void done(UUID id) {
        if (Bukkit.isPrimaryThread()) {
            busy.remove(id);
        } else if (plugin.isEnabled()) {
            Bukkit.getScheduler().runTask(plugin, () -> busy.remove(id));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onListed(AuctionPreRemoveListedItemEvent e) {
        needRoom(e);
    }

    @EventHandler(ignoreCancelled = true)
    public void onExpired(AuctionPreRemoveExpiredItemEvent e) {
        needRoom(e);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPurchased(AuctionPreRemovePurchasedItemEvent e) {
        needRoom(e);
    }

    private void needRoom(CancelledRemoveEvent e) {
        if (!(e.getItem() instanceof AuctionItem it) || it.getItemStacks().size() < 2) return;
        Player p = e.getPlayer();
        int over = overflow(p.getInventory(), it.getItemStacks());
        if (over == 0) return;
        e.setCancelled(true);
        tell(p, "<red>背包放不下这一份，还多出 <white>" + over + "<red> 个，请先腾出空位（东西还在拍卖行里）");
    }

    /** 把这些物品放进背包会多出多少个；在副本上算，不动真背包。 */
    private static int overflow(PlayerInventory inv, List<ItemStack> items) {
        ItemStack[] slots = inv.getStorageContents();
        for (int i = 0; i < slots.length; i++) {
            if (slots[i] != null) slots[i] = slots[i].clone();
        }
        int over = 0;
        for (ItemStack it : items) {
            if (it == null) continue;
            int left = it.getAmount();
            int max = Math.min(it.getMaxStackSize(), inv.getMaxStackSize());
            for (ItemStack s : slots) {
                if (left == 0) break;
                if (s == null || s.getAmount() >= max || !s.isSimilar(it)) continue;
                int put = Math.min(left, max - s.getAmount());
                s.setAmount(s.getAmount() + put);
                left -= put;
            }
            for (int i = 0; i < slots.length && left > 0; i++) {
                if (slots[i] != null && !slots[i].getType().isAir()) continue;
                slots[i] = it.clone();
                slots[i].setAmount(Math.min(left, max));
                left -= slots[i].getAmount();
            }
            over += left;
        }
        return over;
    }

    /** 先拿手上的，再按格子顺序找一模一样的；返回一共有多少个（不够时也数完，好告诉玩家差几个）。 */
    private static int pick(PlayerInventory inv, ItemStack hand, int want, Map<Integer, ItemStack> picked) {
        int held = inv.getHeldItemSlot();
        int have = 0;
        for (int i = -1; i < SLOTS; i++) {
            int slot = i < 0 ? held : i;
            if (i == held) continue;
            ItemStack it = inv.getItem(slot);
            if (it == null || !it.isSimilar(hand)) continue;
            int take = Math.min(want - have, it.getAmount());
            if (take <= 0) break;
            ItemStack part = it.clone();
            part.setAmount(take);
            picked.put(slot, part);
            have += take;
        }
        return have;
    }
}
