package pw.mc1800.sg.icewater;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * /baltop [page] (aliases /moneytop /balancetop): coin leaderboard in chat, 10 per page,
 * styled like the SG-Shop prompt box (purple border). Balances come from the Vault economy
 * (OpenEco) over all offline players, cached for 60 seconds.
 */
final class Baltop implements CommandExecutor, TabCompleter {

    private static final int PAGE_SIZE = 10;
    private static final long CACHE_MS = 60_000;
    private static final String BORDER = "+-----------------------------------------------+";
    private static final TextColor PURPLE = NamedTextColor.DARK_PURPLE;
    private static final TextColor GOLD = NamedTextColor.GOLD;
    private static final TextColor SILVER = TextColor.color(0xD8D8D8);
    private static final TextColor BRONZE = TextColor.color(0xCD7F32);

    private record Entry(String name, double balance) {}

    private final JavaPlugin plugin;
    private List<Entry> cache = List.of();
    private long cachedAt;

    Baltop(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    private Economy economy() {
        RegisteredServiceProvider<Economy> rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
        return rsp == null ? null : rsp.getProvider();
    }

    private List<Entry> ranking(Economy eco) {
        long now = System.currentTimeMillis();
        if (now - cachedAt < CACHE_MS && !cache.isEmpty()) return cache;
        List<Entry> list = new ArrayList<>();
        for (OfflinePlayer op : Bukkit.getOfflinePlayers()) {
            String name = op.getName();
            if (name == null) continue;
            try {
                if (!eco.hasAccount(op)) continue;
                list.add(new Entry(name, eco.getBalance(op)));
            } catch (RuntimeException e) {
                // one broken account must not break the whole list
            }
        }
        list.sort((a, b) -> {
            int c = Double.compare(b.balance(), a.balance());
            return c != 0 ? c : a.name().compareToIgnoreCase(b.name());
        });
        cache = Collections.unmodifiableList(list);
        cachedAt = now;
        return cache;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        Economy eco = economy();
        if (eco == null) {
            sender.sendMessage(Component.text("经济系统暂不可用，请稍后再试。", NamedTextColor.RED));
            return true;
        }
        int page = 1;
        if (args.length > 0) {
            try {
                page = Integer.parseInt(args[0]);
            } catch (NumberFormatException e) {
                sender.sendMessage(Component.text("页码要是数字，例如 /baltop 2", NamedTextColor.RED));
                return true;
            }
        }
        List<Entry> list = ranking(eco);
        int pages = Math.max(1, (list.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        if (page < 1 || page > pages) {
            sender.sendMessage(Component.text("没有第 " + page + " 页，排行榜一共 " + pages + " 页（/baltop 1~" + pages + "）。",
                    NamedTextColor.RED));
            return true;
        }

        DecimalFormat fmt = new DecimalFormat("#,##0");
        sender.sendMessage(Component.text(BORDER, PURPLE));
        sender.sendMessage(row(Component.text("━━ 金币排行榜 第 " + page + "/" + pages + " 页 ━━", NamedTextColor.LIGHT_PURPLE)
                .decorate(TextDecoration.BOLD)));
        if (list.isEmpty()) {
            sender.sendMessage(row(Component.text("还没有人上榜", NamedTextColor.GRAY)));
        }
        int from = (page - 1) * PAGE_SIZE;
        for (int i = from; i < Math.min(from + PAGE_SIZE, list.size()); i++) {
            Entry e = list.get(i);
            int pos = i + 1;
            TextColor c = pos == 1 ? GOLD : pos == 2 ? SILVER : pos == 3 ? BRONZE : NamedTextColor.WHITE;
            Component line = Component.text("#" + pos + " ", c).decoration(TextDecoration.BOLD, pos <= 3)
                    .append(Component.text(e.name() + " ", c).decoration(TextDecoration.BOLD, false))
                    .append(Component.text(fmt.format(Math.floor(e.balance())) + " 金币", NamedTextColor.YELLOW)
                            .decoration(TextDecoration.BOLD, false));
            sender.sendMessage(row(line));
        }
        if (page < pages) {
            String next = "/baltop " + (page + 1);
            sender.sendMessage(row(Component.text("输入 ", NamedTextColor.GRAY)
                    .append(Component.text(next, NamedTextColor.AQUA)
                            .clickEvent(ClickEvent.runCommand(next))
                            .hoverEvent(HoverEvent.showText(Component.text("点击查看第 " + (page + 1) + " 页"))))
                    .append(Component.text(" 查看下一页", NamedTextColor.GRAY))));
        }
        sender.sendMessage(Component.text(BORDER, PURPLE));
        return true;
    }

    private static Component row(Component content) {
        return Component.text("| ", PURPLE).append(content);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) return List.of();
        int pages = Math.max(1, (cache.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        List<String> out = new ArrayList<>();
        for (int p = 1; p <= pages; p++) {
            String s = Integer.toString(p);
            if (s.startsWith(args[0])) out.add(s);
        }
        return out;
    }
}
