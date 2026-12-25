package pw.mc1800.sg.lingdi;

import com.plotsquared.core.PlotSquared;
import com.plotsquared.core.configuration.Settings;
import com.plotsquared.core.database.DBFunc;
import com.plotsquared.core.location.Direction;
import com.plotsquared.core.player.PlotPlayer;
import com.plotsquared.core.plot.Plot;
import com.plotsquared.core.plot.PlotArea;
import com.plotsquared.core.plot.flag.FlagParseException;
import com.plotsquared.core.plot.flag.GlobalFlagContainer;
import com.plotsquared.core.plot.flag.PlotFlag;
import com.plotsquared.core.util.PlotExpression;
import com.plotsquared.core.util.query.PlotQuery;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.entity.Player;

/** 地皮面板（PlotSquared）：列表 → 单块 → 成员 / 外人能做什么 / 环境 / 文字 / 合并。只在装了 PlotSquared 时用。 */
final class PlotPanel {

    private record Opt(String flag, Material icon, String name, String desc) {
    }

    private static final List<Opt> GUEST = List.of(
            new Opt("villager-interact", Material.EMERALD, "和村民交易", "外人能不能跟你的村民换东西"),
            new Opt("animal-interact", Material.WHEAT, "喂动物剪羊毛", "外人能不能喂、剪、牵你的动物"),
            new Opt("animal-attack", Material.PORKCHOP, "打动物", "外人能不能杀你的动物"),
            new Opt("vehicle-use", Material.MINECART, "坐船和矿车", "外人能不能坐你的船和矿车"),
            new Opt("lectern-read-book", Material.LECTERN, "看讲台上的书", "外人能不能翻讲台上的书"),
            new Opt("fishing", Material.FISHING_ROD, "钓鱼", "外人能不能在这里钓鱼"));

    private static final List<Opt> ENV = List.of(
            new Opt("crop-grow", Material.WHEAT_SEEDS, "庄稼生长", "作物、树苗会不会长"),
            new Opt("entity-change-block", Material.IRON_HOE, "村民种地", "开了村民才会收菜种菜，羊也会吃草"),
            new Opt("grass-grow", Material.GRASS_BLOCK, "草方块蔓延", "草方块会不会往泥土上长"),
            new Opt("vine-grow", Material.VINE, "藤蔓蔓延", "藤蔓会不会自己往下长"),
            new Opt("leaf-decay", Material.OAK_LEAVES, "树叶掉落", "没连着树干的树叶会不会消失"),
            new Opt("soil-dry", Material.FARMLAND, "耕地变干", "离水远的耕地会不会变回泥土"),
            new Opt("ice-form", Material.ICE, "水结冰", "冷的地方水会不会结冰"),
            new Opt("ice-melt", Material.PACKED_ICE, "冰融化", "冰会不会被光照化"),
            new Opt("snow-form", Material.SNOWBALL, "积雪", "下雪时地上会不会积雪"),
            new Opt("snow-melt", Material.SNOW_BLOCK, "雪融化", "雪会不会被光照化"),
            new Opt("copper-oxide", Material.OXIDIZED_COPPER, "铜块生锈", "铜会不会慢慢变绿"),
            new Opt("coral-dry", Material.FIRE_CORAL, "珊瑚干枯", "离开水的珊瑚会不会变灰"),
            new Opt("redstone", Material.REDSTONE, "红石", "这块地皮上的红石工不工作"),
            new Opt("titles", Material.OAK_SIGN, "进门大字", "别人走进来时屏幕中间弹不弹大字"),
            new Opt("notify-enter", Material.BELL, "有人来提醒我", "别人走进来时在聊天框告诉你"));

    /** use 权限是一份方块清单，分成「门和按钮」「箱子」两个开关。 */
    private static final List<String> DOORS = List.of("#doors", "#trapdoors", "#fence_gates", "#buttons", "#pressure_plates", "lever", "bell", "crafting_table", "ender_chest");
    private static final List<String> BOXES = List.of("chest", "trapped_chest", "barrel", "furnace", "smoker", "blast_furnace", "hopper", "dropper", "dispenser", "brewing_stand", "#shulker_boxes");

    private static final Object[][] BIOMES = {
            {"plains", "平原", Material.GRASS_BLOCK}, {"cherry_grove", "樱花树林", Material.CHERRY_LEAVES}, {"forest", "森林", Material.OAK_LEAVES},
            {"flower_forest", "繁花森林", Material.POPPY}, {"jungle", "丛林", Material.JUNGLE_LEAVES}, {"dark_forest", "黑森林", Material.DARK_OAK_LEAVES},
            {"pale_garden", "苍白之园", Material.PALE_OAK_LEAVES}, {"swamp", "沼泽", Material.LILY_PAD}, {"mangrove_swamp", "红树林沼泽", Material.MANGROVE_LEAVES},
            {"savanna", "热带草原", Material.ACACIA_LEAVES}, {"desert", "沙漠", Material.SAND}, {"badlands", "恶地", Material.RED_SAND},
            {"beach", "沙滩", Material.SANDSTONE}, {"warm_ocean", "暖水海洋", Material.FIRE_CORAL_BLOCK}, {"taiga", "针叶林", Material.SPRUCE_LEAVES},
            {"snowy_plains", "雪原", Material.SNOW_BLOCK}, {"ice_spikes", "冰刺平原", Material.PACKED_ICE}, {"meadow", "草甸", Material.CORNFLOWER},
            {"mushroom_fields", "蘑菇岛", Material.MYCELIUM}, {"nether_wastes", "下界荒地", Material.NETHERRACK}, {"the_end", "末地", Material.END_STONE}};

    private static final Object[][] MUSIC = {
            {"music_disc_cat", "Cat"}, {"music_disc_blocks", "Blocks"}, {"music_disc_chirp", "Chirp"}, {"music_disc_far", "Far"}, {"music_disc_mall", "Mall"},
            {"music_disc_mellohi", "Mellohi"}, {"music_disc_stal", "Stal"}, {"music_disc_strad", "Strad"}, {"music_disc_ward", "Ward"}, {"music_disc_wait", "Wait"},
            {"music_disc_otherside", "Otherside"}, {"music_disc_pigstep", "Pigstep"}, {"music_disc_relic", "Relic"}, {"music_disc_creator", "Creator"}};

    private PlotPanel() {
    }

    // ---------------------------------------------------------------- 数据

    private static String key(Plot p) {
        return p.getWorldName() + ";" + p.getId();
    }

    private static List<Plot> mine(Player p) {
        List<Plot> l = new ArrayList<>(PlotQuery.newQuery().ownedBy(p.getUniqueId()).whereBasePlot().asList());
        l.sort(Comparator.comparingLong(Plot::getTimestamp));
        return l;
    }

    private static Plot here(Player p) {
        Location l = p.getLocation();
        Plot plot = com.plotsquared.core.location.Location.at(l.getWorld().getName(), l.getBlockX(), l.getBlockY(), l.getBlockZ()).getPlot();
        return plot == null ? null : plot.getBasePlot(false);
    }

    private static void with(Player p, String key, Consumer<Plot> act) {
        for (Plot x : mine(p)) {
            if (key(x).equals(key)) {
                act.accept(x);
                return;
            }
        }
        Panel.say(p, "&c这块地皮已经不是你的了");
        list(p);
    }

    /** 有的操作要站在地皮上才能做：不在就先传过去，让人再点一次。 */
    private static void inside(Player p, String key, Consumer<Plot> act) {
        with(p, key, x -> {
            Plot in = here(p);
            if (in != null && key(in).equals(key)) {
                act.accept(x);
                return;
            }
            p.closeInventory();
            Panel.say(p, "&e这一步要站在地皮上做，先带你过去，到了再点一次");
            // 默认的传送点在门口的路上，不算在地皮里，所以这里送到地皮中间
            x.getCenter(c -> {
                World w = Bukkit.getWorld(c.getWorldName());
                if (w != null && p.isOnline()) {
                    p.teleportAsync(new Location(w, c.getX() + 0.5, Math.max(c.getY(), w.getHighestBlockYAt(c.getX(), c.getZ())) + 1, c.getZ() + 0.5));
                }
            });
        });
    }

    private static void home(Player p, Plot x) {
        x.teleportPlayer(PlotPlayer.from(p), ok -> {
        });
    }

    private static String nameOf(UUID id) {
        if (DBFunc.EVERYONE.equals(id)) {
            return "所有人";
        }
        String n = id == null ? null : Bukkit.getOfflinePlayer(id).getName();
        return n == null ? "某位玩家" : n;
    }

    private static String title(Plot x) {
        return x.getAlias().isBlank() ? "地皮 " + x.getId() : x.getAlias();
    }

    private static boolean closed(Plot x) {
        return x.getDenied().contains(DBFunc.EVERYONE);
    }

    private static List<Player> guests(Plot x) {
        List<Player> l = new ArrayList<>();
        for (PlotPlayer<?> pp : x.getPlayersInPlot()) {
            Player q = Bukkit.getPlayer(pp.getUUID());
            if (q != null && !x.isOwner(q.getUniqueId()) && !x.isAdded(q.getUniqueId()) && !q.hasPermission("sglingdi.admin")) {
                l.add(q);
            }
        }
        return l;
    }

    private static List<String> facts(Plot x) {
        List<String> l = new ArrayList<>();
        int size = x.getConnectedPlots().size();
        l.add("&7编号：&f" + x.getId() + (size > 1 ? "（" + size + " 块合在一起）" : ""));
        Location h = center(x);
        l.add("&7位置：&f" + h.getBlockX() + ", " + h.getBlockZ());
        l.add("&7能建造的人：&f" + (x.getTrusted().size() + x.getMembers().size()) + "   &7现在里面有：&f" + x.getPlayersInPlot().size() + " 人");
        l.add("&7对外：" + (closed(x) ? "&c不让外人进" : "&a可以参观"));
        return l;
    }

    private static Location center(Plot x) {
        var r = x.getLargestRegion();
        return new Location(Bukkit.getWorld(x.getWorldName()), (r.getMinimumPoint().x() + r.getMaximumPoint().x()) / 2.0, 65, (r.getMinimumPoint().z() + r.getMaximumPoint().z()) / 2.0);
    }

    private static List<String> plus(List<String> a, String... b) {
        List<String> l = new ArrayList<>(a);
        l.addAll(Arrays.asList(b));
        return l;
    }

    private static void run(Player p, String cmd) {
        p.closeInventory();
        p.performCommand(cmd);
    }

    private static PlotFlag<?, ?> flag(Plot x, String name) {
        Class<?> c = GlobalFlagContainer.getInstance().getFlagClassFromString(name);
        for (PlotFlag<?, ?> f : x.getFlags()) {
            if (f.getClass().equals(c)) {
                return f;
            }
        }
        return null;
    }

    /** 实际生效的值：自己设的，没设过就是这个世界的默认。 */
    private static boolean isOn(Plot x, String name) {
        PlotFlag<?, ?> f = flag(x, name);
        if (f == null) {
            f = x.getFlagContainer().getFlagErased(GlobalFlagContainer.getInstance().getFlagClassFromString(name));
        }
        return f != null && Boolean.TRUE.equals(f.getValue());
    }

    private static boolean set(Plot x, String name, String value) {
        PlotFlag<?, ?> f = GlobalFlagContainer.getInstance().getFlagFromString(name);
        if (f == null) {
            return false;
        }
        if (value == null) {
            PlotFlag<?, ?> now = flag(x, name);
            return now == null || x.removeFlag(now);
        }
        try {
            return x.setFlag(f.parse(value));
        } catch (FlagParseException e) {
            return false;
        }
    }

    // ---------------------------------------------------------------- 列表

    static void list(Player p) {
        List<Plot> mine = mine(p);
        int count = PlotQuery.newQuery().ownedBy(p.getUniqueId()).count();
        int max = limit(p, "plots.plot");
        Panel g = new Panel(5, "&2地皮管理");
        g.put(4, Material.FILLED_MAP, "&6&l我的地皮 " + count + (max > 100 ? "" : " / " + max), List.of("上面一排是你自己的地皮，点一块去管理", "下面一排是别人让你一起建的，点了传过去"), null);
        int i = 0;
        for (Plot x : mine) {
            if (i >= 7) {
                break;
            }
            String k = key(x);
            g.put(10 + i++, Material.GRASS_BLOCK, "&a&l" + title(x), plus(facts(x), "", "&e▶ 点击管理"), q -> with(q, k, y -> one(q, y)));
        }
        if (count < max) {
            String price = new String[]{"免费", "20,000 金币", "50,000 金币", "80,000 金币"}[Math.min(count, 3)];
            g.put(10 + i++, Material.WOODEN_SHOVEL, "&e&l领一块新地皮", List.of("自动在建筑世界找一块空的给你", "这一块：&6" + price, "", "&7地皮 64×64，不上线也不会收回", "&e▶ 点击领取"), q ->
                    Panel.confirm(q, "&2领新地皮", List.of("自动领一块空地皮", "价格：&6" + price), q2 -> {
                        q2.closeInventory();
                        q2.performCommand("jianzhu");
                        LingdiPlugin.later(q2, 40, () -> q2.performCommand("plot auto"));
                    }, PlotPanel::list));
        }
        Plot in = here(p);
        if (in != null && !in.hasOwner() && count < max && i < 7) {
            g.put(10 + i, Material.GOLDEN_SHOVEL, "&e&l领脚下这块", List.of("你正站在没人领的地皮 " + in.getId() + " 上", "价格和自动领取一样", "&e▶ 点击领取"), q -> run(q, "plot claim"));
        }
        i = 0;
        for (Plot x : PlotQuery.newQuery().withMember(p.getUniqueId()).whereBasePlot().asList()) {
            if (i >= 7 || x.isOwner(p.getUniqueId()) || !x.hasOwner()) {
                continue;
            }
            g.put(19 + i++, Material.LIGHT_BLUE_WOOL, "&b&l" + title(x), plus(facts(x), "&7主人：&f" + nameOf(x.getOwnerAbs()), "", "&e▶ 点击传过去"), q -> {
                q.closeInventory();
                home(q, x);
            });
        }
        if (i == 0) {
            g.put(19, Material.LIGHT_GRAY_DYE, "&7还没有人让你一起建", List.of("别人把你加进地皮后，", "他的地皮会出现在这一排"), null);
        }
        boolean owned = in != null && in.hasOwner();
        g.put(28, Material.COMPASS, "&f&l脚下是谁的地皮" + (owned ? "：" + nameOf(in.getOwnerAbs()) : ""), owned ? plus(facts(in), "", "&e▶ 点击看详细信息") : List.of("你现在没站在别人领过的地皮上"),
                owned ? q -> run(q, "plot info") : null);
        g.put(29, Material.ENDER_EYE, "&b&l随机参观", List.of("随机去一块别人的公开地皮看看"), q -> run(q, "guangdipi"));
        g.put(30, Material.NETHER_STAR, "&e&l给脚下的地皮打分", List.of("站在别人的地皮上点"), q -> run(q, "pingxuan rate"));
        g.put(31, Material.GOLD_BLOCK, "&e&l建筑评选排行", List.of("每周日 20:00 结算，前三有奖"), q -> run(q, "pingxuan"));
        g.put(32, Material.BRICKS, "&a&l去建筑世界", List.of("不刷怪，可以免费飞"), q -> run(q, "jianzhu"));
        g.put(33, Material.FEATHER, "&b&l飞行开关", List.of("在建筑世界里用"), q -> run(q, "fly"));
        g.put(34, Material.BOOK, "&f&l全部地皮指令", List.of("在聊天框列出来"), q -> run(q, "plot help"));
        g.open(p, null);
    }

    /** 和指令用同一套数量权限，面板不会放宽上限。 */
    private static int limit(Player p, String node) {
        return PlotPlayer.from(p).hasPermissionRange(node, Settings.Limit.MAX_PLOTS);
    }

    // ---------------------------------------------------------------- 单块

    static void one(Player p, Plot x) {
        String k = key(x);
        Panel g = new Panel(5, "&2" + title(x));
        g.put(4, Material.GRASS_BLOCK, "&a&l" + title(x), facts(x), null);
        g.put(10, Material.ENDER_PEARL, "&b&l传送过去", List.of("传到这块地皮的传送点"), q -> with(q, k, y -> {
            q.closeInventory();
            home(q, y);
        }));
        g.put(11, Material.RED_BED, "&b&l把传送点设在脚下", List.of("别人来参观也落在这里"), q -> inside(q, k, y -> run(q, "plot sethome")));
        g.put(12, Material.PLAYER_HEAD, "&6&l一起建的人 " + (x.getTrusted().size() + x.getMembers().size()), List.of("加人、减人", "&e▶ 点击打开"), q -> with(q, k, y -> people(q, y, false)));
        g.put(13, Material.IRON_BARS, "&6&l黑名单 " + banned(x).size(), List.of("不让某个人进这块地皮", "&e▶ 点击打开"), q -> with(q, k, y -> people(q, y, true)));
        g.put(14, Material.OAK_DOOR, "&6&l外人能做什么", List.of("进来、开门、开箱子、交易……", "&e▶ 点击一项一项开关"), q -> with(q, k, y -> guest(q, y)));
        g.put(15, Material.OAK_SAPLING, "&6&l环境设置", List.of("时间、天气、树叶、结冰、红石……", "&e▶ 点击一项一项开关"), q -> with(q, k, y -> env(q, y)));
        g.put(16, Material.LEATHER_BOOTS, "&6&l请外人离开", List.of("现在里面有 " + guests(x).size() + " 个外人", "点一下全部送出去"), q -> with(q, k, y -> {
            int n = kick(y);
            Panel.say(q, n == 0 ? "里面没有外人" : "已送出去 " + n + " 个人");
            one(q, y);
        }));
        g.put(19, Material.NAME_TAG, "&f&l给地皮起名", List.of("现在叫：&a" + title(x), "&7不能和别人的重名"), q -> Panel.ask(q, "请在聊天栏打新名字（最多 20 个字，打「无」就是不要名字）", s -> with(q, k, y -> {
            String n = s.replace(' ', '_');
            if (s.equals("无")) {
                y.setAlias("");
            } else if (n.length() > 20 || n.contains("<") || n.matches("-?\\d+;-?\\d+") || PlotQuery.newQuery().withAlias(n).anyMatch()) {
                Panel.say(q, "&c这个名字太长、有特殊符号，或者已经有人用了");
            } else {
                y.setAlias(n);
            }
            one(q, y);
        }), q2 -> with(q2, k, y -> one(q2, y))));
        text(g, 20, k, x, "plot-title", Material.WRITABLE_BOOK, "进门大字", "别人走进来时屏幕中间的大字，没设就显示「你的名字 的地皮」", 20);
        text(g, 21, k, x, "greeting", Material.OAK_SIGN, "进来时的提示", "别人走进来时聊天框里的一句话", 60);
        text(g, 22, k, x, "farewell", Material.OAK_HANGING_SIGN, "离开时的提示", "别人走出去时聊天框里的一句话", 60);
        text(g, 23, k, x, "description", Material.BOOK, "地皮简介", "别人看地皮信息时显示的介绍", 100);
        g.put(24, Material.JUKEBOX, "&f&l背景音乐", List.of("别人走进来时放一张唱片"), q -> with(q, k, y -> music(q, y)));
        g.put(25, Material.CHERRY_SAPLING, "&f&l改群系", List.of("草和树叶的颜色、下雨还是下雪跟着变"), q -> inside(q, k, y -> biomes(q, y)));
        g.put(28, Material.SLIME_BALL, "&d&l合并地皮", List.of("把旁边自己的地皮连成一块大的，路也变成你的"), q -> inside(q, k, y -> merge(q, y)));
        int size = x.getConnectedPlots().size();
        g.put(33, Material.TNT, "&c&l清空地皮", List.of("&c恢复成刚领时的平地，建筑全没！"), q -> inside(q, k, y -> danger(q, k, "清空", "plot clear", "&c所有建筑和箱子里的东西都会没，找不回来", size > 1 ? "&c合在一起的 " + size + " 块会一起清空，并拆开成单独的地皮" : "&7地皮还是你的")));
        g.put(34, Material.LAVA_BUCKET, "&4&l放弃地皮", List.of("&c清空并放弃，不退钱！"), q -> inside(q, k, y -> danger(q, k, "放弃", "plot delete", "&c建筑全没，地皮不再是你的，不退钱", size > 1 ? "&c合在一起的 " + size + " 块会一起放弃" : "&7以后再领要重新付钱")));
        g.open(p, PlotPanel::list);
    }

    private static void danger(Player p, String k, String what, String cmd, String... warn) {
        Panel.confirm(p, "&4" + what + "地皮", Arrays.asList(warn), q -> inside(q, k, y -> {
            q.closeInventory();
            q.performCommand(cmd);
            LingdiPlugin.later(q, 2, () -> q.performCommand("plot confirm"));
        }), q -> with(q, k, y -> one(q, y)));
    }

    private static void text(Panel g, int slot, String k, Plot x, String flag, Material icon, String name, String desc, int max) {
        PlotFlag<?, ?> f = flag(x, flag);
        String now = f == null || f.toString().isBlank() ? "没设" : f.toString().replace("\"", "");
        g.put(slot, icon, "&f&l" + name, List.of("&7" + desc, "", "&7现在：&f" + now, "&e▶ 点击修改"), q -> Panel.ask(q, "请在聊天栏打「" + name + "」（最多 " + max + " 个字，打「无」就是不设）", s -> with(q, k, y -> {
            String v = s.replace("\"", "").replace("<", "").replace(">", "");
            if (v.length() > max) {
                Panel.say(q, "&c太长了，最多 " + max + " 个字");
            } else if (!set(y, flag, s.equals("无") ? null : flag.equals("plot-title") ? "\"" + v + "\" \"\"" : v)) {
                Panel.say(q, "&c没改成功，换个说法试试");
            }
            one(q, y);
        }), q2 -> with(q2, k, y -> one(q2, y))));
    }

    // ---------------------------------------------------------------- 人

    private static Set<UUID> banned(Plot x) {
        Set<UUID> s = new HashSet<>(x.getDenied());
        s.remove(DBFunc.EVERYONE);
        return s;
    }

    private static void people(Player p, Plot x, boolean ban) {
        String k = key(x);
        Panel g = new Panel(6, ban ? "&4黑名单：" + title(x) : "&2一起建的人：" + title(x));
        Set<UUID> have = new HashSet<>(Set.of(p.getUniqueId()));
        have.addAll(x.getTrusted());
        have.addAll(x.getMembers());
        have.addAll(banned(x));
        Consumer<Player> again = q -> with(q, k, y -> people(q, y, ban));
        int i = 0;
        if (ban) {
            g.put(4, Material.BOOK, "&c&l黑名单", List.of("名单里的人进不来，已经在里面的会被送出去"), null);
            for (UUID id : banned(x)) {
                i = person(g, i, id, "&c", "点一下移出黑名单", (q, y) -> y.removeDenied(id), k, again);
            }
            g.put(49, Material.RED_DYE, "&c&l拉黑一个人", List.of("从在线玩家里选，或者打名字"), add(k, have, "&4拉黑谁", "plots.deny", y -> banned(y).size(), (y, id) -> {
                y.addDenied(id);
                kick(y);
            }, "进了黑名单", again));
        } else {
            g.put(4, Material.BOOK, "&6&l两种身份", List.of("&a信任&f：你不在线他也能建", "&e帮手&f：你在线时他才能建", "&7两种都能开箱子，只加信得过的人"), null);
            for (UUID id : x.getTrusted()) {
                i = person(g, i, id, "&a[信任] ", "点一下移除", (q, y) -> y.removeTrusted(id), k, again);
            }
            for (UUID id : x.getMembers()) {
                i = person(g, i, id, "&e[帮手] ", "点一下移除", (q, y) -> y.removeMember(id), k, again);
            }
            g.put(47, Material.LIME_DYE, "&a&l加信任", List.of("你不在线他也能建"), add(k, have, "&2信任谁", "plots.trust", y -> y.getTrusted().size(), Plot::addTrusted, "可以随时来建了", again));
            g.put(51, Material.YELLOW_DYE, "&e&l加帮手", List.of("你在线时他才能建"), add(k, have, "&2加谁做帮手", "plots.add", y -> y.getMembers().size(), Plot::addMember, "可以在你在线时来建了", again));
        }
        g.open(p, q -> with(q, k, y -> one(q, y)));
    }

    private static int person(Panel g, int i, UUID id, String tag, String tip, BiConsumer<Player, Plot> remove, String k, Consumer<Player> again) {
        if (i < 27) {
            OfflinePlayer o = Bukkit.getOfflinePlayer(id);
            g.head(10 + i / 7 * 9 + i % 7, o, tag + "&f" + nameOf(id), List.of(o.isOnline() ? "&a在线" : "&7不在线", "", "&e▶ " + tip), (q, c) -> with(q, k, y -> {
                remove.accept(q, y);
                Panel.say(q, "已移除 &a" + nameOf(id));
                again.accept(q);
            }));
        }
        return i + 1;
    }

    private static Consumer<Player> add(String k, Collection<UUID> have, String title, String node, java.util.function.ToIntFunction<Plot> size,
                                        BiConsumer<Plot, UUID> act, String done, Consumer<Player> again) {
        return q -> with(q, k, x -> {
            int max = limit(q, node);
            if (size.applyAsInt(x) >= max) {
                Panel.say(q, "&c最多 " + max + " 个人，先移除几个");
                return;
            }
            Panel.pick(q, title, have, (q2, o) -> with(q2, k, y -> {
                act.accept(y, o.getUniqueId());
                Panel.say(q2, "&a" + o.getName() + " &f" + done);
                again.accept(q2);
            }), again);
        });
    }

    private static int kick(Plot x) {
        List<Player> l = guests(x);
        for (Player o : l) {
            x.getSide(s -> {
                World w = Bukkit.getWorld(s.getWorldName());
                if (w != null && o.isOnline()) {
                    o.teleportAsync(new Location(w, s.getX() + 0.5, s.getY() + 1, s.getZ() + 0.5));
                    Panel.say(o, "&e地皮主人请你离开了");
                }
            });
        }
        return l.size();
    }

    // ---------------------------------------------------------------- 开关

    private static boolean uses(Plot x, List<String> blocks) {
        PlotFlag<?, ?> f = flag(x, "use");
        return f != null && Arrays.asList(f.toString().split(",")).contains(blocks.get(0));
    }

    private static boolean setUse(Plot x, boolean doors, boolean boxes) {
        Set<String> s = new java.util.LinkedHashSet<>();
        PlotFlag<?, ?> f = flag(x, "use");
        if (f != null && !f.toString().isBlank()) {
            s.addAll(Arrays.asList(f.toString().split(",")));   // 用指令单独加过的方块保留
        }
        s.removeAll(DOORS);
        s.removeAll(BOXES);
        if (doors) {
            s.addAll(DOORS);
        }
        if (boxes) {
            s.addAll(BOXES);
        }
        return set(x, "use", s.isEmpty() ? null : String.join(",", s));
    }

    private static void guest(Player p, Plot x) {
        String k = key(x);
        Panel g = new Panel(6, "&2外人能做什么：" + title(x));
        Consumer<Plot> again = y -> guest(p, y);
        boolean open = !closed(x);
        g.toggle(10, Material.LEATHER_BOOTS, "走进来", "关掉以后只有你和一起建的人能进", open, "允许", "不允许", q -> with(q, k, y -> {
            if (open) {
                y.addDenied(DBFunc.EVERYONE);
                kick(y);
            } else {
                y.removeDenied(DBFunc.EVERYONE);
            }
            again.accept(y);
        }));
        boolean doors = uses(x, DOORS);
        boolean boxes = uses(x, BOXES);
        g.toggle(11, Material.OAK_DOOR, "开门按按钮", "门、按钮、拉杆、压力板、工作台", doors, "允许", "不允许", q -> with(q, k, y -> {
            setUse(y, !doors, boxes);
            again.accept(y);
        }));
        g.toggle(12, Material.CHEST, "开箱子", "箱子、木桶、熔炉、漏斗，开了外人能拿走东西", boxes, "允许", "不允许", q -> with(q, k, y -> {
            setUse(y, doors, !boxes);
            again.accept(y);
        }));
        for (int i = 0; i < GUEST.size(); i++) {
            opt(g, 13 + i + (i >= 4 ? 11 : 0), GUEST.get(i), k, x, "允许", "不允许", again);
        }
        g.put(2, Material.IRON_DOOR, "&c&l一键：谢绝参观", List.of("外人进不来，什么都不能动"), q -> with(q, k, y -> {
            y.addDenied(DBFunc.EVERYONE);
            kick(y);
            preset(y, false, Set.of());
            again.accept(y);
        }));
        g.put(4, Material.OAK_DOOR, "&e&l一键：可以参观", List.of("外人能进来看、开门，", "不能开箱子、不能动建筑"), q -> with(q, k, y -> {
            y.removeDenied(DBFunc.EVERYONE);
            preset(y, true, Set.of("lectern-read-book", "vehicle-use"));
            again.accept(y);
        }));
        g.put(6, Material.EMERALD, "&a&l一键：开店模式", List.of("外人能进来、开门、和村民交易，", "不能开箱子、不能动建筑"), q -> with(q, k, y -> {
            y.removeDenied(DBFunc.EVERYONE);
            preset(y, true, Set.of("lectern-read-book", "vehicle-use", "villager-interact"));
            again.accept(y);
        }));
        g.open(p, q -> with(q, k, y -> one(q, y)));
    }

    private static void preset(Plot x, boolean doors, Set<String> allow) {
        setUse(x, doors, false);
        for (Opt o : GUEST) {
            set(x, o.flag, String.valueOf(allow.contains(o.flag)));
        }
    }

    private static void opt(Panel g, int slot, Opt o, String k, Plot x, String yes, String no, Consumer<Plot> again) {
        boolean on = isOn(x, o.flag);
        g.toggle(slot, o.icon, o.name, o.desc, on, yes, no, q -> with(q, k, y -> {
            if (!set(y, o.flag, String.valueOf(!on))) {
                Panel.say(q, "&c「" + o.name + "」没改成功");
            }
            again.accept(y);
        }));
    }

    private static void env(Player p, Plot x) {
        String k = key(x);
        Panel g = new Panel(6, "&2环境设置：" + title(x));
        for (int i = 0; i < ENV.size(); i++) {
            opt(g, 10 + i / 8 * 18 + i % 8, ENV.get(i), k, x, "开", "关", y -> env(p, y));
        }
        cycle(g, 2, k, x, "time", "时间", Material.CLOCK, new String[]{null, "6000", "12500", "18000"}, new String[]{"跟着世界走", "一直中午", "一直黄昏", "一直夜晚"});
        cycle(g, 6, k, x, "weather", "天气", Material.SUNFLOWER, new String[]{null, "clear", "rain"}, new String[]{"跟着世界走", "一直晴天", "一直下雨"});
        g.open(p, q -> with(q, k, y -> one(q, y)));
    }

    private static void cycle(Panel g, int slot, String k, Plot x, String flag, String what, Material icon, String[] values, String[] names) {
        PlotFlag<?, ?> f = flag(x, flag);
        int now = f == null ? 0 : Math.max(0, Arrays.asList(values).indexOf(f.toString().toLowerCase()));
        List<String> l = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            l.add((i == now ? "&a▶ " : "&7   ") + names[i]);
        }
        l.add("");
        l.add("&e点一下换下一种，只影响在地皮里看到的样子");
        g.put(slot, icon, "&6&l" + what + "：" + names[now], l, q -> with(q, k, y -> {
            set(y, flag, values[(now + 1) % values.length]);
            env(q, y);
        }));
    }

    // ---------------------------------------------------------------- 音乐、群系、合并

    private static void music(Player p, Plot x) {
        String k = key(x);
        PlotFlag<?, ?> f = flag(x, "music");
        String now = f == null ? "" : f.toString().replace("minecraft:", "");
        Panel g = new Panel(5, "&2背景音乐：" + title(x));
        for (int i = 0; i < MUSIC.length; i++) {
            String id = (String) MUSIC[i][0];
            boolean on = id.equals(now);
            g.put(10 + i / 7 * 9 + i % 7, Material.valueOf(id.toUpperCase()), (on ? "&a&l▶ " : "&f&l") + MUSIC[i][1], List.of(on ? "&a正在用" : "&e▶ 点击选这张"), q -> with(q, k, y -> {
                set(y, "music", id);
                music(q, y);
            }));
        }
        g.put(31, Material.BARRIER, "&c&l不放音乐", List.of(), q -> with(q, k, y -> {
            set(y, "music", null);
            music(q, y);
        }));
        g.open(p, q -> with(q, k, y -> one(q, y)));
    }

    private static void biomes(Player p, Plot x) {
        String k = key(x);
        Panel g = new Panel(5, "&2改群系：" + title(x));
        for (int i = 0; i < BIOMES.length; i++) {
            String id = (String) BIOMES[i][0];
            g.put(10 + i / 7 * 9 + i % 7, (Material) BIOMES[i][2], "&a&l" + BIOMES[i][1], List.of("&e▶ 点击改成这个", "&7改完要重进游戏才看得到新颜色"), q -> inside(q, k, y -> run(q, "plot setbiome " + id)));
        }
        g.open(p, q -> with(q, k, y -> one(q, y)));
    }

    private static void merge(Player p, Plot x) {
        String k = key(x);
        Location l = p.getLocation();
        Plot at = com.plotsquared.core.location.Location.at(l.getWorld().getName(), l.getBlockX(), l.getBlockY(), l.getBlockZ()).getPlotAbs();
        Panel g = new Panel(5, "&2合并地皮：" + title(x));
        PlotArea area = x.getArea();
        PlotExpression e = area == null ? null : area.getPrices().get("merge");
        double price = e == null ? 0 : e.evaluate(x.getConnectedPlots().size());
        String cost = price > 0 && PlotSquared.platform().econHandler().isEnabled(area) ? String.format("%,.0f 金币", price) : "免费";
        g.put(22, Material.GRASS_BLOCK, "&a&l你站的这块", List.of("四个方向绿色的可以合并", "合并一次：&6" + cost, "&7合并后中间的路也变成你的，想拆开输入 /p unlink，不退钱"), null);
        side(g, 13, at, Direction.NORTH, "北边", "north", k, p, cost);
        side(g, 31, at, Direction.SOUTH, "南边", "south", k, p, cost);
        side(g, 23, at, Direction.EAST, "东边", "east", k, p, cost);
        side(g, 21, at, Direction.WEST, "西边", "west", k, p, cost);
        g.open(p, q -> with(q, k, y -> one(q, y)));
    }

    private static void side(Panel g, int slot, Plot at, Direction d, String name, String arg, String k, Player p, String cost) {
        Plot o = at == null ? null : at.getRelative(d);
        boolean merged = at != null && at.isMerged(d);
        boolean ok = !merged && o != null && o.isOwner(p.getUniqueId());
        String why = merged ? "&7已经合在一起了" : ok ? "&a也是你的，可以合并" : o != null && o.hasOwner() ? "&c是 " + nameOf(o.getOwnerAbs()) + " 的" : "&7还没人领，领下来才能合并";
        g.put(slot, ok ? Material.LIME_CONCRETE : merged ? Material.LIGHT_GRAY_CONCRETE : Material.RED_CONCRETE, (ok ? "&a&l" : "&7&l") + name, ok ? List.of(why, "&e▶ 点击合并") : List.of(why),
                !ok ? null : q -> Panel.confirm(q, "&2合并" + name + "的地皮", List.of("价格：&6" + cost, "&7想拆开输入 /p unlink，不退钱"), q2 -> inside(q2, k, y -> run(q2, "plot merge " + arg)), q2 -> with(q2, k, y -> one(q2, y))));
    }
}
