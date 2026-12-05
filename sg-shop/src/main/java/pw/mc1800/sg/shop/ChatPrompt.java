package pw.mc1800.sg.shop;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 主城告示牌柜台：右键后在聊天框问数量，玩家输入数字再买/卖。
 * /shangdian buy &lt;商品id&gt; 和 /huishou sell &lt;组id&gt; 触发。
 */
final class ChatPrompt implements Listener {

    private enum Kind { BUY, SELL, SEARCH }

    private record Pending(Kind kind, String id, long expiresMs) {
    }

    private final ShopPlugin plugin;
    private final Map<UUID, Pending> pending = new ConcurrentHashMap<>();

    ChatPrompt(ShopPlugin plugin) {
        this.plugin = plugin;
    }

    private int timeoutSeconds() {
        return Math.max(5, plugin.getConfig().getInt("prompt.timeout-seconds", 30));
    }

    // ---------- 框式提示（和 QuickShop 箱子商店同一个样子），文字都在 config.yml 的 prompt.text ----------

    private String t(String key, String def) {
        return plugin.getConfig().getString("prompt.text." + key, def);
    }

    private void border(Player p) {
        plugin.send(p, t("border", "&5+-----------------------------------------------+"));
    }

    private String prefix() {
        return t("row-prefix", "&5| &r");
    }

    private void row(Player p, String legacy) {
        if (legacy == null || legacy.isEmpty()) {
            return;
        }
        p.sendMessage(Text.color(prefix() + legacy));
    }

    /** 模板里的 {name} 换成物品名组件（客户端语言），其它占位符先填好。 */
    private void nameRow(Player p, String template, Component name, net.kyori.adventure.text.format.NamedTextColor color) {
        if (template == null || template.isEmpty()) {
            return;
        }
        int i = template.indexOf("{name}");
        if (i < 0) {
            row(p, template);
            return;
        }
        Component c = Text.color(prefix() + template.substring(0, i)).append(name.colorIfAbsent(color))
                .append(Text.color("&r" + template.substring(i + 6)));
        p.sendMessage(c);
    }

    /** 「物品：名字 [物品预览]」，[物品预览] 悬停看物品。 */
    private void itemRow(Player p, Component name, ItemStack preview) {
        Component c = Text.color(prefix() + t("item", "物品：")).append(name.colorIfAbsent(net.kyori.adventure.text.format.NamedTextColor.WHITE))
                .append(Component.text(" "))
                .append(Text.color(t("preview", "&3[物品预览]")).hoverEvent(preview.asHoverEvent()));
        p.sendMessage(c);
    }

    private static Component matName(Material m) {
        return Component.translatable(m.translationKey());
    }

    // ---------- 买 ----------

    void askBuy(Player p, String id) {
        ShopMenu menu = plugin.shopMenu();
        ShopMenu.Offer o = menu.find(id);
        if (o == null) {
            plugin.send(p, "&c[商店] 没有这个商品：" + id);
            return;
        }
        String why = menu.lockedReason(o);
        if (why != null) {
            plugin.send(p, "&c[商店] " + why);
            return;
        }
        int max = menu.maxTimes(o);
        Component name = o.name() != null ? Text.color(o.name()) : matName(o.material());
        ItemStack preview = o.kind() == ShopMenu.Kind.SPAWNER ? ShopMenu.spawner(o)
                : new ItemStack(o.material(), Math.max(1, Math.min(64, o.amount())));
        boolean pack = o.kind() == ShopMenu.Kind.ITEM && o.amount() > 1;
        String unit = pack ? "份" : "个";
        border(p);
        row(p, t("header", "商店信息:"));
        row(p, t("owner", "所有者：系统商店"));
        itemRow(p, name, preview);
        if (pack) {
            row(p, Text.fill(t("pack", "每份：{amount} 个"), "{amount}", String.valueOf(o.amount())));
        }
        if (ShopMenu.timed(o.kind())) {
            row(p, Text.fill(t("duration", "时长：每份 +{minutes} 分钟，最多叠到 {max} 分钟"),
                    "{minutes}", String.valueOf(o.minutes()), "{max}", String.valueOf(o.maxMinutes())));
        }
        nameRow(p, Text.fill(t("price-buy", "每{unit}{name}价格{price} 金币"), "{unit}", unit,
                "{price}", Catalog.fmt(o.price())), name, net.kyori.adventure.text.format.NamedTextColor.YELLOW);
        row(p, Text.fill(t("balance", "你的余额：{balance} 金币"), "{balance}", Catalog.fmt(Math.floor(plugin.economy().balance(p)))));
        row(p, t("selling", "这个商店现在正在&d出售&r物品。"));
        border(p);
        plugin.send(p, Text.fill(t("buy-hint", "&a在聊天中输入您想要&b购买&a的数量。您可以购买&e{max}&a{unit}，输入&eall&a以购买全部"),
                "{max}", String.valueOf(max), "{unit}", unit));
        pending.put(p.getUniqueId(), new Pending(Kind.BUY, o.id(), System.currentTimeMillis() + timeoutSeconds() * 1000L));
    }

    // ---------- 搜索 ----------

    void askSearch(Player p) {
        border(p);
        row(p, "&b&l搜索系统商店");
        row(p, "&f输入物品名字的一部分，比如：&e陶瓦&f、&e皮革&f、&e刷怪笼&f、&e蛋");
        border(p);
        plugin.send(p, "&a在聊天中输入要找的东西，输入 &e0 &a取消");
        pending.put(p.getUniqueId(), new Pending(Kind.SEARCH, "", System.currentTimeMillis() + timeoutSeconds() * 1000L));
    }

    // ---------- 卖 ----------

    void askSell(Player p, String groupId) {
        Recycler r = plugin.recycler();
        Catalog.Group g = r.catalog().group(groupId);
        if (g == null) {
            plugin.send(p, "&c[回收] 没有这个回收项：" + groupId);
            return;
        }
        if (!r.loaded(p.getUniqueId())) {
            plugin.msg(p, "loading");
            return;
        }
        if (r.paused().contains(g.id)) {
            plugin.send(p, "&c[回收] " + g.name + " 暂停回收中，请稍后再来");
            return;
        }
        int have = countBase(p, g);
        String u = g.unitName();
        double now = r.unitPriceNow(p.getUniqueId(), g);
        double left = r.fullLeftUnits(p.getUniqueId(), g);
        Component name = Text.color(g.name);
        border(p);
        row(p, t("header", "商店信息:"));
        row(p, t("owner", "所有者：系统商店"));
        itemRow(p, name, new ItemStack(g.icon == null || !g.icon.isItem() ? Material.PAPER : g.icon));
        nameRow(p, Text.fill(t("price-sell", "每{unit}{name}收购价{price} 金币 &7(基础价 {base})"), "{unit}", u,
                "{price}", Catalog.fmt(Math.round(now * 100) / 100.0), "{base}", Catalog.fmt(g.price)),
                name, net.kyori.adventure.text.format.NamedTextColor.YELLOW);
        if (left >= 0) {
            row(p, Text.fill(t("full-left", "今日满价剩余：{left} {unit}"), "{left}", Catalog.fmt(Math.floor(left * 10) / 10), "{unit}", u));
        } else {
            row(p, t("full-left-unlimited", "今日满价剩余：不限"));
        }
        row(p, Text.fill(t("have", "背包数量：{have} 个"), "{have}", String.valueOf(have)));
        row(p, t("buying", "这个商店现在正在&d收购&r物品。"));
        border(p);
        if (have <= 0) {
            plugin.send(p, Text.fill(t("sell-none", "&c你背包里没有可以卖给这个商店的{name}。"), "{name}", g.name));
            return;
        }
        plugin.send(p, Text.fill(t("sell-hint", "&a在聊天中输入您想要&b出售&a的数量。输入&eall&a以出售全部"),
                "{have}", String.valueOf(have)));
        pending.put(p.getUniqueId(), new Pending(Kind.SELL, g.id, System.currentTimeMillis() + timeoutSeconds() * 1000L));
    }

    /** 背包里属于这组的物品，折算成基础物品的个数。 */
    private int countBase(Player p, Catalog.Group g) {
        double n = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) {
            Catalog.Match m = match(it, g);
            if (m != null) {
                n += it.getAmount() * m.count();
            }
        }
        return (int) Math.floor(n + 1e-9);
    }

    private Catalog.Match match(ItemStack it, Catalog.Group g) {
        if (it == null || it.getType().isAir()) {
            return null;
        }
        Catalog.Match m = plugin.recycler().catalog().match(it);
        return m != null && m.group() == g ? m : null;
    }

    private void doSell(Player p, String groupId, int want) {
        Recycler r = plugin.recycler();
        Catalog.Group g = r.catalog().group(groupId);
        if (g == null) {
            return;
        }
        ItemStack[] inv = p.getInventory().getStorageContents();
        List<ItemStack> taken = new ArrayList<>();
        double need = want;
        // 先拿散的（基础物品），再拿压缩块，尽量不多拿
        for (boolean compressed : new boolean[]{false, true}) {
            for (int i = 0; i < inv.length && need > 1e-9; i++) {
                ItemStack it = inv[i];
                Catalog.Match m = match(it, g);
                if (m == null || (m.count() > 1) != compressed) {
                    continue;
                }
                int n = (int) Math.min(it.getAmount(), Math.floor(need / m.count() + 1e-9));
                if (n <= 0) {
                    continue;
                }
                ItemStack part = it.clone();
                part.setAmount(n);
                taken.add(part);
                need -= n * m.count();
                if (n >= it.getAmount()) {
                    inv[i] = null;
                } else {
                    it.setAmount(it.getAmount() - n);
                }
            }
        }
        if (taken.isEmpty()) {
            plugin.send(p, "&c[回收] 背包里的" + g.name + "不够，没有卖出");
            return;
        }
        p.getInventory().setStorageContents(inv);
        Recycler.Sale s = r.sell(p, taken, plugin.recycleGui().isRemote(p));
        plugin.recycleGui().report(p, s);
    }

    // ---------- 聊天 ----------

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        Player p = e.getPlayer();
        Pending pd = pending.get(p.getUniqueId());
        if (pd == null) {
            return;
        }
        if (System.currentTimeMillis() > pd.expiresMs()) {
            pending.remove(p.getUniqueId(), pd);
            return;
        }
        e.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(e.message()).trim().toLowerCase(Locale.ROOT);
        Bukkit.getScheduler().runTask(plugin, () -> handle(p, pd, text));
    }

    private void handle(Player p, Pending pd, String text) {
        if (!p.isOnline() || pending.get(p.getUniqueId()) != pd) {
            return;
        }
        if (text.equals("0") || text.equals("取消") || text.equals("cancel") || text.equals("q")) {
            pending.remove(p.getUniqueId());
            plugin.send(p, "&7已取消");
            return;
        }
        if (pd.kind() == Kind.SEARCH) {
            pending.remove(p.getUniqueId());
            plugin.shopMenu().openSearch(p, text, 0);
            return;
        }
        int n;
        boolean all = text.equals("all") || text.equals("全部");
        if (all && pd.kind() == Kind.SELL) {
            Catalog.Group g = plugin.recycler().catalog().group(pd.id());
            n = g == null ? 0 : countBase(p, g);
        } else if (all) {
            ShopMenu.Offer o = plugin.shopMenu().find(pd.id());
            int afford = o == null || o.price() <= 0 ? 0 : (int) Math.floor(plugin.economy().balance(p) / o.price() + 1e-9);
            n = o == null ? 0 : Math.min(plugin.shopMenu().maxTimes(o), afford);
            if (n < 1) {
                pending.remove(p.getUniqueId());
                plugin.send(p, "&c金币不够，一份也买不起");
                return;
            }
        } else {
            try {
                n = Integer.parseInt(text);
            } catch (NumberFormatException ex) {
                plugin.send(p, "&c请输入数字（输入 0 取消）");
                return;
            }
        }
        if (pd.kind() == Kind.BUY) {
            ShopMenu.Offer o = plugin.shopMenu().find(pd.id());
            int max = o == null ? 0 : plugin.shopMenu().maxTimes(o);
            if (o == null || n < 1 || n > max) {
                plugin.send(p, "&c请输入 1~" + Math.max(1, max) + " 之间的数字（输入 0 取消）");
                return;
            }
            pending.remove(p.getUniqueId());
            plugin.shopMenu().buy(p, o, n);
        } else {
            if (n < 1) {
                plugin.send(p, "&c请输入大于 0 的数字（输入 0 取消）");
                return;
            }
            pending.remove(p.getUniqueId());
            doSell(p, pd.id(), n);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        pending.remove(e.getPlayer().getUniqueId());
    }
}
