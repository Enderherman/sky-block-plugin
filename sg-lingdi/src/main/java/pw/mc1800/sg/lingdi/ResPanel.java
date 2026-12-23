package pw.mc1800.sg.lingdi;

import com.bekvon.bukkit.residence.Residence;
import com.bekvon.bukkit.residence.containers.ResidencePlayer;
import com.bekvon.bukkit.residence.protection.ClaimedResidence;
import com.bekvon.bukkit.residence.protection.CuboidArea;
import com.bekvon.bukkit.residence.protection.FlagPermissions.FlagState;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.entity.Player;

/** 领地面板：列表 → 单块 → 成员 / 外人能做什么 / 环境。改动走 Residence 自己的接口，权限和扣钱规则不变。 */
final class ResPanel {

    /** 开关项。def 是没单独设过时的实际效果。 */
    private record Opt(String flag, Material icon, String name, String desc, boolean def) {
    }

    private static final List<Opt> GUEST = List.of(
            new Opt("move", Material.LEATHER_BOOTS, "走进来", "外人能不能走进这块领地", true),
            new Opt("tp", Material.ENDER_PEARL, "传送进来", "外人能不能传送到这块领地", true),
            new Opt("use", Material.OAK_DOOR, "开门按按钮", "门、按钮、拉杆、压力板这些", false),
            new Opt("container", Material.CHEST, "开箱子", "箱子、熔炉、漏斗这些，开了外人能拿走东西", false),
            new Opt("build", Material.BRICKS, "放置和破坏", "开了外人能拆你的建筑，小心", false),
            new Opt("trade", Material.EMERALD, "和村民交易", "外人能不能跟你的村民换东西", true),
            new Opt("harvest", Material.WHEAT, "收庄稼", "外人能不能收你的作物", false),
            new Opt("animalkilling", Material.PORKCHOP, "打动物", "外人能不能杀你的动物", false),
            new Opt("mobkilling", Material.IRON_SWORD, "打怪物", "外人能不能打这里的怪", true),
            new Opt("shear", Material.SHEARS, "剪羊毛", "外人能不能剪你的羊", false),
            new Opt("leash", Material.LEAD, "用拴绳", "关掉可以防止动物被牵走", false),
            new Opt("riding", Material.SADDLE, "骑乘", "外人能不能骑你的马", false),
            new Opt("itempickup", Material.HOPPER, "捡东西", "外人能不能捡地上的掉落物", true),
            new Opt("vehicledestroy", Material.MINECART, "拆船和矿车", "外人能不能打掉你的船、矿车", false));

    private static final List<Opt> ENV = List.of(
            new Opt("nmonsters", Material.ZOMBIE_HEAD, "自然刷怪", "晚上和暗处会不会自己刷怪物", true),
            new Opt("nanimals", Material.COW_SPAWN_EGG, "自然刷动物", "会不会自己刷动物", true),
            new Opt("smonsters", Material.SPAWNER, "刷怪笼出怪", "刷怪笼、刷怪蛋能不能出怪物", true),
            new Opt("mobgriefing", Material.ENDERMAN_SPAWN_EGG, "怪物搞破坏", "末影人搬方块这些", true),
            new Opt("creeper", Material.CREEPER_HEAD, "苦力怕炸方块", "苦力怕爆炸会不会炸坏方块", false),
            new Opt("phantomspawn", Material.PHANTOM_MEMBRANE, "刷幻翼", "好几天不睡觉时会不会来幻翼", true),
            new Opt("trample", Material.FARMLAND, "踩坏耕地", "跳到耕地上会不会踩坏", true),
            new Opt("decay", Material.OAK_LEAVES, "树叶掉落", "砍树后树叶会不会自己消失", true),
            new Opt("iceform", Material.ICE, "水结冰", "冷的地方水会不会结冰", true),
            new Opt("icemelt", Material.PACKED_ICE, "冰融化", "冰会不会被光照化", true),
            new Opt("grow", Material.BONE_MEAL, "植物生长", "庄稼、树苗会不会长", true),
            new Opt("spread", Material.VINE, "草和藤蔓蔓延", "草方块、藤蔓、蘑菇会不会蔓延", true),
            new Opt("firespread", Material.FLINT_AND_STEEL, "火会蔓延", "火会不会烧到旁边", false),
            new Opt("title", Material.OAK_SIGN, "进出提示", "进出领地时要不要显示提示文字", true));

    private ResPanel() {
    }

    // ---------------------------------------------------------------- 数据

    private static List<ClaimedResidence> all() {
        List<ClaimedResidence> out = new ArrayList<>();
        for (ClaimedResidence r : Residence.getInstance().getResidenceManager().getResidences().values()) {
            if (r != null && r.getParent() == null) {
                out.add(r);
            }
        }
        out.sort(Comparator.comparing(ClaimedResidence::getResidenceName, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    private static List<ClaimedResidence> mine(Player p) {
        return all().stream().filter(r -> r.isOwner(p.getUniqueId())).toList();
    }

    static ClaimedResidence mine(Player p, String name) {
        ClaimedResidence r = Residence.getInstance().getResidenceManager().getByName(name);
        return r != null && r.isOwner(p.getUniqueId()) ? r : null;
    }

    static ClaimedResidence here(Player p) {
        ClaimedResidence r = Residence.getInstance().getResidenceManager().getByLoc(p.getLocation());
        return r == null ? null : r.getTopParent();
    }

    /** 点按钮时领地可能已经删了、转走了，每次都重新确认。 */
    private static void with(Player p, String name, Consumer<ClaimedResidence> act) {
        ClaimedResidence r = mine(p, name);
        if (r == null) {
            Panel.say(p, "&c这块领地已经不是你的了");
            list(p);
        } else {
            act.accept(r);
        }
    }

    private static boolean isOn(ClaimedResidence r, Opt o) {
        Boolean v = r.getPermissions().getFlags().get(o.flag);
        return v == null ? o.def : v;
    }

    private static boolean set(Player p, ClaimedResidence r, String flag, boolean v) {
        return r.getPermissions().setFlag(p, flag, v ? FlagState.TRUE : FlagState.FALSE, false, false);
    }

    private static String worldName(String w) {
        return w == null ? "?" : w.endsWith("_nether") ? "领地下界" : w.endsWith("_the_end") ? "领地末地" : w.equals("lingdi") ? "领地世界" : w;
    }

    private static Material icon(String w) {
        return w == null ? Material.GRASS_BLOCK : w.endsWith("_nether") ? Material.CRIMSON_NYLIUM : w.endsWith("_the_end") ? Material.END_STONE : Material.GRASS_BLOCK;
    }

    private static List<String> facts(ClaimedResidence r) {
        List<String> l = new ArrayList<>();
        l.add("&7世界：&f" + worldName(r.getWorldName()));
        CuboidArea a = r.getMainArea();
        if (a != null) {
            Location lo = a.getLowLocation();
            Location hi = a.getHighLocation();
            l.add("&7大小：&f" + a.getXSize() + " × " + a.getZSize() + "，高 " + a.getYSize());
            l.add("&7位置：&f" + lo.getBlockX() + ", " + lo.getBlockZ() + " 到 " + hi.getBlockX() + ", " + hi.getBlockZ());
        }
        l.add("&7成员：&f" + r.getTrustedPlayers().size() + " 人   &7现在里面有：&f" + r.getPlayersInResidence().size() + " 人");
        return l;
    }

    private static List<String> plus(List<String> a, String... b) {
        List<String> l = new ArrayList<>(a);
        l.addAll(List.of(b));
        return l;
    }

    // ---------------------------------------------------------------- 列表

    static void list(Player p) {
        List<ClaimedResidence> mine = mine(p);
        int max = Residence.getInstance().getPlayerManager().getResidencePlayer(p).getMaxRes();
        Panel g = new Panel(5, "&2领地管理");
        g.put(4, Material.FILLED_MAP, "&6&l我的领地 " + mine.size() + " / " + max, List.of("上面一排是你自己的领地，点一块去管理", "下面一排是别人信任你的领地，点了传过去"), null);
        int i = 0;
        for (ClaimedResidence r : mine) {
            if (i >= 7) {
                break;
            }
            String n = r.getResidenceName();
            g.put(10 + i++, icon(r.getWorldName()), "&a&l" + n, plus(facts(r), "", "&e▶ 点击管理"), q -> with(q, n, x -> one(q, x)));
        }
        if (mine.size() < max && i < 7) {
            g.put(10 + i, Material.WOODEN_HOE, "&e&l圈一块新领地", List.of("&61.&f 去领地世界，找块喜欢的地方", "&62.&f 拿木锄 &a左键&f 点一个角，&a右键&f 点对角",
                    "&63.&f 输入 &e/res create 名字", "&7点错了直接重新点；潜行点一下清空选区", "", "&7每格 3 金币，最小 10×10，最大 200×200", "", "&e▶ 点击去领地世界"), ResPanel::toWorld);
        }
        i = 0;
        for (ClaimedResidence r : all()) {
            if (i >= 7) {
                break;
            }
            if (!r.isOwner(p.getUniqueId()) && r.isTrusted(p.getUniqueId())) {
                String n = r.getResidenceName();
                g.put(19 + i++, Material.LIGHT_BLUE_WOOL, "&b&l" + n, plus(facts(r), "&7主人：&f" + r.getOwner(), "", "&e▶ 点击传过去"), q -> run(q, "res tp " + n));
            }
        }
        if (i == 0) {
            g.put(19, Material.LIGHT_GRAY_DYE, "&7还没有人信任你", List.of("别人把你加成成员后，", "他的领地会出现在这一排"), null);
        }
        ClaimedResidence in = here(p);
        List<String> where = in == null ? List.of("你现在没站在领地里") : plus(facts(in), "&7主人：&f" + in.getOwner(), "", "&e▶ 点击看详细信息");
        g.put(29, Material.COMPASS, "&f&l脚下是谁的领地" + (in == null ? "" : "：" + in.getResidenceName()), where, in == null ? null : q -> run(q, "res info " + in.getResidenceName()));
        g.put(31, Material.GRASS_BLOCK, "&a&l去领地世界", List.of("在野外圈地盖房子的世界"), ResPanel::toWorld);
        g.put(32, Material.BARRIER, "&c&l清空木锄选区", List.of("圈错了、不想要这个范围了，点一下清掉", "也可以拿木锄潜行点一下"), q -> {
            q.closeInventory();
            Reselect.clear(q);
        });
        g.put(33, Material.FEATHER, "&b&l飞行开关", List.of("在自己的、或被信任的领地里可以飞", "也可以输入 &e/fly"), q -> {
            q.closeInventory();
            LingdiPlugin.flight().toggle(q);
        });
        g.open(p, null);
    }

    private static void toWorld(Player p) {
        p.closeInventory();
        World w = Bukkit.getWorld("lingdi");
        if (w != null) {
            p.teleportAsync(w.getSpawnLocation().add(0.5, 0, 0.5));
        }
    }

    private static void run(Player p, String cmd) {
        p.closeInventory();
        p.performCommand(cmd);
    }

    // ---------------------------------------------------------------- 单块

    static void one(Player p, ClaimedResidence r) {
        String n = r.getResidenceName();
        Panel g = new Panel(5, "&2领地：" + n);
        g.put(4, icon(r.getWorldName()), "&a&l" + n, facts(r), null);
        g.put(10, Material.ENDER_PEARL, "&b&l传送过去", List.of("传到这块领地的传送点"), q -> run(q, "res tp " + n));
        g.put(11, Material.RED_BED, "&b&l把传送点设在脚下", List.of("要先站在这块领地里", "公告栏的领地店也用这个点"), q -> with(q, n, x -> {
            ClaimedResidence in = here(q);
            if (in == null || !in.getResidenceName().equals(n)) {
                Panel.say(q, "&c先站到「" + n + "」里面，再设传送点");
            } else {
                run(q, "res tpset");
            }
        }));
        g.put(12, Material.SPYGLASS, "&b&l显示边界", List.of("用发光线标出这块领地的范围", "要在领地附近才看得到"), q -> run(q, "res show " + n));
        g.put(13, Material.PLAYER_HEAD, "&6&l成员 " + r.getTrustedPlayers().size() + " 人", List.of("成员可以盖房子、开箱子、用门", "&e▶ 点击加人、减人"), q -> with(q, n, x -> members(q, x)));
        g.put(14, Material.OAK_DOOR, "&6&l外人能做什么", List.of("进来、传送、开门、开箱子……", "&e▶ 点击一项一项开关"), q -> with(q, n, x -> flags(q, x, true)));
        g.put(15, Material.OAK_SAPLING, "&6&l环境设置", List.of("刷怪、踩耕地、树叶掉落、天气……", "&e▶ 点击一项一项开关"), q -> with(q, n, x -> flags(q, x, false)));
        g.put(16, Material.LEATHER_BOOTS, "&6&l请人离开", List.of("把站在里面的外人送出去", "想一直不让他进来，去「外人能做什么」关掉「走进来」"), q -> with(q, n, x -> guests(q, x)));
        g.put(20, Material.NAME_TAG, "&f&l改名", List.of("现在叫：&a" + n), q -> Panel.ask(q, "请在聊天栏打新名字（中文、字母、数字都行）", s -> with(q, n, x -> {
            q.performCommand("res rename " + n + " " + s.replace(' ', '_'));
            ClaimedResidence y = mine(q, s.replace(' ', '_'));
            one(q, y != null ? y : x);
        }), q2 -> with(q2, n, x -> one(q2, x))));
        g.put(21, Material.OAK_SIGN, "&f&l进来时的提示", message(r.getEnterMessage()), q -> askMessage(q, n, true));
        g.put(22, Material.OAK_HANGING_SIGN, "&f&l离开时的提示", message(r.getLeaveMessage()), q -> askMessage(q, n, false));
        g.put(23, Material.COMPARATOR, "&f&l全部权限", List.of("Residence 自带的完整权限表，项目很多", "常用的在「外人能做什么」和「环境设置」里都有"), q -> run(q, "res set " + n));
        // 转让默认关着（residence.command.give），免得绕开对方的领地数量上限
        if (p.hasPermission("residence.command.give")) {
            g.put(24, Material.BUNDLE, "&f&l送给别人", List.of("把整块领地转给另一个人", "转走后你就不能管了"), q -> Panel.pick(q, "&2把「" + n + "」送给谁", Set.of(q.getUniqueId()), (q2, o) ->
                    Panel.confirm(q2, "&4送出领地", List.of("把 &a" + n + " &f送给 &a" + o.getName(), "&c送出后要不回来，除非他再送给你"), q3 -> with(q3, n, x -> {
                        q3.closeInventory();
                        Residence.getInstance().getResidenceManager().giveResidence(q3, o.getName(), n, false);
                    }), q3 -> with(q3, n, x -> one(q3, x))), q2 -> with(q2, n, x -> one(q2, x))));
        }
        g.put(34, Material.TNT, "&c&l删除领地", List.of("退回一半的钱", "&c建筑会留在原地，但谁都能拆"), q -> Panel.confirm(q, "&4删除领地", List.of("删除 &a" + n, "退回一半的钱", "&c建筑会留在原地，但不再受保护"),
                q2 -> with(q2, n, x -> {
                    Residence.getInstance().getResidenceManager().removeResidence(q2, x, false);
                    list(q2);
                }), q2 -> with(q2, n, x -> one(q2, x))));
        g.open(p, ResPanel::list);
    }

    private static List<String> message(String now) {
        return List.of("&7现在：&f" + (now == null || now.isBlank() ? "没有" : now), "", "&7%residence 会换成领地名，%owner 换成主人，%player 换成来的人", "&e▶ 点击修改");
    }

    private static void askMessage(Player p, String n, boolean enter) {
        Panel.ask(p, "请在聊天栏打" + (enter ? "进来" : "离开") + "时的提示（打「无」就是不显示）", s -> with(p, n, r -> {
            if (s.length() > 60) {
                Panel.say(p, "&c太长了，最多 60 个字");
            } else {
                r.setEnterLeaveMessage(p, s.equals("无") ? null : s, enter, false);
            }
            one(p, r);
        }), q -> with(q, n, r -> one(q, r)));
    }

    // ---------------------------------------------------------------- 成员

    private static void members(Player p, ClaimedResidence r) {
        String n = r.getResidenceName();
        Panel g = new Panel(6, "&2成员：" + n);
        Set<UUID> have = new HashSet<>(Set.of(p.getUniqueId()));
        g.put(4, Material.BOOK, "&6&l成员能做什么", List.of("盖房子、拆方块、开箱子、用门、传送进来", "&c只加信得过的人"), null);
        int i = 0;
        for (ResidencePlayer t : r.getTrustedPlayers()) {
            have.add(t.getUniqueId());
            if (i >= 27) {
                continue;
            }
            OfflinePlayer o = Bukkit.getOfflinePlayer(t.getUniqueId());
            String name = t.getName();
            g.head(10 + i / 7 * 9 + i % 7, o, "&a" + name, List.of(o.isOnline() ? "&a在线" : "&7不在线", "", "&e▶ 点击移除"), (q, c) ->
                    Panel.confirm(q, "&4移除成员", List.of("把 &a" + name + " &f从 &a" + n + " &f移除"), q2 -> with(q2, n, x -> {
                        x.getPermissions().removeAllPlayerFlags(q2, t.getUniqueId(), false);
                        Panel.say(q2, "已移除 &a" + name);
                        members(q2, x);
                    }), q2 -> with(q2, n, x -> members(q2, x))));
            i++;
        }
        g.put(49, Material.LIME_DYE, "&a&l加成员", List.of("从在线玩家里选，或者打名字"), q -> Panel.pick(q, "&2加谁做成员", have, (q2, o) -> with(q2, n, x -> {
            if (x.getPermissions().setFlagGroupOnPlayer(Bukkit.getConsoleSender(), o.getUniqueId(), "trusted", "true", true)) {
                Panel.say(q2, "&a" + o.getName() + " &f现在是「" + n + "」的成员了");
                if (o.getPlayer() != null) {
                    Panel.say(o.getPlayer(), "&a" + q2.getName() + " &f把你加成领地「&a" + n + "&f」的成员，输入 &e/ldgl &f可以传过去");
                }
            }
            members(q2, x);
        }), q2 -> with(q2, n, x -> members(q2, x))));
        g.open(p, q -> with(q, n, x -> one(q, x)));
    }

    /** 站在领地里的外人，点一下送出去。 */
    private static void guests(Player p, ClaimedResidence r) {
        String n = r.getResidenceName();
        Panel g = new Panel(3, "&2现在在里面的外人");
        int i = 0;
        for (Player o : r.getPlayersInResidence()) {
            if (i >= 7 || r.isOwner(o.getUniqueId()) || r.isTrusted(o) || !p.canSee(o)) {
                continue;
            }
            g.head(10 + i++, o, "&e" + o.getName(), List.of("&e▶ 点击送他出去"), (q, c) -> with(q, n, x -> {
                ClaimedResidence in = here(o);
                if (o.isOnline() && in != null && in.getResidenceName().equals(n) && !o.hasPermission("sglingdi.admin")) {
                    x.kickFromResidence(o);
                    Panel.say(q, "已把 &e" + o.getName() + " &f送出去");
                }
                LingdiPlugin.later(q, 15, () -> with(q, n, y -> guests(q, y)));
            }));
        }
        if (i == 0) {
            g.put(13, Material.LIGHT_GRAY_DYE, "&7里面没有外人", List.of(), null);
        }
        g.open(p, q -> with(q, n, x -> one(q, x)));
    }

    // ---------------------------------------------------------------- 开关

    private static void flags(Player p, ClaimedResidence r, boolean guest) {
        String n = r.getResidenceName();
        List<Opt> opts = guest ? GUEST : ENV;
        Panel g = new Panel(6, guest ? "&2外人能做什么：" + n : "&2环境设置：" + n);
        for (int i = 0; i < opts.size(); i++) {
            Opt o = opts.get(i);
            int slot = 10 + i / 7 * 18 + i % 7;
            boolean on = isOn(r, o);
            g.toggle(slot, o.icon, o.name, o.desc, on, guest ? "允许" : "开", guest ? "不允许" : "关", q -> with(q, n, x -> {
                if (!set(q, x, o.flag, !on)) {
                    Panel.say(q, "&c「" + o.name + "」没改成功");
                }
                flags(q, x, guest);
            }));
        }
        if (guest) {
            g.put(2, Material.IRON_DOOR, "&c&l一键：谢绝参观", List.of("外人进不来，也传不进来，什么都不能动"), q -> with(q, n, x -> preset(q, x, Set.of())));
            g.put(4, Material.OAK_DOOR, "&e&l一键：可以参观", List.of("外人能进来看、开门，", "不能开箱子、不能动建筑"), q -> with(q, n, x -> preset(q, x, Set.of("move", "tp", "use", "mobkilling"))));
            g.put(6, Material.EMERALD, "&a&l一键：开店模式", List.of("外人能进来、开门、和村民交易，", "不能开箱子、不能动建筑"), q -> with(q, n, x -> preset(q, x, Set.of("move", "tp", "use", "trade", "mobkilling"))));
        } else {
            sky(g, p, r, 2, "时间", "day", Material.CLOCK, "一直白天", "night", "一直夜晚");
            sky(g, p, r, 6, "天气", "sun", Material.SUNFLOWER, "一直晴天", "rain", "一直下雨");
        }
        g.open(p, q -> with(q, n, x -> one(q, x)));
    }

    private static void preset(Player p, ClaimedResidence r, Set<String> allow) {
        int bad = 0;
        for (Opt o : GUEST) {
            if (!o.flag.equals("itempickup") && !set(p, r, o.flag, allow.contains(o.flag))) {
                bad++;
            }
        }
        Panel.say(p, bad == 0 ? "&a已经设好了" : "&e有 " + bad + " 项没改成功");
        flags(p, r, true);
    }

    /** 时间、天气：正常 → 第一种 → 第二种 → 正常，点一下换一种。 */
    private static void sky(Panel g, Player p, ClaimedResidence r, int slot, String what, String a, Material icon, String an, String b, String bn) {
        var f = r.getPermissions().getFlags();
        int now = Boolean.TRUE.equals(f.get(a)) ? 1 : Boolean.TRUE.equals(f.get(b)) ? 2 : 0;
        String[] names = {"跟着世界走", an, bn};
        List<String> l = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            l.add((i == now ? "&a▶ " : "&7   ") + names[i]);
        }
        l.add("");
        l.add("&e点一下换下一种，只影响在领地里看到的样子");
        String n = r.getResidenceName();
        g.put(slot, icon, "&6&l" + what + "：" + names[now], l, q -> with(q, n, x -> {
            int next = (now + 1) % 3;
            x.getPermissions().setFlag(q, a, next == 1 ? FlagState.TRUE : FlagState.NEITHER, false, false);
            x.getPermissions().setFlag(q, b, next == 2 ? FlagState.TRUE : FlagState.NEITHER, false, false);
            flags(q, x, false);
        }));
    }
}
