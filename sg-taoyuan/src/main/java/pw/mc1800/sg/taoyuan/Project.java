package pw.mc1800.sg.taoyuan;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;

import java.io.IOException;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

/** 共建：当前这一期的五个收集包、进度、完工和发奖。 */
final class Project {

    private static final long DAY = 86_400_000L;

    private final TaoyuanPlugin plugin;
    private final YamlConfiguration state;
    private final Map<String, Pack> packs = new LinkedHashMap<>();
    private String phase = "";
    /** 已经盖好的截数，0 = 只有工地。 */
    private int built;
    private boolean laid;

    Project(TaoyuanPlugin plugin, YamlConfiguration state) {
        this.plugin = plugin;
        this.state = state;
        load();
    }

    private ConfigurationSection cfg() {
        return plugin.getConfig().getConfigurationSection("phases." + phase);
    }

    void load() {
        packs.clear();
        phase = state.getString("current", plugin.getConfig().getString("current-phase", ""));
        stamp();
        ConfigurationSection c = cfg();
        if (c == null) {
            return;
        }
        String at = "phase." + phase + ".";
        built = state.getInt(at + "built", 0);
        laid = state.getBoolean(at + "laid", false);
        ConfigurationSection ps = c.getConfigurationSection("packs");
        for (String id : ps.getKeys(false)) {
            Map<String, Integer> need = new LinkedHashMap<>();
            for (String s : ps.getStringList(id + ".need")) { // 物品 数量
                String[] a = s.trim().split("\\s+");
                if (!a[0].contains(":") && Material.getMaterial(a[0]) == null) {
                    plugin.getLogger().warning("收集包 " + id + " 里没有这种物品：" + s);
                    continue;
                }
                need.put(a[0], Integer.parseInt(a[1]));
            }
            Pack p = new Pack(id, ps.getString(id + ".name", id), ps.getString(id + ".icon", "CHEST"), need);
            ConfigurationSection h = state.getConfigurationSection(at + "packs." + id + ".have");
            if (h != null) {
                h.getKeys(false).forEach(k -> p.have.put(k, h.getInt(k)));
            }
            ConfigurationSection cr = state.getConfigurationSection(at + "packs." + id + ".credit");
            if (cr != null) {
                cr.getKeys(false).forEach(k -> p.credit.put(UUID.fromString(k), cr.getDouble(k)));
            }
            packs.put(id, p);
        }
    }

    /** 开工和完工的时间。1.1.0 以前没记，第一次读到时补成现在。 */
    private void stamp() {
        String at = "phase." + phase + ".";
        if (state.getBoolean(at + "laid") && !state.contains(at + "started")) {
            state.set(at + "started", System.currentTimeMillis());
            plugin.dirty();
        }
        if (state.getBoolean(at + "finished") && !state.contains(at + "finished-at")) {
            state.set(at + "finished-at", System.currentTimeMillis());
            plugin.dirty();
        }
    }

    // ---------- 下一期和不用交材料的加盖 ----------

    /** 排在这一期后面的是哪期，没有了返回 null。 */
    private String next() {
        List<String> order = plugin.getConfig().getStringList("phase-order");
        int i = order.indexOf(phase);
        return i < 0 || i + 1 >= order.size() ? null : order.get(i + 1);
    }

    /** 下一期最早什么时候开工。 */
    private long nextAt() {
        return state.getLong("phase." + phase + ".started") + plugin.getConfig().getInt("phase-gap-days", 14) * DAY;
    }

    /** 每分钟看一次：到时候了就开下一期，或者把加盖的房子盖起来。 */
    void schedule() throws IOException {
        World w = plugin.world();
        if (w == null || plugin.builder().busy()) {
            return;
        }
        ConfigurationSection ex = plugin.getConfig().getConfigurationSection("extras");
        for (String id : ex == null ? List.<String>of() : ex.getKeys(false)) {
            if (!opened(id) && extraDue(id, ex.getConfigurationSection(id))) {
                Runnable after = () -> {
                    state.set("extra." + id + ".done", true);
                    plugin.saveNow();
                    ex.getStringList(id + ".say").forEach(this::say);
                };
                if (!plugin.builder().build(id, 1, w, after)) {
                    after.run();
                }
                return;
            }
        }
        String next = next();
        if (finished() && next != null && System.currentTimeMillis() >= nextAt()) {
            state.set("current", next);
            load();
            start();
        }
    }

    private boolean extraDue(String id, ConfigurationSection s) {
        String after = s.getString("after", "");
        return finished(after) && System.currentTimeMillis() >= state.getLong("phase." + after + ".finished-at", Long.MAX_VALUE) + s.getInt("days") * DAY;
    }

    /** 一座楼（共建的或加盖的）盖好没有，盖好就能用里面的玩法。 */
    boolean opened(String id) {
        return finished(id) || state.getBoolean("extra." + id + ".done", false);
    }

    /** 一座还没盖好的楼现在到哪一步了，写在共建菜单的按钮上。 */
    List<String> waiting(String id) {
        ConfigurationSection ex = plugin.getConfig().getConfigurationSection("extras." + id);
        if (ex != null) {
            String after = ex.getString("after", "");
            return List.of(finished(after)
                    ? "&e" + date(state.getLong("phase." + after + ".finished-at") + ex.getInt("days") * DAY) + "自动盖好"
                    : "&7「" + phaseName(after) + "」开张 " + ex.getInt("days") + " 天后自动盖好", "&7不用交材料");
        }
        if (id.equals(phase)) {
            return laid ? List.of("&a正在盖 " + Text.bar(progress()) + " &e" + (int) (progress() * 100) + "%", "&f材料在下面一行交")
                    : List.of("&e马上开工");
        }
        List<String> order = plugin.getConfig().getStringList("phase-order");
        int i = order.indexOf(id);
        List<String> out = new ArrayList<>(List.of("&7还没开工"));
        if (id.equals(next()) && laid) {
            boolean due = System.currentTimeMillis() >= nextAt();
            if (!finished()) {
                out.add("&7「" + name() + "」盖好后开工" + (due ? "" : "，最早 " + date(nextAt())));
            } else {
                out.add(due ? "&e马上开工" : "&e" + date(nextAt()) + "开工");
            }
        } else if (i > 0) {
            out.add("&7排在「" + phaseName(order.get(i - 1)) + "」后面");
        }
        return out;
    }

    private String phaseName(String id) {
        return plugin.getConfig().getString("phases." + id + ".name", id);
    }

    private static String date(long at) {
        return DateTimeFormatter.ofPattern("M 月 d 日").format(Instant.ofEpochMilli(at).atZone(Season.ZONE));
    }

    /** 已经动工的各期，按先后。 */
    List<String> begun() {
        List<String> out = new ArrayList<>(plugin.getConfig().getStringList("phase-order"));
        out.removeIf(p -> !state.getBoolean("phase." + p + ".laid", false));
        return out;
    }

    String phase() {
        return phase;
    }

    Map<String, Pack> packs() {
        return packs;
    }

    boolean open() {
        return cfg() != null && laid;
    }

    boolean finished(String ph) {
        return state.getBoolean("phase." + ph + ".finished", false);
    }

    boolean finished() {
        return finished(phase);
    }

    /** 某一期盖好了几截。 */
    int built(String ph) {
        return state.getBoolean("extra." + ph + ".done", false) ? 1 : state.getInt("phase." + ph + ".built", 0);
    }

    String name() {
        ConfigurationSection c = cfg();
        return c == null ? "" : c.getString("name", phase);
    }

    double progress() {
        return packs.values().stream().mapToDouble(Pack::progress).average().orElse(0);
    }

    double xpBonus() {
        return state.getLong("xp-until", 0) > System.currentTimeMillis() ? plugin.getConfig().getDouble("reward.server-xp", 0.5) : 0;
    }

    /** 全服技能经验加成再加几小时。 */
    void addXp(int hours) {
        state.set("xp-until", Math.max(System.currentTimeMillis(), xpUntil()) + hours * 3_600_000L);
        plugin.dirty();
    }

    long xpUntil() {
        return state.getLong("xp-until", 0);
    }

    private void save(Pack p) {
        String at = "phase." + phase + ".packs." + p.id + ".";
        p.have.forEach((k, v) -> state.set(at + "have." + k, v));
        p.credit.forEach((k, v) -> state.set(at + "credit." + k, v));
        plugin.dirty();
    }

    /** 开工：先铺工地（第 0 截）。 */
    void start() throws IOException {
        World w = plugin.world();
        if (cfg() == null || w == null || laid) {
            return;
        }
        Runnable after = () -> {
            laid = true;
            state.set("phase." + phase + ".laid", true);
            state.set("phase." + phase + ".started", System.currentTimeMillis());
            plugin.saveNow();
            say("&6[共建] &e" + name() + " &f开工了！挖矿、种田、钓鱼、打塔的材料都用得上，输入 &a/gongjian &f看看缺什么。");
        };
        if (!plugin.builder().build(phase, 0, w, after)) {
            after.run();
        }
    }

    /** 把背包里这个包要的东西都交上，返回要告诉玩家的话。 */
    void donate(Player p, Pack pack) {
        if (!open() || pack.done()) {
            p.sendMessage(Text.c("&6[共建] &7这个包已经交满了，看看别的吧。"));
            return;
        }
        List<Component> gave = new ArrayList<>();
        for (String item : pack.need.keySet()) {
            int want = Math.min(pack.left(item), plugin.items().count(p, item));
            int got = want <= 0 ? 0 : plugin.items().take(p, item, want);
            if (got > 0) {
                pack.add(p.getUniqueId(), item, got);
                gave.add(Text.c("&f").append(plugin.items().label(item)).append(Text.c(" &e×" + Text.num(got))));
            }
        }
        if (gave.isEmpty()) {
            p.sendMessage(Text.c("&6[共建] &c背包里没有「" + pack.name + "&c」要的东西。&7改过名、附过魔的不收。"));
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.8f);
            return;
        }
        save(pack);
        plugin.saveNow(); // 东西已经收走，马上落盘
        Component line = Text.c("&6[共建] &f交了 ");
        for (int i = 0; i < gave.size(); i++) {
            line = line.append(i == 0 ? Component.empty() : Text.c("&7、")).append(gave.get(i));
        }
        p.sendMessage(line.append(Text.c("&f，你在「" + pack.name + "&f」出力 &a" + percent(pack.credit.get(p.getUniqueId())) + "&f。")));
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f);
        if (pack.done()) {
            packDone(pack);
        }
    }

    static String percent(double v) {
        double n = v * 100;
        return n > 0 && n < 0.1 ? "不到 0.1%" : String.format("%.1f%%", n);
    }

    private void packDone(Pack pack) {
        ConfigurationSection r = plugin.getConfig().getConfigurationSection("reward");
        double cap = r.getDouble("share-cap", 0.4);
        UUID top = pack.top();
        for (UUID id : pack.credit.keySet()) {
            double share = pack.share(id, cap);
            long money = Math.round(r.getLong("pack-money", 20000) * share / 10) * 10;
            int tickets = (int) Math.floor(r.getInt("pack-tickets", 20) * share + 0.5);
            OfflinePlayer op = Bukkit.getOfflinePlayer(id);
            if (money > 0) {
                plugin.deposit(op, money);
            }
            if (tickets > 0) {
                plugin.reward(id, r.getString("ticket-command", "").replace("{n}", "" + tickets));
            }
            if (id.equals(top)) {
                plugin.reward(id, r.getString("top-command", ""));
                state.set("phase." + phase + ".packs." + pack.id + ".top", op.getName() == null ? "?" : op.getName());
            }
            Player p = op.getPlayer();
            if (p != null) {
                p.sendMessage(Text.c("&6[共建] &f「" + pack.name + "&f」交满了，你出力 " + percent(pack.credit.get(id)) + "，得到 &6" + Text.num(money) + " 金币"
                        + (tickets > 0 ? "&f和 &b" + tickets + " 张小号技能经验券" : "") + (id.equals(top) ? "&f，还有出力第一的 &d自选宝石袋" : "") + "&f。"));
            }
        }
        say("&6[共建] &f「" + pack.name + "&f」交满了！出力最多的是 &e" + topName(pack) + "&f，房子又盖高了一截。");
        plugin.saveNow();
        advance();
    }

    String topName(Pack pack) {
        String saved = state.getString("phase." + phase + ".packs." + pack.id + ".top");
        if (saved != null) {
            return saved;
        }
        UUID top = pack.top();
        String n = top == null ? null : Bukkit.getOfflinePlayer(top).getName();
        return n == null ? "还没有人" : n;
    }

    /** 交满几个包就盖到第几截；中途重启的也从这里接上。 */
    void advance() {
        World w = plugin.world();
        if (!open() || w == null || plugin.builder().busy()) {
            return;
        }
        int target = (int) packs.values().stream().filter(Pack::done).count();
        if (built < target) {
            int next = built + 1;
            Runnable after = () -> {
                built = next;
                state.set("phase." + phase + ".built", built);
                plugin.saveNow();
                advance();
            };
            try {
                if (!plugin.builder().build(phase, next, w, after)) {
                    after.run();
                }
            } catch (IOException | RuntimeException e) {
                plugin.getLogger().log(Level.SEVERE, "第 " + next + " 截盖不起来", e);
            }
        } else if (target == packs.size() && !finished()) {
            finish();
        }
    }

    private void finish() {
        state.set("phase." + phase + ".finished", true);
        state.set("phase." + phase + ".finished-at", System.currentTimeMillis());
        ConfigurationSection r = plugin.getConfig().getConfigurationSection("reward");
        addXp(r.getInt("server-xp-hours", 72));
        Set<UUID> all = new LinkedHashSet<>();
        for (Pack p : packs.values()) {
            p.credit.forEach((id, c) -> {
                if (c >= r.getDouble("finish-min-share", 0.05) - 1e-9) {
                    all.add(id);
                }
            });
        }
        for (UUID id : all) {
            for (String cmd : r.getStringList("finish-commands")) {
                plugin.reward(id, cmd);
            }
        }
        plugin.saveNow();
        say("&6&l[共建] &e" + name() + " &f盖好了！&a全服三天技能经验 +50%&f，出力满 5% 的人宝石已经发到背包。");
        ConfigurationSection c = cfg();
        for (String s : c.getStringList("finish-say")) {
            say(s);
        }
        fireworks();
    }

    private void fireworks() {
        Location l = plugin.point(phase, "display");
        if (l == null) {
            return;
        }
        for (int i = 0; i < 8; i++) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                Location at = l.clone().add(Math.random() * 16 - 8, 6, Math.random() * 16 - 8);
                at.getWorld().spawn(at, Firework.class, f -> {
                    FireworkMeta m = f.getFireworkMeta();
                    m.setPower(1);
                    m.addEffect(FireworkEffect.builder().with(FireworkEffect.Type.BALL_LARGE).withColor(Color.fromRGB(0xFFB7D5), Color.YELLOW).withFlicker().build());
                    f.setFireworkMeta(m);
                });
            }, 20L + i * 15L);
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1f);
        }
    }

    private void say(String s) {
        Bukkit.broadcast(Text.c(s));
    }

    // ---------- 牌子和界面 ----------

    /** 盖好的那几期，牌子上留着出力第一的名字。 */
    Component board(String ph) {
        if (ph.equals(phase)) {
            return board();
        }
        ConfigurationSection c = plugin.getConfig().getConfigurationSection("phases." + ph);
        StringBuilder s = new StringBuilder("&6&l" + c.getString("name", ph) + " &a是大家一起盖的");
        for (String id : c.getConfigurationSection("packs").getKeys(false)) {
            s.append("\n&7").append(c.getString("packs." + id + ".name", id)).append(" &7出力第一 &e")
                    .append(state.getString("phase." + ph + ".packs." + id + ".top", "没留名"));
        }
        return Text.c(s.toString());
    }

    /** 工地牌子上的字。 */
    private Component board() {
        StringBuilder s = new StringBuilder("&6&l共建 · " + name());
        if (finished()) {
            s.append("\n&a已经盖好了，").append(unlock());
            for (Pack p : packs.values()) {
                s.append("\n&7").append(p.name).append(" &7出力第一 &e").append(topName(p));
            }
            if (next() != null) {
                s.append("\n&f下一座 &e").append(plugin.getConfig().getString("phases." + next() + ".name")).append(" &f").append(when());
            }
        } else {
            for (Pack p : packs.values()) {
                s.append("\n&f").append(p.name).append(" ").append(p.done() ? "&a已交满" : Text.bar(p.progress()) + " &e" + (int) (p.progress() * 100) + "%");
            }
            s.append("\n&f每交满一个包，房子就盖高一截");
            s.append("\n&f全部交满就开张，").append(unlock());
            s.append("\n&a右键旁边的工头交材料");
        }
        return Text.c(s.toString());
    }

    private String when() {
        long left = nextAt() - System.currentTimeMillis();
        return left <= 0 ? "马上开工" : "&f" + Math.ceilDiv(left, DAY) + " 天后开工";
    }

    /** 盖好有什么用。旧 config.yml 里没有这一项时用插件自带的。 */
    private String unlock() {
        String u = plugin.getConfig().getString("phases." + phase + ".unlock");
        return u == null ? "盖好就有新玩法" : u;
    }

    /** 进服时说一句：盖到哪了、还缺什么、去哪交；盖好了就说能干什么。点一下直接打开。 */
    Component hint(boolean kitchen) {
        if (!open() || finished()) {
            String next = open() && finished() && next() != null ? "下一座" + plugin.getConfig().getString("phases." + next() + ".name") + when() + "&f。" : "";
            return Text.c("&6[桃源] &f" + (kitchen ? "食肆开着门，" + (opened("jiufang") ? "做菜、酿酒都行" : "亲手收庄稼掉的优质作物可以做菜") + "，今天的订单也能交。" : "") + next + "&a&n点这里进食肆")
                    .clickEvent(ClickEvent.runCommand("/chufang"));
        }
        List<String> left = packs.values().stream().filter(p -> !p.done()).map(p -> p.name + " &e" + (int) (p.progress() * 100) + "%&f").toList();
        return Text.c("&6[共建] &f" + plugin.getConfig().getString("phases." + phase + ".where", "主城南门旁") + "正在盖 &e" + name() + "&f，" + unlock() + "。还没交满的：" + String.join("、", left) + "。&a&n点这里交材料")
                .clickEvent(ClickEvent.runCommand("/gongjian"));
    }

    ItemStack icon(Player viewer, Pack p) {
        List<Component> lore = new ArrayList<>();
        for (var e : p.need.entrySet()) {
            int have = p.have.getOrDefault(e.getKey(), 0);
            lore.add(Text.c(have >= e.getValue() ? "&a✔ " : "&7· ").append(plugin.items().label(e.getKey()))
                    .append(Text.c(" &e" + Text.num(have) + "&7/" + Text.num(e.getValue()))));
            int mine = p.done() ? 0 : Math.min(p.left(e.getKey()), plugin.items().count(viewer, e.getKey()));
            if (mine > 0) {
                lore.add(Text.c("&a   背包里有 " + Text.num(mine) + " 个可以交"));
            }
        }
        lore.add(Text.c(""));
        lore.add(Text.c(Text.bar(p.progress()) + " &e" + (int) (p.progress() * 100) + "%"));
        lore.add(Text.c("&7你的出力：&f" + percent(p.credit.getOrDefault(viewer.getUniqueId(), 0.0))));
        List<Map.Entry<UUID, Double>> rank = p.credit.entrySet().stream()
                .sorted(Comparator.comparingDouble((Map.Entry<UUID, Double> x) -> x.getValue()).reversed()).limit(3).toList();
        for (int i = 0; i < rank.size(); i++) {
            String n = Bukkit.getOfflinePlayer(rank.get(i).getKey()).getName();
            lore.add(Text.c("&7第 " + (i + 1) + " 名 &e" + n + " &7" + percent(rank.get(i).getValue())));
        }
        lore.add(Text.c(""));
        lore.add(Text.c(p.done() ? "&a已经交满了" : "&a点击，把背包里对得上的都交进去"));
        return Text.icon(Material.valueOf(p.icon), Text.c("&6" + p.name), lore, p.done());
    }
}
