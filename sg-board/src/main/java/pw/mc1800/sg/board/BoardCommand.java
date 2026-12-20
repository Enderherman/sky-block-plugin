package pw.mc1800.sg.board;

import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.Rotatable;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** /ggl 指令（B9）。 */
final class BoardCommand implements BasicCommand {

    private static final List<String> SUBS = List.of("zu", "wenzi", "sheding", "xuzu", "zidong", "dayang", "tuizu",
            "wode", "tp", "help");
    private static final List<String> ADMIN = List.of("bind", "qingkong", "shouhui", "tuikuan", "jinzu", "jiejin",
            "log", "give", "refresh");

    private final BoardPlugin plugin;

    BoardCommand(BoardPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String permission() {
        return "sg.board.use";
    }

    @Override
    public void execute(CommandSourceStack src, String[] args) {
        CommandSender sender = src.getSender();
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("admin")) {
            admin(sender, Arrays.copyOfRange(args, 1, args.length));
            return;
        }
        if (sub.equals("reload")) {
            if (!sender.hasPermission("sg.board.admin")) {
                plugin.msg(sender, "<red>没有权限");
                return;
            }
            plugin.reload();
            plugin.msg(sender, "<green>配置已重载");
            return;
        }
        if (!(sender instanceof Player p)) {
            plugin.msg(sender, "<red>只有玩家能用");
            return;
        }
        boolean rent = p.hasPermission("sg.board.rent");
        switch (sub) {
            case "" -> plugin.menus().openMain(p);
            case "help" -> help(p);
            case "wode" -> plugin.menus().openMine(p);
            case "tp" -> {
                Integer no = num(args, 1);
                if (no == null) {
                    plugin.msg(p, "<red>用法：/ggl tp 编号");
                } else {
                    plugin.teleports().start(p, no);
                }
            }
            case "yuding" -> {
                Integer no = num(args, 1);
                if (no != null && plugin.slot(no).isEmpty()) {
                    plugin.pick(p, no);
                }
            }
            default -> {
                if (!rent) {
                    plugin.msg(p, "<red>没有权限");
                    return;
                }
                switch (sub) {
                    case "zu" -> plugin.startRent(p, num(args, 1));
                    case "sheding" -> plugin.setWarp(p);
                    case "xuzu" -> plugin.renew(p);
                    case "zidong" -> plugin.toggleAuto(p);
                    case "dayang" -> plugin.toggleClosed(p);
                    case "tuizu" -> {
                        if (args.length >= 2 && args[1].equals("queren")) {
                            plugin.cancel(p);
                        } else if (plugin.requireMine(p) != null) {
                            plugin.msg(p, "<yellow>退租后告示牌立刻空出来，<red>不退钱</red>。确定的话输入 <white>/ggl tuizu queren</white>");
                        }
                    }
                    case "wenzi" -> wenzi(p, args);
                    default -> help(p);
                }
            }
        }
    }

    private void wenzi(Player p, String[] args) {
        Slot s = plugin.requireMine(p);
        if (s == null) {
            return;
        }
        if (args.length < 2) {
            EditDialog.open(plugin, p, s);
            return;
        }
        Integer line = num(args, 1);
        if (line == null || line < 1 || line > 4) {
            plugin.msg(p, "<red>用法：/ggl wenzi 行号(1~4) 文字；不带文字就清空这一行");
            return;
        }
        String text = args.length >= 3 ? String.join(" ", Arrays.copyOfRange(args, 2, args.length)) : "";
        String[] lines = new String[4];
        for (int i = 0; i < 4; i++) {
            lines[i] = s.line(i);
        }
        lines[line - 1] = text;
        plugin.applyText(p, lines, null, null, Math.min(5, plugin.settings().editCooldown()));
    }

    private void help(Player p) {
        plugin.msg(p, "<gold>公告栏指令");
        String[] lines = {
            "/ggl  打开菜单（主城里能点牌子传送）",
            "/ggl zu  在你的店门口租一块（" + Signs.fmt(plugin.settings().price()) + " 金币 / " + plugin.settings().days() + " 天）",
            "/ggl wenzi [行号 文字]  改字", "/ggl sheding  把传送点改到脚下", "/ggl xuzu  续租",
            "/ggl zidong  自动续租开关", "/ggl dayang  打烊开关", "/ggl tuizu  退租（不退钱）", "/ggl wode  我的告示牌"};
        for (String l : lines) {
            p.sendMessage(plugin.mm("<gray>  " + l.replace("<", "&lt;")));
        }
    }

    private static Integer num(String[] args, int i) {
        if (args.length <= i) {
            return null;
        }
        try {
            int n = Integer.parseInt(args[i]);
            return n >= 1 && n <= 24 ? n : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String rest(String[] args, int from) {
        return args.length > from ? String.join(" ", Arrays.copyOfRange(args, from, args.length)) : "管理员处理";
    }

    @SuppressWarnings("deprecation")
    private void admin(CommandSender sender, String[] args) {
        if (!sender.hasPermission("sg.board.admin")) {
            plugin.msg(sender, "<red>没有权限");
            return;
        }
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        UUID actor = sender instanceof Player p ? p.getUniqueId() : null;
        Integer no = num(args, 1);
        switch (sub) {
            case "refresh" -> {
                plugin.signs().load();
                plugin.signs().renderAll();
                plugin.msg(sender, "<green>已重画 " + plugin.signs().count() + " 块牌子");
            }
            case "bind" -> {
                if (!(sender instanceof Player p) || no == null) {
                    plugin.msg(sender, "<red>用法（准星对着牌子）：/ggl admin bind 编号");
                    return;
                }
                Block b = p.getTargetBlockExact(6);
                if (b == null) {
                    plugin.msg(p, "<red>准星没对着方块");
                    return;
                }
                BlockFace face = b.getBlockData() instanceof Directional d ? d.getFacing()
                        : b.getBlockData() instanceof Rotatable r ? r.getRotation() : BlockFace.SOUTH;
                try {
                    plugin.signs().bind(no, b, face);
                    plugin.signs().render(no);
                    plugin.msg(p, "<green>已把这块绑成 " + BoardPlugin.two(no) + " 号（朝 " + face + "）");
                } catch (java.io.IOException e) {
                    plugin.msg(p, "<red>写 slots.yml 失败：" + e.getMessage());
                }
            }
            case "qingkong", "shouhui", "tuikuan" -> {
                if (no == null) {
                    plugin.msg(sender, "<red>用法：/ggl admin " + sub + " 编号 [原因]");
                    return;
                }
                Slot s = plugin.slot(no);
                if (s.isEmpty()) {
                    plugin.msg(sender, "<yellow>这块是空的");
                    return;
                }
                String reason = rest(args, 2);
                switch (sub) {
                    case "qingkong" -> plugin.adminClear(s, actor, reason);
                    case "shouhui" -> plugin.adminRevoke(s, actor, reason, false);
                    default -> plugin.adminRevoke(s, actor, reason.equals("管理员处理") ? "服务器原因" : reason, true);
                }
                plugin.msg(sender, "<green>好了");
            }
            case "jinzu", "jiejin" -> {
                if (args.length < 2) {
                    plugin.msg(sender, "<red>用法：/ggl admin jinzu 玩家 [天数]，/ggl admin jiejin 玩家");
                    return;
                }
                OfflinePlayer op = Bukkit.getOfflinePlayer(args[1]);
                if (sub.equals("jiejin")) {
                    plugin.ban(op.getUniqueId(), 1, "解禁");
                    plugin.msg(sender, "<green>已解禁 " + args[1]);
                    return;
                }
                long until = 0;
                if (args.length >= 3) {
                    try {
                        until = System.currentTimeMillis() + Long.parseLong(args[2]) * plugin.settings().dayMillis();
                    } catch (NumberFormatException ignored) {
                        // 不写天数就是永久
                    }
                }
                plugin.ban(op.getUniqueId(), until, rest(args, 3));
                plugin.msg(sender, "<green>已禁止 " + args[1] + " 租告示牌" + (until == 0 ? "（永久）" : ""));
            }
            case "log" -> {
                if (no == null) {
                    plugin.msg(sender, "<red>用法：/ggl admin log 编号");
                    return;
                }
                int n = no;
                plugin.database().query(c -> Repo.logs(c, n, 20)).thenAccept(rows ->
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            plugin.msg(sender, "<gold>" + BoardPlugin.two(n) + " 号最近 " + rows.size() + " 条记录");
                            for (Repo.LogRow r : rows) {
                                String who = r.actor() == null ? "系统" : nameOf(r.actor());
                                sender.sendMessage(plugin.mm("<gray>" + plugin.date(r.time()) + " " + r.type() + " "
                                        + who + (r.money() != 0 ? " " + Signs.fmt(r.money()) : "") + " </gray>")
                                        .append(net.kyori.adventure.text.Component.text(r.detail() == null ? "" : r.detail())));
                            }
                        }));
            }
            case "give" -> {
                if (args.length < 4) {
                    plugin.msg(sender, "<red>用法：/ggl admin give 玩家 编号 天数");
                    return;
                }
                Integer slot = num(args, 2);
                int days;
                try {
                    days = Integer.parseInt(args[3]);
                } catch (NumberFormatException e) {
                    days = 0;
                }
                if (slot == null || days <= 0 || !plugin.slot(slot).isEmpty()) {
                    plugin.msg(sender, "<red>编号或天数不对，或者这块不是空的");
                    return;
                }
                plugin.adminGive(plugin.slot(slot), Bukkit.getOfflinePlayer(args[1]), days, actor);
                plugin.msg(sender, "<green>送出去了（对方的传送点要自己 /ggl sheding）");
            }
            default -> plugin.msg(sender, "<gray>/ggl admin bind|qingkong|shouhui|tuikuan|jinzu|jiejin|log|give|refresh");
        }
    }

    private static String nameOf(String uuid) {
        try {
            String n = Bukkit.getOfflinePlayer(UUID.fromString(uuid)).getName();
            return n == null ? uuid.substring(0, 8) : n;
        } catch (IllegalArgumentException e) {
            return uuid;
        }
    }

    @Override
    public Collection<String> suggest(CommandSourceStack src, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length <= 1) {
            String pre = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            for (String s : SUBS) {
                if (s.startsWith(pre)) {
                    out.add(s);
                }
            }
            if (src.getSender().hasPermission("sg.board.admin")) {
                for (String s : List.of("admin", "reload")) {
                    if (s.startsWith(pre)) {
                        out.add(s);
                    }
                }
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("admin") && src.getSender().hasPermission("sg.board.admin")) {
            for (String s : ADMIN) {
                if (s.startsWith(args[1].toLowerCase(Locale.ROOT))) {
                    out.add(s);
                }
            }
        }
        return out;
    }
}
