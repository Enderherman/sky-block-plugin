package pw.mc1800.sg.board;

import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import pw.mc1800.sg.board.land.GuildHook;
import pw.mc1800.sg.board.land.LandHook;
import pw.mc1800.sg.board.land.PlotHook;
import pw.mc1800.sg.common.db.Database;
import pw.mc1800.sg.common.hook.EconomyHook;

/** SG-Board 公告栏主类：持有 24 块租约（内存），所有改动先改内存再异步写库。 */
public final class BoardPlugin extends JavaPlugin {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    private Settings settings;
    private Database database;
    private EconomyHook economy;
    private Signs signs;
    private Teleports teleports;
    private Menus menus;
    private final Map<Integer, Slot> slots = new HashMap<>();
    private final List<LandHook> hooks = new ArrayList<>();
    private final Map<UUID, Repo.Ban> bans = new ConcurrentHashMap<>();
    private final Map<UUID, Long> editCooldown = new HashMap<>();
    private final Map<UUID, Long> warpCooldown = new HashMap<>();
    /** 在告示亭点了「就租 N 号」：玩家 → (编号, 到期时间)。 */
    private final Map<UUID, long[]> pendingPick = new HashMap<>();
    private boolean ready;
    private LocalDate dailyDone;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        settings = Settings.load(getConfig());
        applyDefaults();
        database = Database.open(this, getConfig().getConfigurationSection("database"));
        economy = EconomyHook.find(this);
        signs = new Signs(this);
        teleports = new Teleports(this);
        menus = new Menus(this);
        try {
            database.update(Repo::createTables).join();
            slots.putAll(database.query(Repo::loadAll).join());
            bans.putAll(database.query(Repo::bans).join());
            for (int i = 1; i <= 24; i++) {
                slots.putIfAbsent(i, new Slot(i));
            }
            ready = true;
        } catch (RuntimeException e) {
            database.logError("启动加载公告栏数据", e);
            getLogger().severe("公告栏数据加载失败：插件不会注册指令。修好数据库后重启服务器。");
            return;
        }
        signs.load();
        // 依赖的插件都启用之后再接判断模块
        Bukkit.getScheduler().runTask(this, this::hookLands);

        getServer().getPluginManager().registerEvents(new BoardListener(this), this);
        getServer().getPluginManager().registerEvents(teleports, this);
        getServer().getPluginManager().registerEvents(menus, this);
        BoardCommand cmd = new BoardCommand(this);
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event ->
                event.registrar().register("ggl", "公告栏：租告示牌给自己的店打广告", List.of("gonggaolan", "公告栏"), cmd));

        if (getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            new BoardExpansion(this).register();
        }
        // 开服先跑一次到期检查（补上关服期间到期的），之后每 20 秒一次（测试时一天可以缩成一分钟）
        Bukkit.getScheduler().runTaskTimer(this, this::tick, 40L, 400L);
        // 每 5 分钟重画一遍：补被拆掉的牌子、刷新天数
        Bukkit.getScheduler().runTaskTimer(this, signs::renderAll, 100L, 20L * 300);
    }

    @Override
    public void onDisable() {
        if (teleports != null) {
            teleports.cancelAll();
        }
        if (signs != null) {
            signs.removeAllLabels();
        }
        if (database != null) {
            database.close();
        }
    }

    private void hookLands() {
        hooks.clear();
        if (getServer().getPluginManager().isPluginEnabled("PlotSquared")) {
            try {
                hooks.add(new PlotHook(settings.plotWorlds(), settings.allowTrusted()));
            } catch (Throwable t) {
                getLogger().warning("PlotSquared 判断模块加载失败：" + t);
            }
        }
        if (getServer().getPluginManager().isPluginEnabled("SG-Guild")) {
            try {
                GuildHook g = GuildHook.create(settings.guildWorlds(), settings.guildMinRole());
                if (g != null) {
                    hooks.add(g);
                } else {
                    getLogger().warning("SG-Guild 没有 GuildLandApi（要 1.1.1 以上），公会世界不能设传送点");
                }
            } catch (Throwable t) {
                getLogger().warning("SG-Guild 判断模块加载失败：" + t);
            }
        }
        if (getServer().getPluginManager().isPluginEnabled("Residence")) {
            try {
                pw.mc1800.sg.board.land.ResHook r = new pw.mc1800.sg.board.land.ResHook(settings.residenceWorlds(),
                        settings.residenceTpMode(), settings.residenceRequireTpFlag(), new ResCallback(this));
                hooks.add(r);
                getServer().getPluginManager().registerEvents(r, this);
            } catch (Throwable t) {
                getLogger().warning("Residence 判断模块加载失败：" + t);
            }
        }
        List<String> names = new ArrayList<>();
        for (LandHook h : hooks) {
            names.add(h.name());
        }
        getLogger().info("传送点判断模块：" + (names.isEmpty() ? "无" : String.join("、", names)));
        signs.renderAll();
    }

    void reload() {
        reloadConfig();
        settings = Settings.load(getConfig());
        applyDefaults();
        signs.removeAllLabels();
        signs.load();
        hookLands();
    }

    // ---------- 取数据 ----------

    Settings settings() { return settings; }
    Database database() { return database; }
    EconomyHook economy() { return economy; }
    Signs signs() { return signs; }
    Teleports teleports() { return teleports; }
    Menus menus() { return menus; }
    boolean ready() { return ready; }

    Slot slot(int no) {
        return slots.get(no);
    }

    Slot slotOf(UUID owner) {
        for (Slot s : slots.values()) {
            if (owner.equals(s.owner)) {
                return s;
            }
        }
        return null;
    }

    LandHook hookFor(String world) {
        for (LandHook h : hooks) {
            if (h.handles(world)) {
                return h;
            }
        }
        return null;
    }

    String date(long millis) {
        return Signs.date(Instant.ofEpochMilli(millis), settings.zone());
    }

    long daysLeft(Slot s) {
        long left = Math.max(0, s.expiresAt - System.currentTimeMillis());
        return (left + settings.dayMillis() - 1) / settings.dayMillis();
    }

    // ---------- 消息 ----------

    private void applyDefaults() {
        try {
            Slot.defaultColor = org.bukkit.DyeColor.valueOf(getConfig().getString("display.default-color", "BLUE").toUpperCase());
        } catch (IllegalArgumentException e) {
            Slot.defaultColor = org.bukkit.DyeColor.BLUE;
        }
        Slot.defaultGlow = getConfig().getBoolean("display.default-glow", true);
    }

    void msg(org.bukkit.command.CommandSender to, String mini) {
        to.sendMessage(MM.deserialize(settings.prefix() + mini));
    }

    /** 纯文字（玩家写的字）塞进消息时用 <t>。 */
    void msg(org.bukkit.command.CommandSender to, String mini, String plain) {
        if (!mini.contains("<t>")) {
            mini = mini + "<t>";
        }
        to.sendMessage(MM.deserialize(settings.prefix() + mini, Placeholder.unparsed("t", plain == null ? "" : plain)));
    }

    Component mm(String mini) {
        return MM.deserialize(mini);
    }

    /** 给店主发提醒：在线直接发，不在线存库，下次上线发。 */
    void notifyOwner(UUID owner, String text) {
        Player p = Bukkit.getPlayer(owner);
        if (p != null) {
            msg(p, "<yellow>", text);
        } else {
            database.update(c -> Repo.notice(c, owner, text));
        }
    }

    void save(Slot s) {
        Repo.Snapshot snap = Repo.Snapshot.of(s);
        database.update(c -> Repo.save(c, snap));
    }

    void log(Slot s, UUID actor, String type, double money, String detail) {
        int no = s.no;
        long rent = s.rentId;
        database.update(c -> Repo.log(c, no, rent, actor, type, money, detail));
    }

    void changed(Slot s) {
        save(s);
        signs.render(s.no);
    }

    // ---------- 禁租 ----------

    boolean banned(UUID u) {
        Repo.Ban b = bans.get(u);
        if (b == null) {
            return false;
        }
        if (b.until() != 0 && b.until() < System.currentTimeMillis()) {
            bans.remove(u);
            database.update(c -> Repo.unban(c, u));
            return false;
        }
        return true;
    }

    void ban(UUID u, long until, String reason) {
        bans.put(u, new Repo.Ban(until, reason));
        database.update(c -> Repo.ban(c, u, until, reason));
    }

    // ---------- 租 ----------

    /** 店主站的地方能不能当传送点（世界、主人、安全）。 */
    LandHook.Claim claimHere(Player p) {
        Location here = p.getLocation();
        String world = here.getWorld().getName();
        LandHook hook = hookFor(world);
        LandHook.Claim claim;
        if (hook == null) {
            if (p.hasPermission("sg.board.bypass.land")) {
                claim = new LandHook.Claim(true, null, here, Slot.KIND_FEET, null, null,
                        world + " (" + here.getBlockX() + ", " + here.getBlockY() + ", " + here.getBlockZ() + ")");
            } else {
                return LandHook.Claim.deny("这里不能设传送点：只能设在自己的地皮、自己公会的公会地或自己的领地里");
            }
        } else {
            claim = hook.claim(p, here);
            if (!claim.ok()) {
                if (p.hasPermission("sg.board.bypass.land")) {
                    claim = new LandHook.Claim(true, null, here, Slot.KIND_FEET, null, null, world);
                } else {
                    return claim;
                }
            }
        }
        Location warp = Slot.KIND_RES.equals(claim.kind()) ? claim.warp() : pw.mc1800.sg.board.land.Safety.center(claim.warp());
        String unsafe = pw.mc1800.sg.board.land.Safety.check(warp, settings.unsafeFloor());
        if (unsafe != null) {
            return LandHook.Claim.deny(Slot.KIND_RES.equals(claim.kind())
                    ? "领地传送点不安全（" + unsafe + "），换个地方 /res tpset"
                    : "这里不安全（" + unsafe + "），换个地方站");
        }
        return new LandHook.Claim(true, null, warp, claim.kind(), claim.resUuid(), claim.resName(), claim.where());
    }

    /** /ggl zu：做完所有检查，打开选牌子菜单或直接到确认页。 */
    void startRent(Player p, Integer wanted) {
        if (banned(p.getUniqueId())) {
            msg(p, "<red>你被禁止租告示牌了，有疑问找管理员");
            return;
        }
        Slot mine = slotOf(p.getUniqueId());
        if (mine != null) {
            msg(p, "<red>你已经租了 " + two(mine.no) + " 号，每人只能租一块");
            return;
        }
        LandHook.Claim claim = claimHere(p);
        if (!claim.ok()) {
            msg(p, "<red>", claim.reason());
            return;
        }
        if (wanted == null) {
            long[] pick = pendingPick.remove(p.getUniqueId());
            if (pick != null && pick[1] > System.currentTimeMillis()) {
                wanted = (int) pick[0];
            }
        }
        if (wanted != null) {
            Slot s = slots.get(wanted);
            if (s != null && s.isEmpty()) {
                menus.openConfirm(p, wanted, claim);
                return;
            }
            msg(p, "<yellow>" + two(wanted) + " 号已经被租走了，换一块吧");
        }
        menus.openPick(p, claim);
    }

    void pick(Player p, int no) {
        pendingPick.put(p.getUniqueId(), new long[] {no,
                System.currentTimeMillis() + settings.pendingPickMinutes() * 60_000L});
        msg(p, "<green>记下了：回到你的店门口输入 <white>/ggl zu</white> 就直接租 " + two(no)
                + " 号（" + settings.pendingPickMinutes() + " 分钟内有效，期间别人也能租走）");
    }

    /** 确认页点了「确认」：再查一次，抢位、扣钱、写库。 */
    void confirmRent(Player p, int no) {
        LandHook.Claim claim = claimHere(p);
        if (!claim.ok()) {
            msg(p, "<red>", claim.reason());
            return;
        }
        if (slotOf(p.getUniqueId()) != null) {
            msg(p, "<red>你已经有一块了");
            return;
        }
        Slot s = slots.get(no);
        if (s == null || !s.isEmpty()) {
            msg(p, "<red>" + two(no) + " 号刚被别人租走了，没扣你的钱");
            return;
        }
        double price = settings.price();
        if (!economy.has(p, price)) {
            msg(p, "<red>钱不够，租一块要 " + Signs.fmt(price) + " 金币");
            return;
        }
        UUID u = p.getUniqueId();
        String name = p.getName();
        database.query(c -> Repo.claim(c, no, u, name)).whenComplete((r, err) -> Bukkit.getScheduler().runTask(this, () -> {
            if (err != null) {
                database.logError("租告示牌", err);
                msg(p, "<red>数据库出错了，没扣钱，稍后再试");
                return;
            }
            if (r == -1) {
                msg(p, "<red>你已经有一块了");
                return;
            }
            if (r == 0 || !slots.get(no).isEmpty()) {
                msg(p, "<red>" + two(no) + " 号刚被别人租走了，没扣你的钱");
                return;
            }
            if (!p.isOnline() || !economy.withdraw(p, price)) {
                database.update(c -> Repo.unclaim(c, no, u));
                if (p.isOnline()) {
                    msg(p, "<red>扣钱失败，没有租成");
                }
                return;
            }
            long now = System.currentTimeMillis();
            s.clear();
            s.owner = u;
            s.ownerName = name;
            s.status = Slot.ACTIVE;
            applyClaim(s, claim);
            s.rentId = now;
            s.rentedAt = now;
            s.expiresAt = now + settings.days() * settings.dayMillis();
            changed(s);
            log(s, u, "rent", price, claim.where());
            msg(p, "<green>租下了 " + two(no) + " 号，到 " + date(s.expiresAt) + "。传送点：", claim.where());
            msg(p, "<gray>改字：潜行右键你的牌子，或者 /ggl wenzi");
            EditDialog.open(this, p, s);
        }));
    }

    private void applyClaim(Slot s, LandHook.Claim claim) {
        s.setWarp(claim.warp());
        s.warpKind = Slot.KIND_RES.equals(claim.kind()) ? Slot.KIND_RES : Slot.KIND_FEET;
        s.resUuid = claim.resUuid();
        s.resName = claim.resName();
        s.warpBad = null;
    }

    // ---------- 店主操作 ----------

    Slot requireMine(Player p) {
        Slot s = slotOf(p.getUniqueId());
        if (s == null) {
            msg(p, "<red>你还没有租告示牌。到你的店门口输入 /ggl zu");
        }
        return s;
    }

    void setWarp(Player p) {
        Slot s = requireMine(p);
        if (s == null) {
            return;
        }
        Long until = warpCooldown.get(p.getUniqueId());
        if (until != null && until > System.currentTimeMillis() && !p.hasPermission("sg.board.bypass.cooldown")) {
            msg(p, "<red>设传送点太频繁了，" + ((until - System.currentTimeMillis()) / 1000 + 1) + " 秒后再试");
            return;
        }
        LandHook.Claim claim = claimHere(p);
        if (!claim.ok()) {
            msg(p, "<red>", claim.reason());
            return;
        }
        applyClaim(s, claim);
        warpCooldown.put(p.getUniqueId(), System.currentTimeMillis() + settings.setwarpCooldown() * 1000L);
        changed(s);
        log(s, p.getUniqueId(), "setwarp", 0, claim.where());
        msg(p, "<green>传送点改好了：", claim.where());
    }

    boolean canRenew(Slot s) {
        if (s.isGrace()) {
            return true;
        }
        return s.isActive() && s.expiresAt - System.currentTimeMillis() <= settings.renewWithinDays() * settings.dayMillis();
    }

    void renew(Player p) {
        Slot s = requireMine(p);
        if (s == null) {
            return;
        }
        if (!canRenew(s)) {
            msg(p, "<yellow>剩 " + settings.renewWithinDays() + " 天以内才能续租，现在还剩 " + daysLeft(s) + " 天");
            return;
        }
        double price = settings.price();
        if (!economy.withdraw(p, price)) {
            msg(p, "<red>钱不够，续租要 " + Signs.fmt(price) + " 金币");
            return;
        }
        extend(s, false);
        log(s, p.getUniqueId(), "renew", price, null);
        msg(p, "<green>续好了，" + two(s.no) + " 号到 " + date(s.expiresAt));
    }

    /** 续一期：租用中就在原到期时间上加；保留期里续就从现在算新的一期。 */
    private void extend(Slot s, boolean auto) {
        long now = System.currentTimeMillis();
        long add = settings.days() * settings.dayMillis();
        if (s.isGrace()) {
            s.status = Slot.ACTIVE;
            s.rentId = now;
            s.rentedAt = now;
            s.visits = 0;
            s.expiresAt = now + add;
            s.graceUntil = 0;
        } else {
            s.expiresAt = Math.max(s.expiresAt, auto ? now : 0) + add;
        }
        s.remindedDays = 0;
        changed(s);
    }

    void toggleAuto(Player p) {
        Slot s = requireMine(p);
        if (s == null) {
            return;
        }
        s.autoRenew = !s.autoRenew;
        save(s);
        msg(p, s.autoRenew ? "<green>自动续租已打开：到期时自动扣 " + Signs.fmt(settings.price()) + " 金币续 "
                + settings.days() + " 天" : "<yellow>自动续租已关闭");
    }

    void toggleClosed(Player p) {
        Slot s = requireMine(p);
        if (s == null) {
            return;
        }
        s.closed = !s.closed;
        changed(s);
        log(s, p.getUniqueId(), "close", 0, s.closed ? "打烊" : "开张");
        msg(p, s.closed ? "<yellow>打烊了：别人点牌子传不过来，天数照常走。再输一次 /ggl dayang 开张"
                : "<green>开张了");
    }

    void cancel(Player p) {
        Slot s = requireMine(p);
        if (s == null) {
            return;
        }
        log(s, p.getUniqueId(), "cancel", 0, null);
        s.clear();
        changed(s);
        msg(p, "<yellow>退租了，告示牌已经空出来（不退钱）");
    }

    // ---------- 改字 ----------

    boolean editCooling(Player p) {
        Long until = editCooldown.get(p.getUniqueId());
        if (until != null && until > System.currentTimeMillis() && !p.hasPermission("sg.board.bypass.cooldown")) {
            msg(p, "<red>改字太频繁了，" + ((until - System.currentTimeMillis()) / 1000 + 1) + " 秒后再改");
            return true;
        }
        return false;
    }

    /** 改字（对话框或指令都走这里）。color 为 null 表示不变。 */
    void applyText(Player p, String[] newLines, org.bukkit.DyeColor color, Boolean glow) {
        applyText(p, newLines, color, glow, settings.editCooldown());
    }

    /** 逐行改字时冷却短一点（5 秒），不然改 4 行要等 3 分钟。 */
    void applyText(Player p, String[] newLines, org.bukkit.DyeColor color, Boolean glow, int cooldownSeconds) {
        Slot s = requireMine(p);
        if (s == null || editCooling(p)) {
            return;
        }
        String[] lines = new String[4];
        for (int i = 0; i < 4; i++) {
            lines[i] = newLines[i] == null ? "" : newLines[i].strip();
        }
        String why = TextFilter.check(settings, lines);
        if (why != null) {
            msg(p, "<red>没改成：", why);
            return;
        }
        if (color != null && !settings.colors().contains(color)) {
            color = null;
        }
        String before = String.join("|", s.line(0), s.line(1), s.line(2), s.line(3));
        for (int i = 0; i < 4; i++) {
            s.lines[i] = lines[i].isEmpty() ? null : lines[i];
        }
        if (color != null) {
            s.color = color;
        }
        if (glow != null) {
            s.glow = glow && settings.allowGlow();
        }
        editCooldown.put(p.getUniqueId(), System.currentTimeMillis() + cooldownSeconds * 1000L);
        changed(s);
        log(s, p.getUniqueId(), "edit", 0, before + " → " + String.join("|", lines));
        msg(p, "<green>牌子改好了");
    }

    // ---------- 到期、提醒、每日检查 ----------

    private void tick() {
        long now = System.currentTimeMillis();
        long day = settings.dayMillis();
        for (Slot s : slots.values()) {
            if (s.isActive()) {
                if (now >= s.expiresAt) {
                    expire(s);
                    continue;
                }
                long daysLeft = (s.expiresAt - now + day - 1) / day;
                for (int d : settings.remindBeforeDays()) {
                    if (daysLeft <= d && (s.remindedDays == 0 || s.remindedDays > d)) {
                        s.remindedDays = d;
                        save(s);
                        notifyOwner(s.owner, "你的告示牌 " + two(s.no) + " 号还剩 " + daysLeft + " 天到期（"
                                + date(s.expiresAt) + "），输入 /ggl xuzu 续租" + (s.autoRenew ? "（已开自动续租）" : ""));
                        break;
                    }
                }
            } else if (s.isGrace() && now >= s.graceUntil) {
                UUID owner = s.owner;
                log(s, null, "expire", 0, "保留期结束，清空");
                s.clear();
                changed(s);
                if (owner != null) {
                    notifyOwner(owner, "你的告示牌保留期已过，已经清空了");
                }
            }
        }
        ZonedDateTime z = ZonedDateTime.now(settings.zone());
        if (z.toLocalTime().isAfter(LocalTime.of(4, 10)) && !z.toLocalDate().equals(dailyDone)) {
            dailyDone = z.toLocalDate();
            daily();
        }
    }

    private void expire(Slot s) {
        double price = settings.price();
        OfflinePlayer op = Bukkit.getOfflinePlayer(s.owner);
        if (s.autoRenew && economy.has(op, price) && economy.withdraw(op, price)) {
            extend(s, true);
            log(s, null, "auto_renew", price, null);
            notifyOwner(s.owner, "告示牌 " + two(s.no) + " 号已自动续租，扣了 " + Signs.fmt(price) + " 金币，到 " + date(s.expiresAt));
            return;
        }
        s.status = Slot.GRACE;
        s.graceUntil = s.expiresAt + settings.graceDays() * settings.dayMillis();
        changed(s);
        log(s, null, "expire", 0, "进入保留期");
        notifyOwner(s.owner, "你的告示牌 " + two(s.no) + " 号到期了" + (s.autoRenew ? "（自动续租钱不够）" : "")
                + "，保留到 " + date(s.graceUntil) + "，这之前 /ggl xuzu 还能接着用");
    }

    /** 每天 4:10：查封号、查传送点、刷新小字。 */
    private void daily() {
        for (Slot s : slots.values()) {
            if (s.owner == null) {
                continue;
            }
            OfflinePlayer op = Bukkit.getOfflinePlayer(s.owner);
            if (op.isBanned()) {
                log(s, null, "admin_shouhui", 0, "店主被封号");
                s.clear();
                changed(s);
                continue;
            }
            if (s.isActive()) {
                validate(s, null);
            }
        }
        signs.renderAll();
    }

    /**
     * 查传送点（visitor 为 null 时只查店主那一侧）。失效会标记并通知店主，恢复了会清掉标记。
     * @return 检查结果
     */
    LandHook.TpCheck validate(Slot s, Player visitor) {
        LandHook hook = hookFor(s.warpWorld == null ? "" : s.warpWorld);
        LandHook.TpCheck r;
        Location stored = s.storedWarp();
        if (hook == null) {
            boolean bypass = s.owner != null && Bukkit.getOfflinePlayer(s.owner).isOp();
            r = stored != null && bypass ? LandHook.TpCheck.ok(stored)
                    : LandHook.TpCheck.bad(stored == null ? "世界没加载" : "这个世界不能设传送点");
        } else {
            Player who = visitor;
            if (who == null) {
                who = Bukkit.getPlayer(s.owner);
            }
            if (who == null) {
                // 店主不在线、也没有访客：只查得了不需要玩家的部分，跳过
                return LandHook.TpCheck.ok(stored);
            }
            r = hook.check(s.owner, s.warpWorld, stored, s.resUuid, s.resName, who);
        }
        if (r.result() == LandHook.TpCheck.Result.OK) {
            String unsafe = pw.mc1800.sg.board.land.Safety.check(r.target(), settings.unsafeFloor());
            if (unsafe != null) {
                r = LandHook.TpCheck.bad(Slot.KIND_RES.equals(s.warpKind) ? "领地传送点不安全" : "传送点不安全了");
            }
        }
        if (r.result() == LandHook.TpCheck.Result.BAD) {
            markBad(s, r.reason());
        } else if (r.result() == LandHook.TpCheck.Result.OK) {
            boolean dirty = false;
            if (s.warpBad != null) {
                s.warpBad = null;
                dirty = true;
            }
            if (r.resName() != null && !r.resName().equals(s.resName)) {
                s.resName = r.resName();
                dirty = true;
            }
            if (dirty) {
                changed(s);
            }
        }
        return r;
    }

    void markBad(Slot s, String reason) {
        if (reason.equals(s.warpBad)) {
            return;
        }
        s.warpBad = reason.length() > 60 ? reason.substring(0, 60) : reason;
        changed(s);
        notifyOwner(s.owner, "你的告示牌 " + two(s.no) + " 号传送点失效了：" + reason
                + "。到店门口 /ggl sheding 重设" + (Slot.KIND_RES.equals(s.warpKind) ? "（领地店：/res tpset 后再 /ggl sheding）" : ""));
    }

    // ---------- Residence 事件 ----------

    void residenceGone(String resUuid, String reason) {
        for (Slot s : slots.values()) {
            if (s.owner != null && resUuid.equals(s.resUuid)) {
                markBad(s, reason);
            }
        }
    }

    void residenceRenamed(String resUuid, String newName) {
        for (Slot s : slots.values()) {
            if (s.owner != null && resUuid.equals(s.resUuid)) {
                s.resName = newName;
                save(s);
            }
        }
    }

    // ---------- 进服 ----------

    void onJoin(Player p) {
        Slot s = slotOf(p.getUniqueId());
        if (s != null && !p.getName().equals(s.ownerName)) {
            s.ownerName = p.getName();
            changed(s);
        }
        UUID u = p.getUniqueId();
        database.query(c -> Repo.takeNotices(c, u)).thenAccept(list -> Bukkit.getScheduler().runTask(this, () -> {
            for (String m : list) {
                if (p.isOnline()) {
                    msg(p, "<yellow>", m);
                }
            }
        }));
    }

    // ---------- 管理 ----------

    void adminClear(Slot s, UUID actor, String reason) {
        String before = String.join("|", s.line(0), s.line(1), s.line(2), s.line(3));
        for (int i = 0; i < 4; i++) {
            s.lines[i] = null;
        }
        changed(s);
        log(s, actor, "admin_qingkong", 0, reason + "；原文：" + before);
        notifyOwner(s.owner, "管理员清掉了你告示牌 " + two(s.no) + " 号的文字，原因：" + reason);
    }

    void adminRevoke(Slot s, UUID actor, String reason, boolean refund) {
        UUID owner = s.owner;
        double money = 0;
        if (refund && s.isActive()) {
            double left = Math.max(0, s.expiresAt - System.currentTimeMillis());
            money = Math.floor(settings.price() * left / (settings.days() * (double) settings.dayMillis()));
            if (money > 0) {
                economy.deposit(Bukkit.getOfflinePlayer(owner), money);
            }
        }
        log(s, actor, refund ? "refund" : "admin_shouhui", money, reason);
        s.clear();
        changed(s);
        if (owner != null) {
            notifyOwner(owner, "你的告示牌 " + two(s.no) + " 号被管理员收回" + (money > 0 ? "，退了 " + Signs.fmt(money) + " 金币" : "")
                    + "，原因：" + reason);
        }
    }

    void adminGive(Slot s, OfflinePlayer to, int days, UUID actor) {
        long now = System.currentTimeMillis();
        UUID u = to.getUniqueId();
        String name = to.getName() == null ? u.toString().substring(0, 8) : to.getName();
        database.query(c -> Repo.claim(c, s.no, u, name)).whenComplete((r, err) -> Bukkit.getScheduler().runTask(this, () -> {
            if (err != null || r != 1 || !s.isEmpty()) {
                getLogger().warning("送告示牌失败：" + (err != null ? err : r == -1 ? "这个人已经有一块" : "这块不是空的"));
                return;
            }
            s.clear();
            s.owner = u;
            s.ownerName = name;
            s.status = Slot.ACTIVE;
            s.rentId = now;
            s.rentedAt = now;
            s.expiresAt = now + days * settings.dayMillis();
            s.warpBad = "还没设传送点";
            changed(s);
            log(s, actor, "admin_give", 0, days + " 天");
            notifyOwner(u, "你获得了告示牌 " + two(s.no) + " 号（" + days + " 天）！到你的店门口输入 /ggl sheding 设传送点");
        }));
    }

    static String two(int n) {
        return n < 10 ? "0" + n : String.valueOf(n);
    }

    /** Residence 的回调放单独的类里，没装 Residence 时也能加载主类。 */
    private record ResCallback(BoardPlugin plugin) implements pw.mc1800.sg.board.land.ResHook.Callback {
        @Override
        public void residenceGone(String resUuid, String reason) {
            plugin.residenceGone(resUuid, reason);
        }

        @Override
        public void residenceRenamed(String resUuid, String newName) {
            plugin.residenceRenamed(resUuid, newName);
        }
    }

    /** SG-Surv 的演武场方框（读它的 config.yml）。 */
    boolean inArena(Location loc) {
        if (!settings.arenaFromSgSurv()) {
            return false;
        }
        Plugin surv = getServer().getPluginManager().getPlugin("SG-Surv");
        if (surv == null) {
            return false;
        }
        ConfigurationSection a = surv.getConfig().getConfigurationSection("pvp-arena");
        if (a == null || !loc.getWorld().getName().equals(a.getString("world"))) {
            return false;
        }
        List<Integer> min = a.getIntegerList("min");
        List<Integer> max = a.getIntegerList("max");
        if (min.size() < 3 || max.size() < 3) {
            return false;
        }
        return loc.getBlockX() >= min.get(0) && loc.getBlockX() <= max.get(0)
                && loc.getBlockY() >= min.get(1) && loc.getBlockY() <= max.get(1)
                && loc.getBlockZ() >= min.get(2) && loc.getBlockZ() <= max.get(2);
    }
}
