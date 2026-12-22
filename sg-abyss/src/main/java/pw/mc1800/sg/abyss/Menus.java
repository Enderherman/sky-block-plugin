package pw.mc1800.sg.abyss;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** 两个界面：塔的首页、祝福三选一。 */
final class Menus {

    static final int START = 13;
    static final int CLOSE = 49;
    static final int BACK = 45;
    static final int[] PICK = {11, 13, 15};

    static final class Home implements InventoryHolder {
        private Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    static final class Choose implements InventoryHolder {
        final Run run;
        /** 打开时的那三个选项；换了一批以后旧界面点了不算。 */
        final List<Bless> offer;
        private Inventory inv;

        Choose(Run run) {
            this.run = run;
            this.offer = run.offer();
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private Menus() {
    }

    private static void fill(Inventory inv, Material m) {
        ItemStack g = Text.icon(m, 1, "&r", List.of(), false);
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, g);
        }
    }

    static void home(AbyssPlugin pl, Player p) {
        Home h = new Home();
        Inventory inv = Bukkit.createInventory(h, 54, Text.c("&8深渊之塔"));
        h.inv = inv;
        fill(inv, Material.BLACK_STAINED_GLASS_PANE);
        int skip = pl.getConfig().getInt("skip-seconds", 20);
        List<String> rules = new ArrayList<>(List.of(
                "&f每层随机一个场景，打完所有怪上一层",
                "&f每清一层，&d三选一祝福&f，同一种最多叠 3 级",
                "&f每 5 层有一个首领，&c地上的红圈要躲开"));
        if (skip > 0) {
            rules.add("&f" + skip + " 秒内清完一层，&a直接跳过下一层");
        }
        rules.addAll(List.of("", "&f你自己的装备和技能照常有用",
                "&f倒下或离开，这一局就结束", "&a死亡不掉落，也不消耗图腾"));
        inv.setItem(11, Text.icon(Material.BOOK, 1, "&e&l怎么玩", rules, false));
        Run r = pl.runs().get(p.getUniqueId());
        inv.setItem(START, Text.icon(Material.ENDER_EYE, 1, r == null ? "&5&l进入深渊之塔" : "&c&l离开深渊之塔",
                r == null ? List.of("&f从第 1 层开始往上爬", "", "&e点击进入")
                        : List.of("&f现在在第 " + r.floor() + " 层", "&f离开就结算这一局", "", "&e点击离开"), true));
        inv.setItem(15, Text.icon(Material.GOLD_INGOT, 1, "&6&l奖励", rewardLore(pl, p), false));
        int slot = 28;
        for (Bless b : Bless.values()) {
            inv.setItem(slot, Text.icon(b.icon, 1, b.title, List.of(
                    "&81 级 " + b.describe(1), "&82 级 " + b.describe(2), "&83 级 " + b.describe(3)), false));
            slot++;
            if (slot == 33) {
                slot = 37;
            }
        }
        inv.setItem(34, Text.icon(Material.PAPER, 1, "&b&l我的纪录", List.of(
                "&f最高：&d" + pl.store().best(p.getUniqueId()) + " &f层",
                "&f今天最高：&a" + pl.store().todayBest(p.getUniqueId()) + " &f层",
                "&f打过：&7" + pl.store().runs(p.getUniqueId()) + " &f局"), false));
        inv.setItem(CLOSE, Text.icon(Material.BARRIER, 1, "&c&l关闭", List.of(), false));
        if (r == null) {
            inv.setItem(BACK, Text.icon(Material.ARROW, 1, "&f&l返回总菜单", List.of(), false));
        }
        p.openInventory(inv);
    }

    private static List<String> rewardLore(AbyssPlugin pl, Player p) {
        List<String> l = new ArrayList<>();
        l.add("&f第 5 层 &6" + Text.num(pl.goldAt(5)) + " 金币 &7· &f第 10 层 &6" + Text.num(pl.goldAt(10)) + " 金币");
        l.add("&f越高越多，这一局结束时一起发");
        l.add("");
        l.add("&f首领层另给：");
        for (int f : pl.bossRewardFloors()) {
            l.add("&7 · &f第 " + f + " 层：&d" + pl.bossReward(f).getString("text", ""));
        }
        l.add("");
        l.add("&7今天已经打过的层（" + pl.store().todayBest(p.getUniqueId()) + " 层以内）");
        l.add("&7金币只给 " + Math.round(pl.getConfig().getDouble("rewards.repeat-ratio", 0.3) * 100) + "%，首领奖励不重复给");
        return l;
    }

    static void choose(Run run, Player p) {
        Choose h = new Choose(run);
        Inventory inv = Bukkit.createInventory(h, 27, Text.c("&5第 " + run.floor() + " 层已清 · 选一个祝福"));
        h.inv = inv;
        fill(inv, Material.PURPLE_STAINED_GLASS_PANE);
        List<Bless> offer = run.offer();
        for (int i = 0; i < offer.size() && i < PICK.length; i++) {
            Bless b = offer.get(i);
            int now = run.level(b);
            List<String> lore = new ArrayList<>();
            if (now > 0) {
                lore.add("&f现在 " + now + " 级：" + b.describe(now));
            }
            lore.add("&f选了变 &a" + (now + 1) + " 级&f：" + b.describe(now + 1));
            lore.add("");
            lore.add("&e点击选择");
            inv.setItem(PICK[i], Text.icon(b.icon, now + 1, b.title, lore, now > 0));
        }
        p.openInventory(inv);
    }
}
