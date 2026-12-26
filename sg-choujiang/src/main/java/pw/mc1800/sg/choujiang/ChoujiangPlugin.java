package pw.mc1800.sg.choujiang;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.Statistic;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;

/** 抽奖。奖品先记进存档再发，背包满了留着下次领，断电也不会白花钱。 */
public final class ChoujiangPlugin extends JavaPlugin implements Listener {

    /** SG-RPG 给兑换装备打的标记，用来看玩家是不是已经有了。 */
    static final NamespacedKey GEAR = new NamespacedKey("sgrpg", "gear");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("M 月 d 日 HH:mm").withZone(DrawLog.ZONE);

    /** 一次抽奖的结果：头奖可能一下给好几样。 */
    record Result(boolean jackpot, List<Prize> prizes, int tickets) {
    }

    private Economy economy;
    private Pool pool;
    private Book book;
    private DrawLog log;
    private Looks looks;
    private Skins skins;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        var rsp = getServer().getServicesManager().getRegistration(Economy.class);
        economy = rsp == null ? null : rsp.getProvider();
        if (economy == null || !read()) {
            getLogger().severe("抽奖没有启动");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        book = new Book(new File(getDataFolder(), "state.yml"), getLogger());
        log = new DrawLog(new File(getDataFolder(), "logs"), getConfig().getInt("log-days", 90), getLogger());
        log.clean();
        looks = new Looks(this);
        skins = new Skins(this);
        backfill();
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(skins, this);
        getServer().getScheduler().runTaskTimer(this, looks::tick, 40, 4);
        getServer().getScheduler().runTaskTimer(this, log::clean, 20L * 3600 * 6, 20L * 3600 * 6);
        getLogger().info("抽奖 " + pool.periods().size() + " 期，奖品 " + pool.prizes().size() + " 种，" + (open() ? "开着：" + Text.plain(period().name()) : "没开"));
    }

    @Override
    public void onDisable() {
        for (Player p : getServer().getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder(false) instanceof Menu) {
                p.closeInventory();
            }
        }
    }

    private boolean read() {
        reloadConfig();
        try {
            pool = Pool.read(getConfig());
            return true;
        } catch (RuntimeException e) {
            getLogger().log(Level.SEVERE, "config.yml 有问题，没有读进去", e);
            return false;
        }
    }

    Pool pool() {
        return pool;
    }

    Book book() {
        return book;
    }

    Skins skins() {
        return skins;
    }

    DrawLog log() {
        return log;
    }

    Economy economy() {
        return economy;
    }

    int price() {
        return getConfig().getInt("price");
    }

    boolean open() {
        return book.opened() > 0 && !book.paused();
    }

    int index() {
        return book.opened() > 0 ? pool.index(book.opened(), System.currentTimeMillis()) : 0;
    }

    Pool.Period period() {
        return pool.periods().get(index());
    }

    /** 这一期哪天结束；后面没排新的就是空的。 */
    String ends() {
        int i = index();
        return book.opened() > 0 && i + 1 < pool.periods().size() ? DAY.format(Instant.ofEpochMilli(pool.endOf(book.opened(), i))) : "";
    }

    /** 一期开着的时候往头奖里加了武器外观，以前抽中过这期头奖的人补上。看有没有头奖的第一样，那一样只有抽中头奖才会记。 */
    private void backfill() {
        if (book.opened() == 0) {
            return;
        }
        boolean changed = false;
        for (Pool.Period q : pool.periods().subList(0, index() + 1)) {
            for (UUID id : book.players()) {
                if (!book.has(id, q.jackpot().getFirst())) {
                    continue;
                }
                List<String> add = q.jackpot().stream().filter(s -> pool.prizes().get(s).kind() == Prize.Kind.SKIN && !book.has(id, s)).toList();
                if (add.isEmpty()) {
                    continue;
                }
                add.forEach(s -> book.own(id, s));
                List<String> news = new ArrayList<>(book.news(id));
                news.addAll(add);
                book.news(id, news);
                getLogger().info("补发头奖外观：" + id + " " + add);
                changed = true;
            }
        }
        if (changed) {
            book.save();
        }
    }

    void later(Runnable r) {
        getServer().getScheduler().runTask(this, r);
    }

    // ---------- 抽 ----------

    boolean owns(Player p, Prize z) {
        if (book.has(p.getUniqueId(), z.id())) {
            return true;
        }
        return z.kind() == Prize.Kind.GEAR && (carries(p.getInventory(), z.ref()) || carries(p.getEnderChest(), z.ref()));
    }

    private static boolean carries(Inventory inv, String gear) {
        for (ItemStack it : inv.getContents()) {
            if (it != null && gear.equals(it.getPersistentDataContainer().get(GEAR, PersistentDataType.STRING))) {
                return true;
            }
        }
        return false;
    }

    List<String> cosmeticsLeft(Player p) {
        return period().cosmetic().stream().filter(id -> !owns(p, pool.prizes().get(id))).toList();
    }

    /** 抽 n 次，先用券，不够的用金币。钱不够或没开返回空。 */
    List<Result> draw(Player p, int n) {
        UUID id = p.getUniqueId();
        if (!open()) {
            p.sendMessage(Text.c("&c抽奖现在没开"));
            return List.of();
        }
        int byTicket = Math.min(n, book.tickets(id));
        long cost = (long) price() * (n - byTicket);
        if (cost > 0 && !economy.withdrawPlayer(p, cost).transactionSuccess()) {
            p.sendMessage(Text.c("&c金币不够，还要 " + String.format("%,d", cost) + " 金币"));
            return List.of();
        }
        book.addTickets(id, -byTicket);
        List<Result> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Result r = one(p);
            out.add(r);
            List<String> names = new ArrayList<>(r.prizes().stream().map(z -> Text.plain(z.name())).toList());
            if (r.tickets() > 0) {
                names.add("抽奖券 x" + r.tickets());
            }
            log.add(id, p.getName(), (r.jackpot() ? "【头奖】" : "") + String.join("、", names), i < byTicket ? "券" : price() + " 金币");
        }
        if (!book.save()) {
            p.sendMessage(Text.c("&c存档出了点问题，奖品先记着，请告诉服主"));
            return out;
        }
        claim(p);
        for (Result r : out) {
            if (r.jackpot()) {
                List<String> names = new ArrayList<>(r.prizes().stream().map(Prize::name).toList());
                if (r.tickets() > 0) {
                    names.add("&e抽奖券 x" + r.tickets());
                }
                getServer().broadcast(Text.c("&6[抽奖] &f恭喜 &e" + p.getName() + " &f抽到头奖：" + String.join("&f、", names) + "&f！"));
                p.playSound(p, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1);
            }
        }
        return out;
    }

    private Result one(Player p) {
        UUID id = p.getUniqueId();
        Pool.Period now = period();
        Odds.Drawn d = pool.odds().draw(ThreadLocalRandom.current(), book.since(id), cosmeticsLeft(p), now.block());
        if (d.tier() != Odds.Tier.JACKPOT) {
            book.since(id, book.since(id) + 1);
            Prize z = pool.prizes().get(d.picked());
            grant(id, z);
            return new Result(false, List.of(z), 0);
        }
        book.since(id, 0);
        List<Prize> got = new ArrayList<>(missing(p, now.jackpot()));
        int tickets = 0;
        if (got.size() < now.jackpot().size()) {
            List<Prize> spare = missing(p, now.spare());
            if (spare.isEmpty()) {
                tickets = getConfig().getInt("fallback-tickets", 10);
                book.addTickets(id, tickets);
            } else {
                got.add(spare.getFirst());
            }
        }
        got.forEach(z -> grant(id, z));
        return new Result(true, got, tickets);
    }

    private List<Prize> missing(Player p, List<String> ids) {
        return ids.stream().map(pool.prizes()::get).filter(z -> !owns(p, z)).toList();
    }

    private void grant(UUID id, Prize z) {
        if (z.once()) {
            book.own(id, z.id());
        }
        if (z.kind() == Prize.Kind.GEAR || z.kind() == Prize.Kind.TITLE || z.kind() == Prize.Kind.ITEMS) {
            book.wait(id, z.id());
        }
    }

    /** 往期柜：过了期的、写了价格的。 */
    List<Prize> past() {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < index(); i++) {
            Pool.Period q = pool.periods().get(i);
            ids.addAll(q.jackpot());
            ids.addAll(q.spare());
            ids.addAll(q.cosmetic());
        }
        return ids.stream().distinct().map(pool.prizes()::get).filter(Prize::sold).toList();
    }

    void buy(Player p, Prize z) {
        if (owns(p, z) || !past().contains(z)) {
            return;
        }
        if (!economy.withdrawPlayer(p, z.price()).transactionSuccess()) {
            p.sendMessage(Text.c("&c金币不够，要 " + String.format("%,d", z.price()) + " 金币"));
            return;
        }
        grant(p.getUniqueId(), z);
        log.add(p.getUniqueId(), p.getName(), Text.plain(z.name()), "往期柜 " + z.price() + " 金币");
        if (book.save()) {
            p.sendMessage(Text.c("&a买到 " + z.name()));
            claim(p);
        }
    }

    /** 把记着的奖品发到手上。先从存档里划掉再给，宁可少给一样也不会重复给。 */
    void claim(Player p) {
        UUID id = p.getUniqueId();
        List<String> left = new ArrayList<>(book.waiting(id));
        boolean full = false;
        for (String s : List.copyOf(left)) {
            Prize z = pool.prizes().get(s);
            if (z == null) {
                getLogger().warning(p.getName() + " 有一样奖品配置里没有了，先留着：" + s);
                continue;
            }
            int need = z.kind() == Prize.Kind.GEAR ? 1 : z.kind() == Prize.Kind.ITEMS ? z.items().size() : 0;
            if (free(p) < need) {
                full = true;
                continue;
            }
            left.remove(s);
            book.waiting(id, left);
            if (!book.save()) {
                return;
            }
            boolean ok = switch (z.kind()) {
                case GEAR -> run("dh give " + p.getName() + " " + z.ref()) && carries(p.getInventory(), z.ref());
                case TITLE -> run("sgtitle give " + p.getName() + " " + z.ref());
                default -> {
                    z.items().forEach(it -> p.getInventory().addItem(it.clone()));
                    yield true;
                }
            };
            if (!ok) {
                getLogger().severe("没有发成功，留着下次再发：" + p.getName() + " " + s);
                p.sendMessage(Text.c("&c" + z.name() + " &c没发成功，已经记着，请告诉服主"));
                left.add(s);
                book.waiting(id, left);
                book.save();
            }
        }
        if (full) {
            p.sendMessage(Text.c("&e背包满了，有奖品没放下，腾出地方再到 /choujiang 里点「领奖品」"));
        }
    }

    private boolean run(String cmd) {
        getLogger().info("发奖：" + cmd);
        return Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
    }

    private static int free(Player p) {
        int n = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) {
            n += it == null || it.isEmpty() ? 1 : 0;
        }
        return n;
    }

    // ---------- 每周券 ----------

    static String week() {
        LocalDate d = LocalDate.now(DrawLog.ZONE);
        return d.get(IsoFields.WEEK_BASED_YEAR) + "-" + d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
    }

    boolean weeklyReady(Player p) {
        return open() && !week().equals(book.week(p.getUniqueId()));
    }

    void weekly(Player p) {
        int hours = getConfig().getInt("weekly-min-hours");
        if (!weeklyReady(p)) {
            return;
        }
        if (p.getStatistic(Statistic.PLAY_ONE_MINUTE) < hours * 72000L) {
            p.sendMessage(Text.c("&e在这个区玩满 " + hours + " 小时才能领"));
            return;
        }
        int n = getConfig().getInt("weekly-tickets");
        book.week(p.getUniqueId(), week());
        book.addTickets(p.getUniqueId(), n);
        book.save();
        p.sendMessage(Text.c("&a领到 " + n + " 张抽奖券，下周一再来"));
    }

    // ---------- 指令和事件 ----------

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (c.getName().equals("sgchoujiang")) {
            admin(s, a);
        } else if (!(s instanceof Player p)) {
            s.sendMessage("只能玩家用");
        } else if (!open() && !p.hasPermission("sg.choujiang.admin")) {
            p.sendMessage(Text.c("&e抽奖还没开放"));
        } else {
            new MainMenu(this).open(p);
        }
        return true;
    }

    private void admin(CommandSender s, String[] a) {
        switch (a.length == 0 ? "" : a[0]) {
            case "open" -> {
                if (book.opened() == 0) {
                    book.opened(System.currentTimeMillis());
                }
                book.paused(false);
                book.save();
                s.sendMessage(Text.c("&a抽奖开了：" + period().name() + (ends().isEmpty() ? "" : "&f，到 " + ends())));
            }
            case "close" -> {
                book.paused(true);
                book.save();
                s.sendMessage(Text.c("&e抽奖关了。期数照样往后走，再 open 接着用"));
            }
            case "ticket" -> {
                OfflinePlayer t = a.length == 3 ? Bukkit.getOfflinePlayerIfCached(a[1]) : null;
                if (t == null || !a[2].matches("-?\\d{1,4}")) {
                    s.sendMessage(Text.c("&c/sgchoujiang ticket <玩家> <张数>"));
                    return;
                }
                int n = Integer.parseInt(a[2]);
                book.addTickets(t.getUniqueId(), n);
                book.save();
                s.sendMessage(Text.c("&a已给 " + a[1] + " " + n + " 张券，现在有 " + book.tickets(t.getUniqueId()) + " 张"));
                if (t.getPlayer() != null && n > 0) {
                    t.getPlayer().sendMessage(Text.c("&6[抽奖] &f你得到 &e" + n + " &f张抽奖券" + (open() ? "，去 &e/choujiang &f用" : "，抽奖开放后能用")));
                }
            }
            case "reload" -> {
                boolean ok = read();
                if (ok) {
                    backfill();
                }
                s.sendMessage(Text.c(ok ? "&a已重读" : "&c配置有错，还用原来的，看控制台"));
            }
            default -> s.sendMessage(Text.c("&f/sgchoujiang open 开 | close 关 | ticket <玩家> <张数> | reload；现在" + (open() ? "开着：" + period().name() : "没开")));
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getView().getTopInventory().getHolder(false) instanceof Menu m) {
            e.setCancelled(true);
            if (e.getClickedInventory() == m.getInventory() && (e.isLeftClick() || e.isRightClick())) {
                m.click(e.getSlot(), e.getClick());
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder(false) instanceof Menu) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        getServer().getScheduler().runTaskLater(this, () -> {
            if (!p.isOnline()) {
                return;
            }
            UUID id = p.getUniqueId();
            if (!book.fireworkOff(id) && pool.prizes().values().stream().anyMatch(z -> z.kind() == Prize.Kind.JOIN && book.has(id, z.id()))) {
                looks.welcome(p);
            }
            List<String> news = book.news(id);
            if (!news.isEmpty()) {
                book.news(id, List.of());
                book.save();
                p.sendMessage(Text.c("&6[抽奖] &f这期头奖加了武器外观，你抽中过头奖，补给你：" + String.join("&f、",
                        news.stream().map(pool.prizes()::get).filter(Objects::nonNull).map(Prize::name).toList()) + "&f。&e/choujiang &f里点「我的外观」换上"));
            }
            int i = index();
            if (p.isOp() && open() && i + 1 == pool.periods().size()
                    && pool.endOf(book.opened(), i) - System.currentTimeMillis() < 7 * 86400000L) {
                p.sendMessage(Text.c("&6[抽奖] &f只有 OP 看得到：最后一期 &e" + DAY.format(Instant.ofEpochMilli(pool.endOf(book.opened(), i))) + " &f到期，后面还没排新的奖品。"));
            }
        }, 60);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        looks.forget(e.getPlayer());
    }
}
