package pw.mc1800.sg.sign;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** SG-Sign 入口：个人每日签到。 */
public final class SignPlugin extends JavaPlugin implements Listener {

    private SignData data;
    private Rewards rewards;
    private ZoneId zone;
    private BukkitTask dayTask;
    private LocalDate lastSeenDay;
    private SignGui gui;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        data = new SignData(getDataFolder().toPath().resolve("data.yml"), getLogger());
        try {
            data.load();
        } catch (IllegalStateException e) {
            getLogger().severe(e.getMessage());
            data = null;   // 停用时会存盘，别拿空的盖掉原来的记录
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        loadSettings();
        gui = new SignGui(this);
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(gui, this);
        lastSeenDay = today();
        dayTask = getServer().getScheduler().runTaskTimer(this, this::checkNewDay, 20L * 30, 20L * 30);
        if (Text.papi()) {
            new SignExpansion(this).register();
        }
        getLogger().info("已启用：" + data.size() + " 名玩家的签到记录，时区 " + zone + "，连续封顶 " + rewards.maxStreak()
                + " 天，经济 " + (hasEconomy() ? "已找到" : "未找到（金币奖励不会发）")
                + "，PlaceholderAPI " + (Text.papi() ? "已找到" : "未安装"));
    }

    @Override
    public void onDisable() {
        if (dayTask != null) {
            dayTask.cancel();
        }
        if (data != null) {
            data.write(data.snapshot());
        }
    }

    private void loadSettings() {
        reloadConfig();
        try {
            zone = ZoneId.of(getConfig().getString("timezone", "Asia/Shanghai"));
        } catch (DateTimeException e) {
            getLogger().warning("timezone 不认识，改用 Asia/Shanghai");
            zone = ZoneId.of("Asia/Shanghai");
        }
        rewards = Rewards.load(getConfig(), getLogger());
    }

    // ───────────── 公共 ─────────────

    LocalDate today() {
        return LocalDate.now(zone);
    }

    Rewards rewards() {
        return rewards;
    }

    SignData data() {
        return data;
    }

    String msg(String key) {
        return getConfig().getString("messages." + key, "");
    }

    void send(Player p, String key, String... kv) {
        String s = msg(key);
        if (!s.isEmpty()) {
            p.sendMessage(Text.color(msg("prefix") + fill(s, kv)));
        }
    }

    static String fill(String s, String... kv) {
        for (int i = 0; i + 1 < kv.length; i += 2) {
            s = s.replace(kv[i], kv[i + 1]);
        }
        return s;
    }

    private boolean hasEconomy() {
        return getServer().getPluginManager().isPluginEnabled("Vault") && VaultHook.present();
    }

    /** 奖励写成一行：金币 50、经验 20、铁锭 ×2……（物品名按玩家客户端语言显示）。 */
    static Component describe(int money, int exp, Map<Material, Integer> items) {
        List<Component> parts = new ArrayList<>();
        if (money > 0) {
            parts.add(Text.color("&6金币 " + money));
        }
        for (Map.Entry<Material, Integer> e : items.entrySet()) {
            parts.add(Component.translatable(e.getKey().translationKey()).color(net.kyori.adventure.text.format.NamedTextColor.WHITE)
                    .append(Text.color(" &f×" + e.getValue())));
        }
        if (exp > 0) {
            parts.add(Text.color("&a经验 " + exp));
        }
        if (parts.isEmpty()) {
            return Text.color("&7无");
        }
        return Component.join(net.kyori.adventure.text.JoinConfiguration.separator(Text.color("&7、")), parts);
    }

    static Component describe(Rewards.Bundle b) {
        return describe(b.money(), b.exp(), b.items());
    }

    // ───────────── 签到 ─────────────

    /** 签到。成功返回 true。 */
    boolean sign(Player p) {
        LocalDate today = today();
        SignData.Rec r = data.get(p.getUniqueId());
        if (r.signedOn(today)) {
            send(p, "already", "{streak}", String.valueOf(r.streak()));
            return false;
        }
        int ipLimit = getConfig().getInt("ip-limit-per-day", 2);
        // 本机/局域网地址不算（内网穿透、frp 等会让所有人都显示成 127.0.0.1，按它限会误伤）
        java.net.InetAddress addr = p.getAddress() == null ? null : p.getAddress().getAddress();
        String ip = addr == null || addr.isLoopbackAddress() || addr.isSiteLocalAddress() || addr.isLinkLocalAddress()
                || addr.isAnyLocalAddress() ? "" : addr.getHostAddress();
        if (ipLimit > 0 && !ip.isEmpty() && !p.hasPermission("sg.sign.bypass-ip")
                && data.ipCount(today, ip) >= ipLimit) {
            send(p, "ip-limit", "{limit}", String.valueOf(ipLimit));
            return false;
        }
        if (!ip.isEmpty()) {
            data.ipAdd(today, ip);
        }
        int streak = r.nextStreak(today);
        boolean broken = r.last() != null && streak == 1;
        SignData.Rec nr = new SignData.Rec(today, streak, Math.max(r.best(), streak), r.total() + 1, p.getName());
        data.put(p.getUniqueId(), nr);
        saveAsync();

        Rewards.Bundle b = rewards.daily(streak);
        give(p, b.money(), b.exp(), b.items());
        if (broken) {
            send(p, "broken");
        }
        p.sendMessage(Text.color(msg("prefix") + fill(msg("signed"), "{streak}", String.valueOf(streak)))
                .append(describe(b)));

        Rewards.Milestone m = rewards.extra(streak);
        if (m != null) {
            give(p, m.money(), m.exp(), m.items());
            p.sendMessage(Text.color(msg("prefix") + fill(msg("milestone"), "{day}", String.valueOf(streak)))
                    .append(describe(m.money(), m.exp(), m.items())));
            if (m.broadcast()) {
                Bukkit.broadcast(Text.color(fill(msg("broadcast"), "{player}", p.getName(), "{day}", String.valueOf(streak))));
            }
        }
        p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f);
        return true;
    }

    private void give(Player p, int money, int exp, Map<Material, Integer> items) {
        if (money > 0) {
            if (!getServer().getPluginManager().isPluginEnabled("Vault") || !VaultHook.deposit(p, money)) {
                send(p, "no-economy");
                getLogger().warning("给 " + p.getName() + " 发签到金币 " + money + " 失败（经济插件不可用）");
            }
        }
        if (exp > 0) {
            p.giveExp(exp);
        }
        boolean dropped = false;
        for (Map.Entry<Material, Integer> e : items.entrySet()) {
            int left = e.getValue();
            int stack = Math.max(1, e.getKey().getMaxStackSize());
            while (left > 0) {
                int n = Math.min(left, stack);
                left -= n;
                for (ItemStack rest : p.getInventory().addItem(new ItemStack(e.getKey(), n)).values()) {
                    p.getWorld().dropItemNaturally(p.getLocation(), rest);
                    dropped = true;
                }
            }
        }
        if (dropped) {
            send(p, "inventory-full");
        }
    }

    private void saveAsync() {
        String text = data.snapshot();
        getServer().getScheduler().runTaskAsynchronously(this, () -> data.write(text));
    }

    // ───────────── 提醒 ─────────────

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (!getConfig().getBoolean("reminder.enabled", true)) {
            return;
        }
        UUID id = e.getPlayer().getUniqueId();
        long delay = Math.max(1, getConfig().getLong("reminder.delay-seconds", 3) * 20);
        getServer().getScheduler().runTaskLater(this, () -> {
            Player p = getServer().getPlayer(id);
            if (p != null && p.isOnline()) {
                remind(p);
            }
        }, delay);
    }

    private void checkNewDay() {
        LocalDate d = today();
        if (d.equals(lastSeenDay)) {
            return;
        }
        lastSeenDay = d;
        if (getConfig().getBoolean("reminder.enabled", true) && getConfig().getBoolean("reminder.at-midnight", true)) {
            for (Player p : getServer().getOnlinePlayers()) {
                remind(p);
            }
        }
    }

    /** 今天没签到就在聊天栏提醒，带可点击按钮。 */
    void remind(Player p) {
        if (!p.hasPermission("sg.sign.use")) {
            return;
        }
        LocalDate today = today();
        SignData.Rec r = data.get(p.getUniqueId());
        if (r.signedOn(today)) {
            return;
        }
        int next = r.nextStreak(today);
        Component rewardLine = describe(rewards.daily(next));
        Rewards.Milestone m = rewards.extra(next);
        if (m != null) {
            rewardLine = rewardLine.append(Text.color(" &d+ 连续 " + next + " 天额外奖励"));
        }
        Component buttons = Text.color(msg("button-sign"))
                .hoverEvent(HoverEvent.showText(Text.color(msg("button-sign-hover"))))
                .clickEvent(ClickEvent.runCommand("/qd"))
                .append(Component.text("   "))
                .append(Text.color(msg("button-gui"))
                        .hoverEvent(HoverEvent.showText(Text.color(msg("button-gui-hover"))))
                        .clickEvent(ClickEvent.runCommand("/qd gui")));
        String cur = String.valueOf(r.currentStreak(today));
        for (String line : getConfig().getStringList("messages.reminder")) {
            line = fill(line, "{streak}", cur, "{next}", String.valueOf(next));
            if (line.contains("{buttons}")) {
                p.sendMessage(splice(line, "{buttons}", buttons));
            } else if (line.contains("{rewards}")) {
                p.sendMessage(splice(line, "{rewards}", rewardLine));
            } else {
                p.sendMessage(Text.color(line));
            }
        }
    }

    private static Component splice(String line, String token, Component c) {
        int i = line.indexOf(token);
        return Text.color(line.substring(0, i)).append(c).append(Text.color(line.substring(i + token.length())));
    }

    // ───────────── 指令 ─────────────

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase();
        switch (sub) {
            case "" -> {
                if (sender instanceof Player p) {
                    sign(p);
                } else {
                    sender.sendMessage("只有玩家能签到");
                }
            }
            case "gui", "rl", "日历" -> {
                if (sender instanceof Player p) {
                    gui.open(p);
                }
            }
            case "info", "ck", "查看" -> {
                if (sender instanceof Player p) {
                    LocalDate today = today();
                    SignData.Rec r = data.get(p.getUniqueId());
                    send(p, "info", "{streak}", String.valueOf(r.currentStreak(today)), "{best}", String.valueOf(r.best()),
                            "{total}", String.valueOf(r.total()), "{today}", msg(r.signedOn(today) ? "today-yes" : "today-no"));
                }
            }
            case "reload" -> {
                if (!sender.hasPermission("sg.sign.admin")) {
                    sender.sendMessage(Text.color("&c没有权限"));
                    return true;
                }
                loadSettings();
                sender.sendMessage(Text.color("&a[SG-Sign] 配置已重载"));
            }
            case "admin" -> admin(sender, args);
            default -> sender.sendMessage(Text.color("&7用法：&f/qd &7签到，&f/qd gui &7签到日历，&f/qd info &7查看"
                    + (sender.hasPermission("sg.sign.admin") ? "，&f/qd reload&7，&f/qd admin set <玩家> <连续天数>&7，&f/qd admin reset <玩家>" : "")));
        }
        return true;
    }

    /** /qd admin set <玩家> <天数>：把连续天数设为 N 并算作“昨天签过”，玩家今天签到就是第 N+1 天（测试用）。reset：清掉今天的签到。 */
    private void admin(CommandSender sender, String[] args) {
        if (!sender.hasPermission("sg.sign.admin")) {
            sender.sendMessage(Text.color("&c没有权限"));
            return;
        }
        if (args.length < 3) {
            sender.sendMessage(Text.color("&7/qd admin set <玩家> <连续天数>  &8设为昨天已连续 N 天\n&7/qd admin reset <玩家>  &8清空记录"));
            return;
        }
        Player online = getServer().getPlayerExact(args[2]);
        UUID id = online != null ? online.getUniqueId() : data.findByName(args[2]);
        if (id == null) {
            sender.sendMessage(Text.color("&c找不到玩家：" + args[2]));
            return;
        }
        SignData.Rec r = data.get(id);
        String name = online != null ? online.getName() : r.name();
        switch (args[1].toLowerCase()) {
            case "set" -> {
                int n;
                try {
                    n = Integer.parseInt(args.length > 3 ? args[3] : "");
                } catch (NumberFormatException e) {
                    sender.sendMessage(Text.color("&c天数要是数字"));
                    return;
                }
                n = Math.max(0, n);
                data.put(id, new SignData.Rec(n == 0 ? null : today().minusDays(1), n, Math.max(r.best(), n), r.total(), name));
                sender.sendMessage(Text.color("&a已把 " + name + " 设为昨天已连续 " + n + " 天，今天签到算第 " + (n + 1) + " 天"));
            }
            case "reset" -> {
                data.put(id, new SignData.Rec(null, 0, 0, 0, name));
                sender.sendMessage(Text.color("&a已清空 " + name + " 的签到记录"));
            }
            default -> {
                sender.sendMessage(Text.color("&c只有 set 和 reset"));
                return;
            }
        }
        saveAsync();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> l = new ArrayList<>(List.of("gui", "info"));
            if (sender.hasPermission("sg.sign.admin")) {
                l.addAll(List.of("reload", "admin"));
            }
            return l.stream().filter(s -> s.startsWith(args[0].toLowerCase())).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("admin") && sender.hasPermission("sg.sign.admin")) {
            return List.of("set", "reset");
        }
        return null;
    }
}
