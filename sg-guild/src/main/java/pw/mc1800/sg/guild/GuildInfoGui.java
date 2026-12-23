package pw.mc1800.sg.guild;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import pw.mc1800.sg.guild.model.Guild;
import pw.mc1800.sg.guild.model.Member;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** 「公会增益」和「公会周目标」两个界面（/g zengyi、/g zhou）。 */
final class GuildInfoGui implements Listener {

    private static final int[] LEVEL_SLOTS = {11, 12, 13, 14, 15};
    private static final int[] GOAL_SLOTS = {11, 13, 15, 10, 16, 12, 14};

    private final GuildPlugin plugin;

    GuildInfoGui(GuildPlugin plugin) {
        this.plugin = plugin;
    }

    private static final class Holder implements InventoryHolder {
        final Map<Integer, Consumer<Player>> clicks = new HashMap<>();
        Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private Holder frame(String title) {
        Holder h = new Holder();
        h.inv = Bukkit.createInventory(h, 45, Component.text(title));
        ItemStack pane = item(Material.GRAY_STAINED_GLASS_PANE, Component.text(" "), List.of(), false);
        for (int i = 0; i < 45; i++) {
            h.inv.setItem(i, pane);
        }
        h.inv.setItem(40, item(Material.BARRIER, text("关闭", NamedTextColor.RED), List.of(), false));
        h.clicks.put(40, Player::closeInventory);
        return h;
    }

    // ---------- 增益 ----------

    void openPerks(Player p) {
        GuildPerks.Config c = plugin.perkConfig();
        if (!c.enabled()) {
            plugin.messages().send(p, "perks.disabled");
            return;
        }
        Member m = plugin.manager().member(p.getUniqueId());
        Guild g = m == null ? null : plugin.manager().guild(m.guildId());
        int now = g == null ? 0 : g.level();
        Holder h = frame("公会增益");
        List<Component> head = new ArrayList<>();
        head.add(white(g == null ? "你还没有公会，加入以后就有增益" : "你的公会：" + g.name() + "，" + now + " 级"));
        if (m != null && plugin.perks().hoursLeft(m) > 0) {
            head.add(text("加入满 " + c.joinHours() + " 小时才生效，还差 " + plugin.perks().hoursLeft(m) + " 小时", NamedTextColor.YELLOW));
        }
        head.add(white("增益一直有效，升级后换成更高一档"));
        head.add(gray(c.offText()));
        h.inv.setItem(4, item(Material.BEACON, text("公会增益", NamedTextColor.GOLD), head, false));
        List<GuildSettings.LevelInfo> levels = plugin.settings().levels();
        for (int i = 0; i < Math.min(levels.size(), LEVEL_SLOTS.length); i++) {
            GuildSettings.LevelInfo l = levels.get(i);
            List<Component> lore = new ArrayList<>();
            for (String s : perkLines(l.level())) {
                lore.add(white(s));
            }
            lore.add(Component.empty());
            lore.add(gray("人数上限 " + l.maxMembers() + "，" + landName() + "最大 " + l.maxSide() + "×" + l.maxSide()));
            boolean have = now >= l.level();
            if (have) {
                lore.add(text(now == l.level() ? "✔ 现在是这一级" : "✔ 已经超过", NamedTextColor.GREEN));
            } else {
                lore.add(text("升级要公会资金 " + plugin.economy().format(l.cost()), NamedTextColor.GOLD));
            }
            boolean next = g != null && plugin.settings().nextLevel(now) == l;
            if (next) {
                lore.add(gray("现在有 " + plugin.economy().format(g.funds())));
                lore.add(text("点击升级（会长、副会长）", NamedTextColor.YELLOW));
                h.clicks.put(LEVEL_SLOTS[i], q -> {
                    q.closeInventory();
                    plugin.service().upgrade(q);
                });
            }
            h.inv.setItem(LEVEL_SLOTS[i], item(have ? Material.LIME_DYE : next ? Material.YELLOW_DYE : Material.GRAY_DYE,
                    text(l.level() + " 级公会", have ? NamedTextColor.GREEN : NamedTextColor.YELLOW), lore, now == l.level()));
        }
        h.inv.setItem(21, item(Material.CLOCK, text("本周公会目标", NamedTextColor.AQUA), List.of(white("一起完成，公会和出力的人都有奖"),
                text("点击查看", NamedTextColor.YELLOW)), false));
        h.clicks.put(21, this::openWeekly);
        banquetButton(h, 23, g);
        p.openInventory(h.inv);
    }

    /** 某一级有什么，菜单和升级提示都用这份。 */
    List<String> perkLines(int level) {
        GuildPerks.Config c = plugin.perkConfig();
        GuildPerks.Level l = c.level(level);
        List<String> r = new ArrayList<>();
        if (l.xp() > 0) {
            r.add("技能经验 +" + pct(l.xp()));
        }
        if (l.dig() > 0) {
            r.add("挖掘速度 +" + pct(l.dig()));
        }
        if (l.speed() > 0) {
            r.add("移动速度 +" + pct(l.speed()));
        }
        if (l.health() > 0) {
            r.add("生命上限 +" + trim(l.health() / 2) + " 颗心");
        }
        if (l.fee() <= 0) {
            r.add("不在主城买卖也免手续费");
        } else if (l.fee() < 1) {
            r.add("不在主城买卖，手续费打 " + trim(l.fee() * 10) + " 折");
        }
        List<String> land = new ArrayList<>();
        if (level >= c.flyLevel()) {
            land.add("能飞");
        }
        if (level >= c.noHungerLevel()) {
            land.add("不掉饱食度");
        }
        if (level >= c.regenLevel()) {
            land.add("慢慢回血");
        }
        if (!land.isEmpty()) {
            r.add("自家" + landName() + "里：" + String.join("、", land));
        }
        if (level >= c.cropLevel()) {
            r.add("自家" + landName() + "的庄稼长得快 " + pct(c.cropBonus()));
        }
        if (c.islandNoHungerLevel() > 0 && level >= c.islandNoHungerLevel()) {
            r.add("自己的空岛上：不掉饱食度");
        }
        if (c.islandCropLevel() > 0 && level >= c.islandCropLevel()) {
            r.add("岛主是成员的空岛，庄稼长得快 " + pct(c.islandCropBonus()));
        }
        return r;
    }

    /** 生存区叫公会地，空岛区叫公会岛。 */
    private String landName() {
        return plugin.settings().flat() ? "公会地" : "公会岛";
    }

    private void banquetButton(Holder h, int slot, Guild g) {
        GuildPerks.Config c = plugin.perkConfig();
        if (!c.enabled() || c.banquetCost() <= 0) {
            return;
        }
        long left = g == null ? 0 : plugin.weekly().banquetUntil(g.id()) - System.currentTimeMillis();
        h.inv.setItem(slot, item(Material.CAKE, text("公会宴", NamedTextColor.LIGHT_PURPLE), List.of(
                white("花公会资金 " + plugin.economy().format(c.banquetCost()) + " 摆一桌"),
                white("在线成员吃饱，全公会急迫 I 共 " + c.banquetMillis() / 60_000 + " 分钟"),
                left > 0 ? text("正在进行，还剩 " + (left / 60_000 + 1) + " 分钟", NamedTextColor.GREEN)
                        : text("点击摆宴（会长、副会长）", NamedTextColor.YELLOW)), left > 0));
        h.clicks.put(slot, q -> {
            q.closeInventory();
            plugin.service().banquet(q);
        });
    }

    // ---------- 周目标 ----------

    void openWeekly(Player p) {
        GuildWeekly w = plugin.weekly();
        if (!w.cfg().enabled()) {
            plugin.messages().send(p, "perks.disabled");
            return;
        }
        Guild g = plugin.manager().guildOf(p.getUniqueId());
        if (g == null) {
            plugin.messages().send(p, "no-guild");
            return;
        }
        GuildWeekly.Week week = w.week(g);
        Holder h = frame("公会周目标");
        h.inv.setItem(4, item(Material.CLOCK, text("本周目标", NamedTextColor.GOLD), List.of(
                white("每周一 " + w.cfg().resetHour() + ":00 换新，全公会一起攒"),
                white("每完成一个：公会资金 +" + plugin.economy().format(w.cfg().funds())),
                white("出力满 " + pct(w.cfg().share()) + " 的人：" + w.cfg().rewardText()),
                gray("目标按最近 " + w.cfg().activeDays() + " 天签过到的人数定，最少按 " + w.cfg().minActive() + " 人")), false));
        int i = 0;
        for (Map.Entry<String, Integer> e : week.targets.entrySet()) {
            GuildWeekly.Goal goal = w.cfg().goals().get(e.getKey());
            if (goal == null || i >= GOAL_SLOTS.length) {
                continue;
            }
            int total = week.total(goal.type());
            boolean done = week.done.contains(goal.type());
            List<Component> lore = new ArrayList<>();
            lore.add(white("进度 " + total + " / " + e.getValue() + " " + goal.unit()));
            lore.add(bar(total / (double) e.getValue()));
            if (!goal.hint().isEmpty()) {
                lore.add(gray(goal.hint()));
            }
            Map<UUID, Integer> parts = week.parts.getOrDefault(goal.type(), Map.of());
            if (!parts.isEmpty()) {
                lore.add(Component.empty());
                parts.entrySet().stream().sorted(Map.Entry.<UUID, Integer>comparingByValue().reversed()).limit(6).forEach(x -> {
                    Member m = g.members().get(x.getKey());
                    lore.add(white((m == null ? "已退出的成员" : m.name()) + "：" + x.getValue()));
                });
            }
            if (done) {
                lore.add(text("✔ 已完成", NamedTextColor.GREEN));
            }
            Material mat = Material.matchMaterial(goal.icon());
            h.inv.setItem(GOAL_SLOTS[i++], item(mat == null ? Material.PAPER : mat,
                    text(goal.name(), done ? NamedTextColor.GREEN : NamedTextColor.YELLOW), lore, done));
        }
        if (w.cfg().rivalry()) {
            List<Component> lore = new ArrayList<>();
            lore.add(white("每周一结算，分最高的公会拿周冠军称号"));
            lore.add(gray("取出力最多的 3 个人平均分，人多不占便宜"));
            lore.add(gray("至少 " + w.cfg().rivalryMin() + " 个公会有分才评"));
            lore.add(Component.empty());
            List<Guild> rank = w.ranking();
            for (int k = 0; k < Math.min(5, rank.size()); k++) {
                lore.add(text((k + 1) + ". " + rank.get(k).name() + "  " + w.score(rank.get(k)) + " 分",
                        rank.get(k) == g ? NamedTextColor.GREEN : NamedTextColor.WHITE));
            }
            if (rank.isEmpty()) {
                lore.add(gray("本周还没有公会得分"));
            }
            if (!w.championName().isEmpty()) {
                lore.add(text("上周冠军：" + w.championName(), NamedTextColor.GOLD));
            }
            h.inv.setItem(21, item(Material.GOLDEN_SWORD, text("公会对抗周", NamedTextColor.GOLD), lore, false));
        }
        banquetButton(h, 23, g);
        h.inv.setItem(36, item(Material.BEACON, text("公会增益", NamedTextColor.AQUA), List.of(text("点击查看", NamedTextColor.YELLOW)), false));
        h.clicks.put(36, this::openPerks);
        p.openInventory(h.inv);
    }

    // ---------- 点击 ----------

    @EventHandler(ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder(false) instanceof Holder h)) {
            return;
        }
        e.setCancelled(true);
        if (e.getWhoClicked() instanceof Player p && e.getClickedInventory() == e.getInventory()) {
            Consumer<Player> act = h.clicks.get(e.getRawSlot());
            if (act != null) {
                act.accept(p);
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder(false) instanceof Holder) {
            e.setCancelled(true);
        }
    }

    // ---------- 小工具 ----------

    static String pct(double v) {
        return trim(v * 100) + "%";
    }

    static String trim(double v) {
        double r = Math.round(v * 10) / 10.0;
        return r == Math.rint(r) ? String.valueOf((long) r) : String.valueOf(r);
    }

    private static Component bar(double ratio) {
        int full = (int) Math.floor(Math.min(1, ratio) * 20);
        return text("■".repeat(full), NamedTextColor.GREEN).append(text("■".repeat(20 - full), NamedTextColor.DARK_GRAY));
    }

    private static Component text(String s, TextColor c) {
        return Component.text(s, c).decoration(TextDecoration.ITALIC, false);
    }

    private static Component white(String s) {
        return text(s, NamedTextColor.WHITE);
    }

    private static Component gray(String s) {
        return text(s, NamedTextColor.GRAY);
    }

    private static ItemStack item(Material m, Component name, List<Component> lore, boolean glow) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(name);
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.values());
        if (glow) {
            meta.setEnchantmentGlintOverride(true);
        }
        it.setItemMeta(meta);
        return it;
    }
}
