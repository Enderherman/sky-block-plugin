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

/** 奖品清单、外观、往期柜、记录共用的列表页。 */
final class ListMenu extends Menu {

    private record Row(ItemStack icon, Consumer<ClickType> act) {
    }

    private static final int PAGE = 45;

    private final ChoujiangPlugin plugin;
    private final Supplier<List<Row>> rows;
    private final String none;
    private int page;

    private ListMenu(ChoujiangPlugin plugin, String title, String none, Supplier<List<Row>> rows) {
        super(6, title);
        this.plugin = plugin;
        this.none = none;
        this.rows = rows;
    }

    @Override
    void draw(Player p) {
        List<Row> all = rows.get();
        for (int i = 0; i < PAGE && page * PAGE + i < all.size(); i++) {
            Row r = all.get(page * PAGE + i);
            put(i, r.icon(), r.act() == null ? null : t -> {
                r.act().accept(t);
                refresh(p);
            });
        }
        if (all.isEmpty()) {
            put(22, Text.icon(Material.BARRIER, none, false, List.of()), null);
        }
        if (page > 0) {
            put(45, Text.icon(Material.ARROW, "&e上一页", false, List.of()), t -> turn(p, -1));
        }
        put(49, Text.icon(Material.OAK_DOOR, "&e返回", false, List.of()), t -> plugin.later(() -> new MainMenu(plugin).open(p)));
        if ((page + 1) * PAGE < all.size()) {
            put(53, Text.icon(Material.ARROW, "&e下一页", false, List.of()), t -> turn(p, 1));
        }
    }

    private void turn(Player p, int by) {
        page += by;
        refresh(p);
    }

    static Menu prizes(ChoujiangPlugin plugin, Player p) {
        return new ListMenu(plugin, "&0全部奖品和概率", "", () -> {
            Pool pool = plugin.pool();
            Pool.Period now = plugin.period();
            Odds odds = pool.odds();
            double jackpot = odds.jackpotNow(plugin.book().since(p.getUniqueId()));
            List<String> left = plugin.cosmeticsLeft(p);
            double cosmetic = jackpot >= 1 || left.isEmpty() ? 0 : odds.cosmetic();
            List<Row> out = new ArrayList<>();
            now.jackpot().forEach(id -> out.add(prize(plugin, p, id, "&6头奖&f，你下一次的概率 &e" + MainMenu.percent(jackpot))));
            now.spare().forEach(id -> out.add(prize(plugin, p, id, "&6头奖备选&f，头奖里有你已经有的才换成它")));
            now.cosmetic().forEach(id -> out.add(prize(plugin, p, id, left.contains(id)
                    ? "&d外观&f，你下一次的概率 &e" + MainMenu.percent(cosmetic / left.size()) : "&d外观&f，每样只出一次")));
            now.block().forEach(id -> out.add(prize(plugin, p, id, "&f盖房方块，你下一次的概率 &e" + MainMenu.percent((1 - jackpot - cosmetic) / now.block().size()))));
            return out;
        });
    }

    private static Row prize(ChoujiangPlugin plugin, Player p, String id, String odds) {
        Prize z = plugin.pool().prizes().get(id);
        List<String> lore = about(z);
        lore.add(odds);
        boolean own = z.once() && plugin.owns(p, z);
        if (own) {
            lore.add("&a已经有了");
        }
        return new Row(Text.icon(z.icon(), z.name(), own, lore), null);
    }

    private static List<String> about(Prize z) {
        List<String> lore = new ArrayList<>();
        if (!z.text().isEmpty()) {
            lore.add("&f" + z.text());
        }
        if (z.kind() == Prize.Kind.SKIN) {
            lore.add("&f武器外观，只换样子，没有加成");
        }
        if (z.kind() == Prize.Kind.TITLE) {
            lore.add("&f好看用的，没有加成");
        }
        if (z.once() && z.kind() == Prize.Kind.ITEMS) {
            for (ItemStack it : z.items()) {
                if (it.getType() == Material.PLAYER_HEAD) {
                    lore.add("&7" + net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(it.getItemMeta().displayName()) + " x" + it.getAmount());
                }
            }
        }
        return lore;
    }

    static Menu looks(ChoujiangPlugin plugin, Player p) {
        return new ListMenu(plugin, "&0我的外观", "&f还没有外观", () -> {
            UUID id = p.getUniqueId();
            Book book = plugin.book();
            List<Row> out = new ArrayList<>();
            for (Prize z : plugin.pool().prizes().values()) {
                if (book.has(id, z.id()) && z.kind() == Prize.Kind.SKIN) {
                    boolean on = z.id().equals(Skins.on(p.getInventory().getItemInMainHand()));
                    out.add(new Row(Text.icon(z.icon(), z.name(), true, List.of("&f" + z.text(), "&f只换样子，伤害和附魔不变",
                            on ? "&a手上这把正在用，点一下换回原样" : "&e把武器拿在主手，点一下换上")), t -> plugin.skins().toggle(p, z)));
                    continue;
                }
                if (!book.has(id, z.id()) || z.kind() != Prize.Kind.TRAIL && z.kind() != Prize.Kind.JOIN) {
                    continue;
                }
                boolean trail = z.kind() == Prize.Kind.TRAIL;
                boolean on = trail ? z.id().equals(book.trail(id)) : !book.fireworkOff(id);
                out.add(new Row(Text.icon(z.icon(), z.name(), on, List.of(on ? "&a正在用，点一下关掉" : "&e点一下打开")), t -> {
                    if (trail) {
                        book.trail(id, on ? "" : z.id());
                    } else {
                        book.fireworkOff(id, on);
                    }
                    book.save();
                }));
            }
            return out;
        });
    }

    static Menu past(ChoujiangPlugin plugin, Player p) {
        return new ListMenu(plugin, "&0往期柜", "&f这是第一期，柜子还是空的", () -> plugin.past().stream().map(z -> {
            List<String> lore = about(z);
            boolean own = plugin.owns(p, z);
            lore.add(own ? "&a已经有了" : "&f价格：&6" + String.format("%,d", z.price()) + " &f金币");
            if (!own) {
                lore.add("&eShift+左键购买");
            }
            return new Row(Text.icon(z.icon(), z.name(), own, lore), own ? null : t -> {
                if (t == ClickType.SHIFT_LEFT) {
                    plugin.buy(p, z);
                }
            });
        }).toList());
    }

    static Menu log(ChoujiangPlugin plugin, Player p) {
        List<Row> rows = plugin.log().of(p.getUniqueId(), 450).stream()
                .map(l -> new Row(Text.icon(l.prize().startsWith("【头奖】") ? Material.GOLD_INGOT : Material.PAPER, "&f" + l.prize(), false, List.of("&7" + l.time() + "，用了 " + l.paid())), null)).toList();
        return new ListMenu(plugin, "&0我的抽奖记录", "&f还没有抽过", () -> rows);
    }
}
