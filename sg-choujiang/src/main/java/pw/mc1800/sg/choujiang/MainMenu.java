package pw.mc1800.sg.choujiang;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** 抽奖首页，概率、保底还差几次、结束时间都写在上面。 */
final class MainMenu extends Menu {

    private final ChoujiangPlugin plugin;

    MainMenu(ChoujiangPlugin plugin) {
        super(5, "&0抽奖");
        this.plugin = plugin;
    }

    @Override
    void draw(Player p) {
        UUID id = p.getUniqueId();
        Book book = plugin.book();
        Pool.Period now = plugin.period();
        Odds odds = plugin.pool().odds();
        int left = odds.pity() - book.since(id);
        int tickets = book.tickets(id);

        List<String> jackpot = new ArrayList<>(List.of("&f头奖一次全给："));
        now.jackpot().stream().map(plugin.pool().prizes()::get).forEach(z -> jackpot.add("  " + z.name() + (plugin.owns(p, z) ? " &7已有" : "")));
        jackpot.addAll(List.of("&f已经有的，换成备选里没有的外观，", "&f备选也全有了就给 " + plugin.getConfig().getInt("fallback-tickets") + " 张券", "",
                "&f每次 &e" + percent(odds.jackpot()) + (odds.riseAfter() < odds.pity() - 1 ? "&f，" + odds.riseAfter() + " 次后每次 &e" + percent(odds.jackpot() * odds.riseTimes()) : ""),
                "&f抽满 &e" + odds.pity() + " &f次必出，你下一次的概率 &e" + percent(odds.jackpotNow(book.since(id))),
                "&f你最多再抽 &e" + left + " &f次就出头奖", "&7每人自己算，换期不清零，出了头奖重新数"));
        if (!plugin.ends().isEmpty()) {
            jackpot.add("&f这一期到 &e" + plugin.ends());
        }
        put(4, Text.icon(plugin.pool().prizes().get(now.jackpot().getLast()).icon(), now.name(), true, jackpot), null);

        button(p, 20, 1, tickets);
        button(p, 24, 10, tickets);
        boolean ready = plugin.weeklyReady(p);
        List<String> ticket = new ArrayList<>(List.of("&f抽的时候先用券，不够再用金币", "&f每周一起能来领 " + plugin.getConfig().getInt("weekly-tickets") + " 张，要在这个区玩满 " + plugin.getConfig().getInt("weekly-min-hours") + " 小时",
                ready ? "&a点一下领这周的" : "&7这周的已经领了"));
        String more = plugin.getConfig().getString("ticket-note");
        if (more != null && !more.isEmpty()) {
            ticket.add(more);
        }
        put(22, Text.icon(Material.PAPER, "&e抽奖券：" + tickets + " 张", ready, ticket), t -> {
            plugin.weekly(p);
            refresh(p);
        });

        put(36, Text.icon(Material.BOOK, "&f全部奖品和概率", false, List.of("&f每样奖品的概率都在里面")), go(p, () -> ListMenu.prizes(plugin, p)));
        put(38, Text.icon(Material.LEATHER_BOOTS, "&f我的外观", false, List.of("&f走路粒子、进服烟花、武器外观，点了就换")), go(p, () -> ListMenu.looks(plugin, p)));
        put(40, Text.icon(Material.CHEST, "&f往期柜", false, List.of("&f以前几期的外观，不用抽，直接买")), go(p, () -> ListMenu.past(plugin, p)));
        put(42, Text.icon(Material.WRITABLE_BOOK, "&f我的抽奖记录", false, List.of("&f留 " + plugin.getConfig().getInt("log-days") + " 天")), go(p, () -> ListMenu.log(plugin, p)));
        int waiting = book.waiting(id).size();
        put(44, Text.icon(Material.HOPPER, "&f领奖品" + (waiting > 0 ? "：&e" + waiting + " 样" : ""), waiting > 0, List.of("&f背包满的时候没放下的，在这里领")), t -> {
            plugin.claim(p);
            refresh(p);
        });
    }

    private void button(Player p, int slot, int n, int tickets) {
        int use = Math.min(n, tickets);
        long cost = (long) plugin.price() * (n - use);
        List<String> lore = new ArrayList<>();
        lore.add("&f要用：" + (use > 0 ? "&e" + use + " 张券 " : "") + (cost > 0 ? "&6" + String.format("%,d", cost) + " 金币" : ""));
        lore.add("&f我的金币：&6" + String.format("%,d", (long) plugin.economy().getBalance(p)));
        lore.add("&7只收游戏里赚的金币和券");
        ItemStack it = Text.icon(n == 1 ? Material.GOLD_NUGGET : Material.GOLD_BLOCK, "&e&l抽 " + n + " 次", false, lore);
        put(slot, it.asQuantity(n), t -> {
            List<ChoujiangPlugin.Result> got = plugin.draw(p, n);
            if (!got.isEmpty()) {
                plugin.later(() -> new ResultMenu(plugin, got).open(p));
            }
        });
    }

    private Consumer<ClickType> go(Player p, Supplier<Menu> to) {
        return t -> plugin.later(() -> to.get().open(p));
    }

    static String percent(double x) {
        String s = String.format("%.2f", x * 100);
        return s.replaceAll("\\.?0+$", "") + "%";
    }
}
