package pw.mc1800.sg.qiugou;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class QiugouPlugin extends JavaPlugin implements Listener {

    static final MiniMessage MM = MiniMessage.miniMessage();

    Store store;
    private Economy eco;

    double fee;
    double tax;
    boolean taxRefund;
    double minPrice;
    double maxPrice;
    int maxQty;
    int maxOrders;
    long expireMs;
    final Set<Material> blocked = new HashSet<>();
    String broadcast;
    String title;
    String prefix;
    String auctionCmd;
    String auctionPrefix;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadSettings();
        RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
        eco = rsp == null ? null : rsp.getProvider();
        if (eco == null) {
            getLogger().severe("没找到 Vault 经济服务，求购功能停用");
        }
        store = new Store(new File(getDataFolder(), "orders.yml"), getLogger());
        store.load();
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(new Gui.Listener(this), this);
        Bukkit.getScheduler().runTaskTimer(this, this::expireTick, 20L * 30, 20L * 60);
        getLogger().info("求购市场已启用：" + store.orders.size() + " 条求购");
    }

    @Override
    public void onDisable() {
        if (store != null) {
            store.save();
        }
    }

    void loadSettings() {
        reloadConfig();
        var c = getConfig();
        fee = c.getDouble("publish-fee", 50);
        tax = c.getDouble("tax-rate", 0.05);
        taxRefund = c.getBoolean("tax-refund", true);
        minPrice = c.getDouble("min-price", 0.1);
        maxPrice = c.getDouble("max-price", 1_000_000);
        maxQty = c.getInt("max-quantity", 6400);
        maxOrders = c.getInt("max-orders-per-player", 5);
        expireMs = c.getLong("expire-hours", 168) * 3600_000L;
        blocked.clear();
        for (String s : c.getStringList("blocked-materials")) {
            Material m = Material.matchMaterial(s);
            if (m != null) {
                blocked.add(m);
            }
        }
        broadcast = c.getString("broadcast", "");
        title = c.getString("gui-title", "求购市场");
        prefix = c.getString("prefix", "<dark_purple>[求购]</dark_purple> ");
        auctionCmd = c.getString("auction-command", "zauctionhouse");
        auctionPrefix = c.getString("auction-prefix", "<gold>[拍卖]</gold> ");
    }

    // ---------- 文字 ----------

    void tell(CommandSender to, String mini, TagResolver... r) {
        to.sendMessage(MM.deserialize(prefix + mini, r));
    }

    static Component itemName(ItemStack s) {
        if (s.hasItemMeta() && s.getItemMeta().hasDisplayName()) {
            return s.getItemMeta().displayName();
        }
        return Component.translatable(s.getType().translationKey());
    }

    static TagResolver item(ItemStack s) {
        return Placeholder.component("item", itemName(s));
    }

    static TagResolver num(String key, Object v) {
        return Placeholder.unparsed(key, String.valueOf(v));
    }

    // ---------- 经济 ----------

    private boolean withdraw(OfflinePlayer p, double amt) {
        if (eco == null) {
            return false;
        }
        if (amt <= 0) {
            return true;
        }
        if (!eco.has(p, amt)) {
            return false;
        }
        EconomyResponse r = eco.withdrawPlayer(p, amt);
        return r != null && r.transactionSuccess();
    }

    private boolean deposit(OfflinePlayer p, double amt) {
        if (eco == null) {
            return false;
        }
        if (amt <= 0) {
            return true;
        }
        EconomyResponse r = eco.depositPlayer(p, amt);
        return r != null && r.transactionSuccess();
    }

    // ---------- 业务 ----------

    void publish(Player p, double price, int qty, String usage) {
        if (eco == null) {
            tell(p, "<red>经济系统没连上，暂时不能发布求购");
            return;
        }
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            tell(p, "<red>请先把要收购的物品拿在手上，再输入 <white>" + usage + " <单价> <数量>");
            return;
        }
        if (blocked.contains(hand.getType())) {
            tell(p, "<red>这个物品不能求购");
            return;
        }
        if (hand.getItemMeta() instanceof Damageable d && d.hasDamage() && d.getDamage() > 0) {
            tell(p, "<red>请拿一个没有耐久损耗的样品");
            return;
        }
        price = Money.round(price);
        if (price < minPrice || price > maxPrice) {
            tell(p, "<red>单价要在 <min> ~ <max> 之间", num("min", Money.fmt(minPrice)), num("max", Money.fmt(maxPrice)));
            return;
        }
        if (qty < 1 || qty > maxQty) {
            tell(p, "<red>数量要在 1 ~ <max> 之间", num("max", maxQty));
            return;
        }
        if (store.countOf(p.getUniqueId()) >= maxOrders) {
            tell(p, "<red>你同时最多只能有 <max> 条求购，先取消或等旧的收完", num("max", maxOrders));
            return;
        }
        double goods = Money.round(price * qty);
        double cut = Money.round(goods * tax);
        double cost = Money.round(goods + cut + fee);
        if (!withdraw(p, cost)) {
            tell(p, "<red>余额不够：需要 <cost>（货款 <goods> + 手续费 <cut> + 发布费 <fee>）",
                    num("cost", Money.fmt(cost)), num("goods", Money.fmt(goods)), num("cut", Money.fmt(cut)), num("fee", Money.fmt(fee)));
            return;
        }
        ItemStack t = hand.clone();
        t.setAmount(1);
        long now = System.currentTimeMillis();
        Order o = new Order(store.nextId(), p.getUniqueId(), p.getName(), t, price, qty, qty, now, now + expireMs, tax, cut);
        store.orders.put(o.id, o);
        store.save();
        getLogger().info(p.getName() + " 发布求购 " + o.id + "：" + t.getType() + " ×" + qty + " 单价 " + price + "，扣 " + cost);
        tell(p, "<green>求购已上架：<item> ×<qty>，单价 <price>。已预扣货款 <goods>、手续费 <cut>、发布费 <fee>。",
                item(t), num("qty", qty), num("price", Money.fmt(price)), num("goods", Money.fmt(goods)),
                num("cut", Money.fmt(cut)), num("fee", Money.fmt(fee)));
        if (broadcast != null && !broadcast.isBlank()) {
            Component msg = MM.deserialize(broadcast, item(t), num("qty", qty), num("price", Money.fmt(price)),
                    num("player", p.getName()));
            Bukkit.getServer().sendMessage(msg);
        }
    }

    static int countSimilar(PlayerInventory inv, ItemStack t) {
        int n = 0;
        for (ItemStack s : inv.getStorageContents()) {
            if (s != null && s.isSimilar(t)) {
                n += s.getAmount();
            }
        }
        return n;
    }

    private static void removeSimilar(PlayerInventory inv, ItemStack t, int n) {
        ItemStack[] c = inv.getStorageContents();
        for (int i = 0; i < c.length && n > 0; i++) {
            ItemStack s = c[i];
            if (s != null && s.isSimilar(t)) {
                int take = Math.min(n, s.getAmount());
                s.setAmount(s.getAmount() - take);
                c[i] = s.getAmount() <= 0 ? null : s;
                n -= take;
            }
        }
        inv.setStorageContents(c);
    }

    /** 交货。want = 最多交多少。 */
    void deliver(Player seller, String orderId, int want) {
        Order o = store.orders.get(orderId);
        if (o == null) {
            tell(seller, "<red>这条求购已经没了");
            return;
        }
        if (o.buyer.equals(seller.getUniqueId())) {
            tell(seller, "<red>不能给自己的求购交货");
            return;
        }
        int have = countSimilar(seller.getInventory(), o.template);
        int n = Math.min(Math.min(want, have), o.remaining);
        if (n <= 0) {
            tell(seller, "<red>你背包里没有一模一样的 <item>", item(o.template));
            return;
        }
        double gross = Money.round(n * o.price);
        removeSimilar(seller.getInventory(), o.template, n);
        if (!deposit(seller, gross)) {
            // 打款失败：把东西还回去
            ItemStack back = o.template.clone();
            back.setAmount(n);
            seller.getInventory().addItem(back).values().forEach(l -> seller.getWorld().dropItem(seller.getLocation(), l));
            tell(seller, "<red>打款失败，物品已退回，请稍后再试");
            return;
        }
        double cut = o.takeTax(n);
        o.remaining -= n;
        store.mail(o.buyer, o.template, n);
        boolean done = o.remaining <= 0;
        if (done) {
            store.orders.remove(o.id);
        }
        store.save();
        getLogger().info(seller.getName() + " 向 " + o.buyerName + " 的求购 " + o.id + " 交货 " + n + "，得 " + gross + "（收购人预付手续费用掉 " + cut + "）");
        tell(seller, "<green>交货 <item> ×<n>，到手 <gross>",
                item(o.template), num("n", n), num("gross", Money.fmt(gross)));
        Player buyer = Bukkit.getPlayer(o.buyer);
        if (buyer != null) {
            tell(buyer, "<green><seller> 给你交了 <item> ×<n><gray><done>",
                    num("seller", seller.getName()), item(o.template), num("n", n), num("done", done ? "，这条求购已收满" : "，还差 " + o.remaining));
            claim(buyer, true);
        }
    }

    /** 编号写 q36、Q36 或 36 都行。 */
    private static String orderId(String s) {
        String id = s.toLowerCase(Locale.ROOT);
        return id.matches("\\d+") ? "q" + id : id;
    }

    void cancel(CommandSender who, String orderId) {
        Order o = store.orders.get(orderId);
        if (o == null) {
            tell(who, "<red>这条求购已经没了");
            return;
        }
        boolean own = who instanceof Player p && p.getUniqueId().equals(o.buyer);
        if (!own && !who.hasPermission("sg.qiugou.admin")) {
            tell(who, "<red>只能取消自己的求购");
            return;
        }
        double amt = refundAndRemove(o, "已取消");
        tell(who, "<yellow>求购已取消，退回 <amt>（发布费不退）", num("amt", Money.fmt(amt)));
    }

    /** 退还的钱：剩余货款，开了 tax-refund 再加上没用掉的手续费。 */
    double refundOf(Order o) {
        return Money.round(o.escrow() + (taxRefund ? o.taxHeld : 0));
    }

    private double refundAndRemove(Order o, String why) {
        double amt = refundOf(o);
        store.orders.remove(o.id);
        store.save();
        OfflinePlayer buyer = Bukkit.getOfflinePlayer(o.buyer);
        if (!deposit(buyer, amt)) {
            getLogger().severe("退款失败！" + o.buyerName + " 求购 " + o.id + " 应退 " + amt + "，请手动补给");
        } else {
            getLogger().info("求购 " + o.id + "（" + o.buyerName + "）" + why + "，退款 " + amt);
        }
        return amt;
    }

    private void expireTick() {
        long now = System.currentTimeMillis();
        List<Order> exp = new ArrayList<>();
        for (Order o : store.all()) {
            if (o.expires <= now) {
                exp.add(o);
            }
        }
        for (Order o : exp) {
            double amt = refundAndRemove(o, "到期");
            Player p = Bukkit.getPlayer(o.buyer);
            if (p != null) {
                tell(p, "<yellow>你的求购 <item> 到期下架了，退回 <amt>", item(o.template), num("amt", Money.fmt(amt)));
            }
        }
    }

    /** 把待领取的货放进背包，放不下的继续留着。 */
    void claim(Player p, boolean quiet) {
        List<ItemStack> list = store.mailbox.get(p.getUniqueId());
        if (list == null || list.isEmpty()) {
            if (!quiet) {
                tell(p, "<gray>没有待领取的货");
            }
            return;
        }
        int got = 0;
        Iterator<ItemStack> it = list.iterator();
        List<ItemStack> left = new ArrayList<>();
        while (it.hasNext()) {
            ItemStack s = it.next();
            int amt = s.getAmount();
            HashMap<Integer, ItemStack> rest = p.getInventory().addItem(s.clone());
            int notIn = rest.values().stream().mapToInt(ItemStack::getAmount).sum();
            got += amt - notIn;
            left.addAll(rest.values());
        }
        if (left.isEmpty()) {
            store.mailbox.remove(p.getUniqueId());
        } else {
            store.mailbox.put(p.getUniqueId(), left);
        }
        store.save();
        if (got > 0) {
            tell(p, "<green>已领取 <n> 个收购到的物品", num("n", got));
        }
        if (!left.isEmpty()) {
            tell(p, "<yellow>背包满了，还有 <n> 个没领，清出空位后输入 <white>/pm ling", num("n", store.mailCount(p.getUniqueId())));
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (p.isOnline() && store.mailCount(p.getUniqueId()) > 0) {
                tell(p, "<green>你有 <n> 个收购到的物品待领取，输入 <white>/pm ling</white> 领取", num("n", store.mailCount(p.getUniqueId())));
            }
        }, 60L);
    }

    // ---------- 命令 ----------

    /** 发布求购，/pm buy 和旧的 /qg fabu 共用。usage 是玩家输入的指令前缀，提示里照着写。 */
    private void post(Player p, String[] args, String usage) {
        if (args.length < 3) {
            tell(p, "<yellow>手持要收购的物品，输入 <white>" + usage + " <单价> <数量></white>，例如 <white>" + usage + " 3 640");
            return;
        }
        double price;
        int qty;
        try {
            price = Double.parseDouble(args[1]);
            qty = Integer.parseInt(args[2]);
        } catch (NumberFormatException ex) {
            tell(p, "<red>单价和数量要写数字，例如 <white>" + usage + " 3 640");
            return;
        }
        publish(p, price, qty, usage);
    }

    /**
     * /pm：拍卖和求购共用。不带参数打开拍卖行，sell 转给拍卖行上架；
     * buy 不带参数打开求购市场、带单价数量发布求购，my 我的求购，cancel 取消，ling 领收到的货。
     * 其余原样转给拍卖行，所以这里的名字不能和拍卖行的子指令重复（它的 claim 是领卖出的钱）。
     */
    private void pm(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("只能玩家使用");
            return;
        }
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "" -> p.performCommand(auctionCmd);
            case "buy", "求购" -> {
                if (args.length < 2) {
                    Gui.open(this, p, 0, false);
                } else {
                    post(p, args, "/pm buy");
                }
            }
            case "my", "wode" -> Gui.open(this, p, 0, true);
            case "cancel", "quxiao" -> {
                if (args.length < 2) {
                    Gui.open(this, p, 0, true);
                } else {
                    cancel(p, orderId(args[1]));
                }
            }
            case "ling" -> claim(p, false);
            case "sell" -> {
                if (p.getInventory().getItemInMainHand().getType().isAir()) {
                    p.sendMessage(MM.deserialize(auctionPrefix + "<red>请先把要卖的物品拿在手上，再输入 <white>/pm sell <价格> <数量>"));
                } else if (args.length < 2) {
                    p.sendMessage(MM.deserialize(auctionPrefix + "<yellow>手持要卖的物品，输入 <white>/pm sell <价格> <数量></white>，例如 <white>/pm sell 100 16</white>，数量不写就卖整组"));
                } else {
                    p.performCommand(auctionCmd + " sell " + String.join(" ", List.of(args).subList(1, args.length)));
                }
            }
            default -> p.performCommand(auctionCmd + " " + String.join(" ", args));
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("pm")) {
            pm(sender, args);
            return true;
        }
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("reload")) {
            if (!sender.hasPermission("sg.qiugou.admin")) {
                tell(sender, "<red>没有权限");
                return true;
            }
            loadSettings();
            tell(sender, "<green>配置已重载");
            return true;
        }
        if (sub.equals("cancel") && args.length >= 2) {
            cancel(sender, orderId(args[1]));
            return true;
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage("只能玩家使用");
            return true;
        }
        switch (sub) {
            case "", "open", "list" -> Gui.open(this, p, 0, false);
            case "wode", "my" -> Gui.open(this, p, 0, true);
            case "ling", "claim" -> claim(p, false);
            case "fabu", "post", "发布" -> post(p, args, "/" + label.toLowerCase(Locale.ROOT) + " " + sub);
            default -> tell(p, "<yellow>/pm buy 打开求购市场 · /pm buy <单价> <数量> 发布 · /pm my 我的求购 · /pm cancel <编号> 取消 · /pm ling 领货");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (command.getName().equalsIgnoreCase("pm")) {
            if (args.length == 1) {
                return List.of("sell", "buy", "my", "cancel", "ling").stream().filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
            }
            if (args.length == 2 && args[0].equalsIgnoreCase("cancel") && sender instanceof Player p) {
                return store.all().stream().filter(o -> o.buyer.equals(p.getUniqueId())).map(o -> o.id)
                        .filter(id -> id.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
            }
            boolean sell = args[0].equalsIgnoreCase("sell");
            if (!sell && !args[0].equalsIgnoreCase("buy")) {
                return List.of();
            }
            if (args.length == 2) {
                return List.of(sell ? "<价格>" : "<单价>");
            }
            if (args.length == 3) {
                return List.of("<数量>");
            }
            return List.of();
        }
        if (args.length == 1) {
            List<String> l = new ArrayList<>(List.of("fabu", "ling", "wode"));
            if (sender.hasPermission("sg.qiugou.admin")) {
                l.add("reload");
            }
            return l.stream().filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("fabu")) {
            return List.of("<单价>");
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("fabu")) {
            return List.of("<数量>");
        }
        return List.of();
    }
}
