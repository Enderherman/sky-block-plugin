package pw.mc1800.sg.abyss;

import org.bukkit.Material;
import org.bukkit.Sound;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Supplier;

/** 每种房间给的选择：祝福、遗物、宝箱、商店、营地、奇遇。 */
final class Rewards {

    private static final Random RND = new Random();

    private Rewards() {
    }

    /** 开局：先手天赋；从高层开始的补几个珍品祝福、遗物和塔币，免得空着手上去。 */
    static void opening(Run run, Member m) {
        for (int i = 0; i < m.talent(Talent.XIANSHOU); i++) {
            m.queue.add(() -> blessing(m, "&d先手：选一个祝福", 0, false));
        }
        if (run.test) {
            return;
        }
        for (int skip = run.startFloor - 1; skip >= 10; skip -= 10) {
            m.earn(80);
            for (int i = 0; i < 4; i++) {
                m.queue.add(() -> blessing(m, "&d高层起点：选一个珍品祝福", 100, false));
            }
            m.queue.add(() -> relic(m, "&6高层起点：选一件遗物", 2));
        }
    }

    static void fightRoom(Run run, Member m, int picks) {
        boolean good = run.type() != Room.FIGHT;
        for (int i = 0; i < picks; i++) {
            m.queue.add(() -> blessing(m, "&5第 " + run.floor() + " 层已清 · 选一个祝福", good ? 20 : 0, true));
        }
        if (good) {
            m.queue.add(() -> relic(m, "&6" + run.type().title + "的战利品 · 选一件遗物", 2 + m.talent(Talent.JIANBIE)));
        }
    }

    static void quietRoom(Run run, Member m) {
        switch (run.type()) {
            case CHEST -> m.queue.add(() -> chest(m));
            case SHOP -> m.queue.add(() -> shop(m));
            case CAMP -> m.queue.add(() -> camp(m));
            default -> {
                int e = RND.nextInt(6);
                m.queue.add(() -> event(run, m, e));
            }
        }
    }

    // ---------- 祝福 ----------

    private static boolean ready(Member m, Bless b) {
        return m.level(b) < b.max() && (!b.fusion() || m.points(b.school) >= 2 && m.points(b.other) >= 2);
    }

    /** 抽 n 个祝福：已经在走的流派更容易出，融合祝福够条件后优先。 */
    static List<Bless> draw(Member m, int n) {
        List<Bless> pool = new ArrayList<>();
        for (Bless b : Bless.values()) {
            if (ready(m, b)) {
                pool.add(b);
            }
        }
        List<Bless> out = new ArrayList<>();
        while (out.size() < n && !pool.isEmpty()) {
            double sum = 0;
            for (Bless b : pool) {
                sum += weight(m, b);
            }
            double at = RND.nextDouble() * sum;
            Bless hit = pool.getLast();
            for (Bless b : pool) {
                at -= weight(m, b);
                if (at <= 0) {
                    hit = b;
                    break;
                }
            }
            pool.remove(hit);
            out.add(hit);
        }
        return out;
    }

    private static double weight(Member m, Bless b) {
        return b.fusion() ? 3 : 1 + 0.25 * Math.min(6, m.points(b.school));
    }

    /** good：额外的珍品几率。全满了就给塔币和回血。 */
    static Choice blessing(Member m, String title, int good, boolean canReroll) {
        List<Bless> l = draw(m, m.has(Relic.SIYECAO) ? 4 : 3);
        if (l.isEmpty()) {
            m.heal(m.maxHealth());
            m.earn(30);
            m.say("祝福已经全满，生命回满，塔币 +30");
            return null;
        }
        Choice c = new Choice(title);
        for (Bless b : l) {
            boolean rare = !b.fusion() && m.level(b) + 2 <= b.max()
                    && RND.nextInt(100) < 8 + good + m.talent(Talent.ZHENCANG);
            addBless(c, m, b, rare ? 2 : 1, null, () -> true);
        }
        if (canReroll) {
            c.reroll = () -> blessing(m, title, good, true);
        }
        return c;
    }

    private static void addBless(Choice c, Member m, Bless b, int levels, String price, Supplier<Boolean> pay) {
        int now = m.level(b);
        List<String> lore = new ArrayList<>();
        lore.add(b.schoolText());
        lore.add("");
        if (now > 0) {
            lore.add("&f现在 " + now + " 级：" + b.describe(now));
        }
        lore.add(b.fusion() ? b.describe(1) : "&f选了变 &a" + (now + levels) + " 级&f：" + b.describe(now + levels));
        if (!b.fusion()) {
            int p = m.points(b.school);
            lore.add("");
            lore.add(b.school.title + "&f派现在 " + p + " 级 &7（" + School.NEED_1 + " 级、" + School.NEED_2 + " 级触发共鸣）");
            if (p < School.NEED_1) {
                lore.add("&8共鸣 I：" + b.school.one);
            } else if (p < School.NEED_2) {
                lore.add("&8共鸣 II：" + b.school.two);
            }
        }
        lore.add("");
        lore.add(price == null ? "&e点击选择" : price);
        c.add(b.icon, now + levels, (levels > 1 ? "&6&l珍品 " : "") + b.title, lore, levels > 1 || b.fusion(), () -> {
            if (!pay.get()) {
                return false;
            }
            m.gain(b, levels);
            return true;
        });
    }

    // ---------- 遗物 ----------

    private static List<Relic> relics(Member m, int n) {
        List<Relic> l = new ArrayList<>();
        for (Relic r : Relic.values()) {
            if (!m.has(r) && (r.cost == 0 || m.unlocked.contains(r))) {
                l.add(r);
            }
        }
        java.util.Collections.shuffle(l, RND);
        return l.subList(0, Math.min(n, l.size()));
    }

    static Choice relic(Member m, String title, int n) {
        List<Relic> l = relics(m, n);
        if (l.isEmpty()) {
            m.earn(80);
            m.say("遗物都拿齐了，换成 80 塔币");
            return null;
        }
        Choice c = new Choice(title);
        for (Relic r : l) {
            c.add(r.icon, 1, r.title, List.of("&7" + r.desc, "", "&e点击选择"), true, () -> {
                m.gain(r);
                return true;
            });
        }
        return c;
    }

    // ---------- 宝箱、商店、营地 ----------

    private static Choice chest(Member m) {
        Choice c = new Choice("&e宝箱 · 三样选一样");
        List<Relic> l = relics(m, 1);
        if (!l.isEmpty()) {
            Relic r = l.getFirst();
            c.add(r.icon, 1, r.title, List.of("&7" + r.desc, "", "&e点击拿走"), true, () -> {
                m.gain(r);
                return true;
            });
        }
        c.add(Material.GOLD_NUGGET, 1, "&e一袋塔币", List.of("&f塔币 +100", "", "&e点击拿走"), false, () -> {
            m.earn(100);
            m.say("塔币 &e" + m.coins);
            return true;
        });
        c.add(Material.ENCHANTED_BOOK, 1, "&d珍品卷轴", List.of("&f从三个珍品祝福里选一个", "", "&e点击拿走"), true, () -> {
            m.queue.addFirst(() -> blessing(m, "&d珍品卷轴 · 选一个祝福", 100, false));
            return true;
        });
        return c;
    }

    private static boolean pay(Member m, int price) {
        if (m.coins < price) {
            m.say("&c塔币不够，要 " + price + "，你有 " + m.coins);
            m.player.playSound(m.player, Sound.ENTITY_VILLAGER_NO, 0.7f, 1f);
            return false;
        }
        m.coins -= price;
        m.player.playSound(m.player, Sound.ENTITY_VILLAGER_YES, 0.7f, 1f);
        return true;
    }

    /** 商店里的东西买了不关界面，变成已售出。 */
    private static void sell(Choice c, Member m, Material icon, int amount, String name, List<String> text, int price, Runnable buy) {
        int at = c.options.size();
        List<String> lore = new ArrayList<>(text);
        lore.add("");
        lore.add("&f价钱：&e" + price + " 塔币 &7（你有 " + m.coins + "）");
        c.add(icon, amount, name, lore, false, () -> {
            if (pay(m, price)) {
                buy.run();
                c.options.set(at, new Choice.Option(Material.GRAY_DYE, 1, "&8已售出", List.of(), false, null));
            }
            return false;
        });
    }

    private static Choice shop(Member m) {
        double off = m.has(Relic.HUIZHANG) ? 0.7 : 1;
        int extra = m.run.floor() / 10 * 10;
        Choice c = new Choice("&a商人 · 塔币只在这一局有用");
        for (Bless b : draw(m, 3)) {
            boolean rare = !b.fusion() && m.level(b) + 2 <= b.max() && RND.nextInt(100) < 25;
            int lv = rare ? 2 : 1;
            int now = m.level(b);
            sell(c, m, b.icon, now + lv, (rare ? "&6&l珍品 " : "") + b.title, List.of(b.schoolText(), "",
                    b.fusion() ? b.describe(1) : "&f买了变 &a" + (now + lv) + " 级&f：" + b.describe(Math.min(b.max(), now + lv))),
                    (int) (((rare || b.fusion() ? 85 : 50) + extra) * off), () -> m.gain(b, lv));
        }
        for (Relic r : relics(m, 1)) {
            sell(c, m, r.icon, 1, r.title, List.of("&7" + r.desc), (int) ((110 + extra) * off), () -> m.gain(r));
        }
        sell(c, m, Material.GLISTERING_MELON_SLICE, 1, "&c治疗", List.of("&f回复一半生命"), (int) (30 * off),
                () -> m.heal(m.maxHealth() * 0.5));
        sell(c, m, Material.QUARTZ, 1, "&f重抽券", List.of("&f选祝福时能换一批，用一次"), (int) (20 * off), () -> m.rerolls++);
        c.fallback = c.options.size();
        c.add(Material.OAK_DOOR, 1, "&a&l离开商店", List.of("&f继续往上爬"), false, () -> true);
        return c;
    }

    private static Choice camp(Member m) {
        Choice c = new Choice("&6营地 · 选一件事做");
        c.fallback = 0;
        c.add(Material.RED_BED, 1, "&c休息", List.of("&f回复 60% 生命", "", "&e点击选择"), false, () -> {
            m.heal(m.maxHealth() * 0.6);
            m.say("&a睡了一会儿，生命回复了");
            return true;
        });
        c.add(Material.SMITHING_TABLE, 1, "&d淬炼", List.of("&f挑一个已有的祝福升一级", "", "&e点击选择"), false, () -> {
            Choice up = temper(m);
            if (up == null) {
                m.say("&c现在没有能升级的祝福");
                return false;
            }
            m.queue.addFirst(() -> up);
            return true;
        });
        c.add(Material.QUARTZ, 1, "&f冥想", List.of("&f重抽次数 +1，塔币 +40", "", "&e点击选择"), false, () -> {
            m.rerolls++;
            m.earn(40);
            m.say("重抽次数 " + m.rerolls + "，塔币 &e" + m.coins);
            return true;
        });
        return c;
    }

    private static Choice temper(Member m) {
        Choice c = new Choice("&d淬炼 · 挑一个祝福升级");
        for (Bless b : new ArrayList<>(m.blessings().keySet())) {
            if (m.level(b) < b.max() && c.options.size() < 18) {
                addBless(c, m, b, 1, null, () -> true);
            }
        }
        return c.options.isEmpty() ? null : c;
    }

    // ---------- 奇遇 ----------

    private static Choice event(Run run, Member m, int which) {
        Choice c;
        switch (which) {
            case 0 -> {
                c = new Choice("&4血之祭坛");
                c.add(Material.REDSTONE_BLOCK, 1, "&4献血", List.of("&f失去现在一半的生命", "&f换来一件遗物", "", "&e点击献血"), true, () -> {
                    m.player.setHealth(Math.max(1, m.player.getHealth() / 2));
                    m.queue.addFirst(() -> relic(m, "&4祭坛的回礼 · 选一件遗物", 2));
                    return true;
                });
            }
            case 1 -> {
                c = new Choice("&e赌徒的骰子");
                c.add(Material.GOLD_INGOT, 1, "&e押 50 塔币", List.of("&f一半机会变成 130", "&f一半机会全没了", "", "&e点击下注"), true, () -> {
                    if (!pay(m, 50)) {
                        return false;
                    }
                    boolean win = RND.nextBoolean();
                    if (win) {
                        m.coins += 130;
                    }
                    m.say(win ? "&a赢了！&f塔币 &e" + m.coins : "&c输了……&f塔币 &e" + m.coins);
                    return true;
                });
            }
            case 2 -> {
                c = new Choice("&5遗忘之书");
                c.add(Material.WRITTEN_BOOK, 1, "&5翻开它", List.of("&f随机一个祝福掉 1 级", "&f然后选两个珍品祝福", "", "&e点击翻开"), true, () -> {
                    List<Bless> l = new ArrayList<>(m.blessings().keySet());
                    if (l.isEmpty()) {
                        m.say("&c你还没有祝福可以忘");
                        return false;
                    }
                    Bless b = l.get(RND.nextInt(l.size()));
                    m.lose(b);
                    m.say("你忘记了一部分 " + b.title);
                    for (int i = 0; i < 2; i++) {
                        m.queue.addFirst(() -> blessing(m, "&5遗忘之书 · 选一个珍品祝福", 100, false));
                    }
                    return true;
                });
            }
            case 3 -> {
                c = new Choice("&a受伤的旅人");
                c.add(Material.GLISTERING_MELON_SLICE, 1, "&a分他 40 塔币", List.of("&f他会治好你全部的伤", "&f还送你一次重抽", "", "&e点击帮忙"), true, () -> {
                    if (!pay(m, 40)) {
                        return false;
                    }
                    m.heal(m.maxHealth());
                    m.rerolls++;
                    m.say("&a旅人包扎好了你的伤口，生命回满，重抽次数 +1");
                    return true;
                });
            }
            case 4 -> {
                c = new Choice("&c诅咒宝箱");
                c.add(Material.TRAPPED_CHEST, 1, "&c打开它", List.of("&f拿一件遗物", "&c下一场战斗怪的攻击 +30%", "", "&e点击打开"), true, () -> {
                    run.curse(1.3);
                    run.sayAll("&c" + m.player.getName() + " 打开了诅咒宝箱，下一场怪更疼");
                    m.queue.addFirst(() -> relic(m, "&c诅咒宝箱 · 选一件遗物", 3));
                    return true;
                });
            }
            default -> {
                c = new Choice("&b古老的泉水");
                c.add(Material.POTION, 1, "&b喝一口", List.of("&f七成机会生命回满", "&c三成机会失去三成生命", "", "&e点击喝下"), true, () -> {
                    boolean ok = RND.nextInt(100) < 70;
                    if (ok) {
                        m.heal(m.maxHealth());
                    } else {
                        m.player.setHealth(Math.max(1, m.player.getHealth() - m.maxHealth() * 0.3));
                    }
                    m.say(ok ? "&a泉水很甜，生命回满" : "&c水里有毒！");
                    return true;
                });
            }
        }
        c.fallback = c.options.size();
        c.add(Material.OAK_DOOR, 1, "&7走开", List.of("&f捡到地上的 15 塔币，继续往上爬"), false, () -> {
            m.earn(15);
            return true;
        });
        return c;
    }
}
