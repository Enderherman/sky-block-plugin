package pw.mc1800.sg.taoyuan;

import net.kyori.adventure.text.Component;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import pw.mc1800.sg.yaml.SafeYaml;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Level;

public final class TaoyuanPlugin extends JavaPlugin implements Listener {

    /** 自己的界面；每个格子点下去干什么记在 acts 里。 */
    static final class Gui implements InventoryHolder {
        final Map<Integer, Consumer<Boolean>> acts = new HashMap<>();
        Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private YamlConfiguration state;
    private Economy economy;
    private Items items;
    private Buffs buffs;
    private Builder builder;
    private Project project;
    private Kitchen kitchen;
    private final Map<String, Dish> dishes = new LinkedHashMap<>();
    private boolean dirty;
    private BukkitTask task;
    private int tick;
    private Entity foreman;
    private Entity cook;
    private TextDisplay board;
    private final Map<String, TextDisplay> labels = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        var rsp = getServer().getServicesManager().getRegistration(Economy.class);
        economy = rsp == null ? null : rsp.getProvider();
        if (economy == null) {
            getLogger().warning("没有找到金币插件，金币奖励发不出去");
        }
        state = SafeYaml.load(new File(getDataFolder(), "state.yml"), getLogger());
        items = new Items(this);
        buffs = new Buffs(this);
        builder = new Builder(this);
        loadDishes();
        project = new Project(this, state);
        kitchen = new Kitchen(this, state);
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(kitchen, this);
        if (getServer().getPluginManager().isPluginEnabled("AuraSkills")) {
            getServer().getPluginManager().registerEvents(new AuraHook(this), this);
        }
        task = getServer().getScheduler().runTaskTimer(this, this::second, 40, 20);
        getLogger().info("菜 " + dishes.size() + " 道，这一期：" + project.name() + (project.open() ? "，进度 " + (int) (project.progress() * 100) + "%" : "，还没开工"));
    }

    @Override
    public void onDisable() {
        if (task != null) {
            task.cancel();
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (buffs != null) {
                buffs.remove(p);
            }
            if (p.getOpenInventory().getTopInventory().getHolder(false) instanceof Gui) {
                p.closeInventory();
            }
        }
        for (Entity e : new Entity[]{foreman, cook, board}) {
            if (e != null) {
                e.remove();
            }
        }
        labels.values().forEach(Entity::remove);
        if (state != null && dirty) {
            saveNow();
        }
    }

    private void loadDishes() {
        dishes.clear();
        ConfigurationSection all = getConfig().getConfigurationSection("dishes");
        for (String id : all == null ? List.<String>of() : List.copyOf(all.getKeys(false))) {
            ConfigurationSection s = all.getConfigurationSection(id);
            try {
                Map<String, Integer> cost = new LinkedHashMap<>();
                for (String c : s.getStringList("cost")) {
                    String[] a = c.trim().split("\\s+");
                    String m = a[0].startsWith("good:") ? a[0].substring(5) : a[0];
                    if (!a[0].startsWith("mm:")) {
                        Material.valueOf(m); // 写错材质名在这里就报出来
                    }
                    cost.put(a[0], Integer.parseInt(a[1]));
                }
                dishes.put(id, new Dish(id, s.getString("name", id), Material.valueOf(s.getString("look")), Buffs.Kind.valueOf(s.getString("kind")),
                        s.getInt("minutes", 60) * 60, cost, s.getLong("value"), s.getString("scroll"), s.getStringList("story")));
            } catch (RuntimeException e) {
                getLogger().warning("菜 " + id + " 写错了，先不上：" + e.getMessage());
            }
        }
    }

    Items items() {
        return items;
    }

    Buffs buffs() {
        return buffs;
    }

    Builder builder() {
        return builder;
    }

    Project project() {
        return project;
    }

    Map<String, Dish> dishes() {
        return dishes;
    }

    boolean mythic() {
        return getServer().getPluginManager().isPluginEnabled("MythicMobs");
    }

    World world() {
        return Bukkit.getWorld(getConfig().getString("world", "zhucheng"));
    }

    /** 配置 points 里的坐标：x y z 朝向。没写返回 null。 */
    Location point(String name) {
        return location(getConfig().getString("points." + name, ""));
    }

    private Location location(String s) {
        World w = world();
        String[] a = s.trim().split("\\s+");
        if (w == null || a.length < 3) {
            return null;
        }
        return new Location(w, Double.parseDouble(a[0]), Double.parseDouble(a[1]), Double.parseDouble(a[2]), a.length > 3 ? Float.parseFloat(a[3]) : 0, 0);
    }

    Location gate() {
        return point("gate");
    }

    String effect(Buffs.Kind k) {
        return getConfig().getString("effects." + k.name(), k.label);
    }

    // ---------- 存档和发奖 ----------

    void dirty() {
        dirty = true;
    }

    void saveNow() {
        try {
            SafeYaml.save(state, new File(getDataFolder(), "state.yml"));
            dirty = false;
        } catch (IOException e) {
            dirty = true;
            getLogger().log(Level.SEVERE, "state.yml 存不下去", e);
        }
    }

    void deposit(OfflinePlayer p, long money) {
        if (economy == null || !economy.depositPlayer(p, money).transactionSuccess()) {
            getLogger().warning("金币没发出去：" + p.getName() + " " + money);
        }
    }

    /** 用控制台指令发奖；人不在线先记账，进服再发。 */
    void reward(UUID id, String command) {
        if (command == null || command.isBlank()) {
            return;
        }
        Player p = Bukkit.getPlayer(id);
        if (p != null) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command.replace("{player}", p.getName()));
            return;
        }
        List<String> l = new ArrayList<>(state.getStringList("pending." + id));
        l.add(command);
        state.set("pending." + id, l);
        dirty();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        buffs.refresh(p);
        if (!state.getStringList("pending." + p.getUniqueId()).isEmpty()) {
            Bukkit.getScheduler().runTaskLater(this, () -> {
                List<String> l = state.getStringList("pending." + p.getUniqueId());
                if (!p.isOnline() || l.isEmpty()) {
                    return;
                }
                state.set("pending." + p.getUniqueId(), null);
                saveNow(); // 先划掉再发，宁可漏发能查日志，也不会重复发
                l.forEach(c -> reward(p.getUniqueId(), c));
                getLogger().info("补发给 " + p.getName() + "：" + l);
                p.sendMessage(Text.c("&6[共建] &f你不在的时候有奖励，已经发到背包。"));
            }, 80);
        }
        if (project.open() || kitchen.open()) {
            Bukkit.getScheduler().runTaskLater(this, () -> {
                if (p.isOnline()) {
                    p.sendMessage(project.hint(kitchen.open()));
                }
            }, 200); // 等进服的欢迎消息刷完
        }
        if (project.xpBonus() > 0) {
            p.sendMessage(Text.c("&6[共建] &a全服技能经验 +50% &f还剩 " + Math.max(1, (project.xpUntil() - System.currentTimeMillis()) / 3_600_000L) + " 小时。"));
        }
    }

    // ---------- 每秒 ----------

    private void second() {
        tick++;
        for (Player p : Bukkit.getOnlinePlayers()) {
            buffs.tick(p);
        }
        if (tick == 60 && getConfig().getBoolean("auto-start", false) && !project.open()) {
            try {
                project.start();
            } catch (IOException | RuntimeException e) {
                getLogger().log(Level.SEVERE, "开不了工", e);
            }
        }
        if (tick % 5 == 0) {
            keepEntities();
            project.advance();
        }
        if (dirty && tick % 30 == 0) {
            saveNow();
        }
    }

    private void keepEntities() {
        if (project.open()) {
            foreman = keepVillager(foreman, "foreman", "&6&l共建工头 &f右键我交材料", Villager.Profession.MASON);
            Location l = point("display");
            if (l != null && l.isChunkLoaded()) {
                if (board == null || !board.isValid()) {
                    board = l.getWorld().spawn(l, TextDisplay.class, d -> {
                        d.setPersistent(false);
                        d.setBillboard(Display.Billboard.VERTICAL);
                        d.setLineWidth(400);
                    });
                }
                board.text(project.board());
            }
        }
        keepLabels();
        if (kitchen.open()) {
            cook = keepVillager(cook, "cook", "&6&l食肆厨娘 &f右键我做菜", Villager.Profession.BUTCHER);
        }
    }

    /** 挂在房子上的字，盖到那一截才出现，拆掉就跟着没。 */
    private void keepLabels() {
        ConfigurationSection all = getConfig().getConfigurationSection("labels");
        for (String id : all == null ? List.<String>of() : all.getKeys(false)) {
            ConfigurationSection s = all.getConfigurationSection(id);
            TextDisplay now = labels.get(id);
            if (project.built(s.getString("phase", "")) < s.getInt("stage")) {
                if (now != null) {
                    now.remove();
                    labels.remove(id);
                }
                continue;
            }
            Location l = location(s.getString("at", ""));
            if (l == null || !l.isChunkLoaded() || now != null && now.isValid()) {
                continue;
            }
            float size = (float) s.getDouble("scale", 1);
            labels.put(id, l.getWorld().spawn(l, TextDisplay.class, d -> {
                d.setPersistent(false);
                d.setBillboard(Display.Billboard.FIXED);
                d.setBackgroundColor(Color.fromARGB(0));
                d.setShadowed(true);
                d.setBrightness(new Display.Brightness(15, 15));
                d.setViewRange(2);
                d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(size, size, size), new Quaternionf()));
                d.text(Text.c(s.getString("text")));
            }));
        }
    }

    /** 不存盘的村民：区块卸掉就没了，回来再放一个，不会越积越多。 */
    private Entity keepVillager(Entity now, String point, String name, Villager.Profession job) {
        Location l = point(point);
        if (l == null || !l.isChunkLoaded() || now != null && now.isValid()) {
            return now;
        }
        return l.getWorld().spawn(l, Villager.class, v -> {
            v.setPersistent(false);
            v.setAI(false);
            v.setInvulnerable(true);
            v.setSilent(true);
            v.setCollidable(false);
            v.setAdult();
            v.setVillagerType(Villager.Type.PLAINS);
            v.setProfession(job);
            v.setVillagerLevel(5);
            v.customName(Text.c(name));
            v.setCustomNameVisible(true);
        });
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onNpc(PlayerInteractEntityEvent e) {
        Entity t = e.getRightClicked();
        if (!t.equals(foreman) && !t.equals(cook)) {
            return;
        }
        e.setCancelled(true);
        if (e.getHand() == EquipmentSlot.HAND) {
            if (t.equals(foreman)) {
                openProject(e.getPlayer());
            } else {
                openKitchen(e.getPlayer());
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onHurt(EntityDamageEvent e) {
        if (e.getEntity().equals(foreman) || e.getEntity().equals(cook)) {
            e.setCancelled(true);
        }
    }

    // ---------- 界面 ----------

    private Gui gui(int rows, String title) {
        Gui g = new Gui();
        g.inv = Bukkit.createInventory(g, rows * 9, Text.c(title));
        var pane = Text.icon(Material.PINK_STAINED_GLASS_PANE, Component.text(" "), List.of(), false);
        for (int i = 0; i < rows * 9; i++) {
            if (i < 9 || i >= rows * 9 - 9) {
                g.inv.setItem(i, pane);
            }
        }
        g.inv.setItem(rows * 9 - 5, Text.icon(Material.BARRIER, Text.c("&c关闭"), List.of(), false));
        return g;
    }

    private void closeAct(Gui g, int slot, Player p) {
        g.acts.put(slot, s -> p.closeInventory());
    }

    void openProject(Player p) {
        if (!project.open()) {
            p.sendMessage(Text.c("&6[共建] &7现在没有在盖的房子，开工会全服通知。"));
            return;
        }
        Gui g = gui(5, "&8共建 · " + project.name());
        closeAct(g, 40, p);
        g.inv.setItem(4, Text.icon(Material.CHERRY_SAPLING, Text.c("&6&l" + project.name()), List.of(
                Text.c("&f大家一起交材料，把它盖起来。"),
                Text.c("&f每交满一个包，房子就多盖好一截。"),
                Text.c(""),
                Text.c(Text.bar(project.progress()) + " &e" + (int) (project.progress() * 100) + "%")), false));
        int slot = 20;
        for (Pack pack : project.packs().values()) {
            g.inv.setItem(slot, project.icon(p, pack));
            g.acts.put(slot, s -> {
                project.donate(p, pack);
                openProject(p);
            });
            slot++;
        }
        ConfigurationSection r = getConfig().getConfigurationSection("reward");
        List<Component> lore = new ArrayList<>();
        r.getStringList("text").forEach(t -> lore.add(Text.c(t)));
        g.inv.setItem(31, Text.icon(Material.GOLD_INGOT, Text.c("&e有什么奖励"), lore, false));
        if (kitchen.open()) {
            g.inv.setItem(44, Text.icon(Material.SMOKER, Text.c("&6去食肆做菜"), List.of(), false));
            g.acts.put(44, s -> openKitchen(p));
        }
        p.openInventory(g.inv);
    }

    void openKitchen(Player p) {
        if (!kitchen.open()) {
            p.sendMessage(Text.c("&6[食肆] &7食肆还没盖好，大家交齐材料就开张。输入 &a/gongjian &7看看缺什么。"));
            return;
        }
        Gui g = gui(6, "&8桃源食肆");
        closeAct(g, 49, p);
        List<Dish> list = dishes.values().stream().sorted(java.util.Comparator.comparing(Dish::kind)).toList();
        int[] slots = {9, 10, 11, 12, 14, 15, 16, 17, 18, 19, 20, 23, 24, 27, 28, 29};
        int i = 0;
        for (Dish d : list) {
            if (i >= slots.length) {
                break;
            }
            int slot = slots[i++];
            g.inv.setItem(slot, kitchen.icon(p, d));
            g.acts.put(slot, shift -> {
                kitchen.cook(p, d, shift ? 16 : 1);
                openKitchen(p);
            });
        }
        List<Orders.Order> os = kitchen.orders();
        for (int k = 0; k < os.size() && k < 7; k++) {
            int index = k;
            g.inv.setItem(38 + k, kitchen.orderIcon(p, k, os.get(k)));
            g.acts.put(38 + k, s -> {
                kitchen.deliver(p, index);
                openKitchen(p);
            });
        }
        Dish now = buffs.current(p);
        g.inv.setItem(4, Text.icon(Material.CAMPFIRE, Text.c("&6&l桃源食肆"), List.of(
                Text.c("&f亲手收成熟的庄稼，偶尔会掉优质作物。"),
                Text.c("&f凑齐材料点一下就能做菜。"),
                Text.c(""),
                Text.c(now == null ? "&7现在没有菜的效果" : "&f正在生效：" + now.name() + " &7还剩 " + Text.minutes(buffs.left(p)))), false));
        int goal = getConfig().getInt("kitchen.week-goal", 20);
        g.inv.setItem(36, Text.icon(Material.WRITABLE_BOOK, Text.c("&e今日订单"), List.of(
                Text.c("&f每天 " + os.size() + " 张，所有人都一样，每张能交一次。"),
                Text.c("&f这周已交 &e" + Math.min(kitchen.weekCount(p), goal) + "&7/" + goal + "&f，交满送一个 &d自选宝石袋"),
                Text.c("&7每周一重新算")), false));
        p.openInventory(g.inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder(false) instanceof Gui g)) {
            return;
        }
        e.setCancelled(true);
        if (e.getClickedInventory() == g.inv && (e.isLeftClick() || e.isRightClick())) {
            Consumer<Boolean> act = g.acts.get(e.getSlot());
            if (act != null) {
                boolean shift = e.isShiftClick();
                getServer().getScheduler().runTask(this, () -> {
                    if (e.getWhoClicked() instanceof Player p && p.isOnline() && p.getOpenInventory().getTopInventory() == g.inv) {
                        act.accept(shift);
                    }
                });
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder(false) instanceof Gui) {
            e.setCancelled(true);
        }
    }

    // ---------- 指令 ----------

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String [] a) {
        if (!cmd.getName().equals("sgtaoyuan")) {
            if (s instanceof Player p) {
                if (cmd.getName().equals("gongjian")) {
                    openProject(p);
                } else {
                    openKitchen(p);
                }
            }
            return true;
        }
        String sub = a.length == 0 ? "" : a[0];
        try {
            switch (sub) {
                case "start" -> {
                    project.start();
                    say(s, "&a开工，工地正在铺");
                }
                case "status" -> {
                    say(s, "&f" + project.name() + "：开工 " + project.open() + "，完工 " + project.finished() + "，厨房 " + kitchen.open() + "，施工中 " + builder.busy());
                    project.packs().values().forEach(p -> say(s, "&7" + p.name + " " + (int) (p.progress() * 100) + "% " + p.have + "，" + p.credit.size() + " 人"));
                }
                case "reload" -> {
                    if (dirty) {
                        saveNow();
                    }
                    reloadConfig();
                    loadDishes();
                    project.load();
                    say(s, "&a已重新读取 config.yml");
                }
                case "undo" -> { // undo <期> <截>：把那一截拆回原样，只在盖错时用，从最后一截往前拆
                    boolean ok = builder.undo(a[1], Integer.parseInt(a[2]), world(), () -> say(s, "&a拆完了"));
                    say(s, ok ? "&e正在拆" : "&c没有这一截的备份");
                }
                case "give" -> { // give <玩家> <good:作物|dish:菜> [数量]
                    Player p = Bukkit.getPlayerExact(a[1]);
                    int n = a.length > 3 ? Math.clamp(Integer.parseInt(a[3]), 1, 64) : 1;
                    Dish d = a[2].startsWith("dish:") ? dishes.get(a[2].substring(5)) : null;
                    if (p == null || d == null && !a[2].startsWith("good:")) {
                        say(s, "&c/sgtaoyuan give <玩家> <good:作物|dish:菜> [数量]");
                    } else {
                        items.give(p, d != null ? items.dish(d, Math.min(n, 16)) : items.goodCrop(Material.valueOf(a[2].substring(5)), n));
                        say(s, "&a已给");
                    }
                }
                default -> say(s, "&e/sgtaoyuan start|status|reload|undo <期> <截>|give <玩家> <物品> [数量]");
            }
        } catch (IOException | RuntimeException e) {
            say(s, "&c没做成：" + e.getMessage());
            getLogger().log(Level.WARNING, "指令出错", e);
        }
        return true;
    }

    private static void say(CommandSender s, String t) {
        s.sendMessage(Text.c(t));
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String [] a) {
        return cmd.getName().equals("sgtaoyuan") && a.length == 1 ? List.of("start", "status", "reload", "undo", "give") : a.length == 2 ? null : List.of();
    }
}
