package pw.mc1800.sg.taoyuan;

import net.kyori.adventure.text.Component;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.Registry;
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
import org.bukkit.event.player.PlayerQuitEvent;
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
    private Season season;
    private Museum museum;
    private Bath bath;
    private final Map<String, Drink> drinks = new LinkedHashMap<>();
    private boolean brewing;
    private boolean aura;
    private Entity foreman;
    private String foremanAt = "";
    private final Map<String, Entity> npcs = new HashMap<>();
    private final Map<String, TextDisplay> boards = new HashMap<>();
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
        loadDrinks();
        project = new Project(this, state);
        kitchen = new Kitchen(this, state);
        season = new Season(this, state);
        museum = new Museum(this, state);
        bath = new Bath(this);
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(kitchen, this);
        aura = getServer().getPluginManager().isPluginEnabled("AuraSkills");
        brewing = getServer().getPluginManager().isPluginEnabled("TheBrewingProject");
        if (brewing) {
            getServer().getPluginManager().registerEvents(new TbpHook(this), this);
        }
        if (aura) {
            getServer().getPluginManager().registerEvents(new AuraHook(this), this);
        }
        task = getServer().getScheduler().runTaskTimer(this, this::second, 40, 20);
        getLogger().info("菜 " + dishes.size() + " 道，酒 " + (brewing ? drinks.size() + " 种" : "没装酿酒插件") + "，这一期：" + project.name() + (project.open() ? "，进度 " + (int) (project.progress() * 100) + "%" : "，还没开工"));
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
        if (foreman != null) {
            foreman.remove();
        }
        npcs.values().forEach(Entity::remove);
        boards.values().forEach(Entity::remove);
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

    private void loadDrinks() {
        drinks.clear();
        ConfigurationSection all = getConfig().getConfigurationSection("drinks");
        for (String id : all == null ? List.<String>of() : List.copyOf(all.getKeys(false))) {
            ConfigurationSection s = all.getConfigurationSection(id);
            try {
                drinks.put(id, new Drink(id, s.getString("name", id), Material.valueOf(s.getString("look")), Buffs.Kind.valueOf(s.getString("kind")),
                        s.getInt("minutes", 30) * 60, s.getLong("value"), s.getStringList("steps")));
            } catch (RuntimeException e) {
                getLogger().warning("酒 " + id + " 写错了，先不上：" + e.getMessage());
            }
        }
    }

    Map<String, Drink> drinks() {
        return drinks;
    }

    /** 装了酿酒插件没有。 */
    boolean brewing() {
        return brewing;
    }

    /** 给 SG-Yu 问的：某一座楼盖好没有。 */
    public boolean opened(String id) {
        return project.opened(id);
    }

    boolean aura() {
        return aura;
    }

    Kitchen kitchen() {
        return kitchen;
    }

    Season season() {
        return season;
    }

    Bath bath() {
        return bath;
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

    /** 某一期自己的工头、进度牌、门口；那一期没写就用总的 points。 */
    Location point(String phase, String name) {
        String own = getConfig().getString("phases." + phase + "." + name, getConfig().getString("extras." + phase + "." + name, ""));
        return own.isEmpty() ? point(name) : location(own);
    }

    Location gate(String phase) {
        return point(phase, "gate");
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
        buffs.nextSecond();
        for (Player p : Bukkit.getOnlinePlayers()) {
            buffs.tick(p);
            bath.tick(p);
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
        if (tick % 60 == 30) {
            try {
                project.schedule();
                season.check();
            } catch (IOException | RuntimeException e) {
                getLogger().log(Level.SEVERE, "下一期或加盖没接上", e);
            }
        }
        if (dirty && tick % 30 == 0) {
            saveNow();
        }
    }

    private void keepEntities() {
        if (project.open()) {
            if (!foremanAt.equals(project.phase()) && foreman != null) { // 换了一期，工头跟着搬过去
                foreman.remove();
                foreman = null;
            }
            foremanAt = project.phase();
            foreman = keepVillager(foreman, point(foremanAt, "foreman"), "&6&l共建工头 &f右键我交材料", Villager.Profession.MASON);
        }
        for (String ph : project.begun()) {
            Location l = point(ph, "display");
            if (l == null || !l.isChunkLoaded()) {
                continue;
            }
            TextDisplay b = boards.get(ph);
            if (b == null || !b.isValid()) {
                b = l.getWorld().spawn(l, TextDisplay.class, d -> {
                    d.setPersistent(false);
                    d.setBillboard(Display.Billboard.VERTICAL);
                    d.setLineWidth(400);
                });
                boards.put(ph, b);
            }
            b.text(project.board(ph));
        }
        keepLabels();
        ConfigurationSection all = getConfig().getConfigurationSection("npcs");
        for (String id : all == null ? List.<String>of() : all.getKeys(false)) {
            ConfigurationSection c = all.getConfigurationSection(id);
            if (project.opened(c.getString("need", ""))) {
                Entity now = keepVillager(npcs.get(id), location(c.getString("at", "")), c.getString("name", id), profession(c.getString("job", "farmer")));
                if (now != null) {
                    npcs.put(id, now);
                }
            }
        }
    }

    private static Villager.Profession profession(String name) {
        Villager.Profession p = Registry.VILLAGER_PROFESSION.get(NamespacedKey.minecraft(name));
        return p == null ? Villager.Profession.NONE : p;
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
    private Entity keepVillager(Entity now, Location l, String name, Villager.Profession job) {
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
        String cmd = npcCommand(e.getRightClicked());
        if (cmd != null) {
            e.setCancelled(true);
            if (e.getHand() == EquipmentSlot.HAND) {
                e.getPlayer().performCommand(cmd);
            }
        }
    }

    /** 右键这个村民等于输入哪条指令；不是我们的村民返回 null。 */
    private String npcCommand(Entity t) {
        if (t.equals(foreman)) {
            return "gongjian";
        }
        for (var n : npcs.entrySet()) {
            if (t.equals(n.getValue())) {
                return getConfig().getString("npcs." + n.getKey() + ".command", "gongjian");
            }
        }
        return null;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onHurt(EntityDamageEvent e) {
        if (npcCommand(e.getEntity()) != null) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        bath.left(e.getPlayer());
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

    /** 从共建菜单进来的几个界面，关闭旁边放一个返回。 */
    private void back(Gui g, int slot, Player p) {
        g.inv.setItem(slot, Text.icon(Material.CHERRY_SAPLING, Text.c("&e返回共建桃花源"), List.of(), false));
        g.acts.put(slot, s -> openProject(p));
    }

    /** 共建桃花源：上面一行是每座楼，盖好的点了就进；下面一行给正在盖的那座交材料。 */
    void openProject(Player p) {
        Gui g = gui(6, "&8共建桃花源");
        closeAct(g, 49, p);
        boolean working = project.open() && !project.finished();
        List<Component> top = new ArrayList<>(List.of(
                Text.c("&f大家一起交材料，把主城的房子一座座盖起来。"),
                Text.c("&f盖好一座，就多一样玩法。"),
                Text.c("")));
        if (working) {
            top.add(Text.c("&f正在盖：&6" + project.name()));
            top.add(Text.c(Text.bar(project.progress()) + " &e" + (int) (project.progress() * 100) + "%"));
        } else {
            top.add(Text.c("&7现在没有在盖的房子，开工会全服通知。"));
        }
        g.inv.setItem(4, Text.icon(Material.CHERRY_SAPLING, Text.c("&d&l共建桃花源"), top, false));
        halls(g, p);
        if (working) {
            var side = Text.icon(Material.ORANGE_STAINED_GLASS_PANE, Text.c("&6&l交材料 · " + project.name()), List.of(
                    Text.c("&f点右边的包，把背包里对得上的都交进去。"),
                    Text.c("&f每交满一个包，房子就多盖好一截。")), false);
            g.inv.setItem(27, side);
            g.inv.setItem(35, side);
            int slot = 29;
            for (Pack pack : project.packs().values()) {
                g.inv.setItem(slot, project.icon(p, pack));
                g.acts.put(slot, s -> {
                    project.donate(p, pack);
                    openProject(p);
                });
                slot++;
            }
            List<Component> lore = new ArrayList<>();
            getConfig().getStringList("reward.text").forEach(t -> lore.add(Text.c(t)));
            g.inv.setItem(40, Text.icon(Material.GOLD_INGOT, Text.c("&e交材料有什么奖励"), lore, false));
        }
        p.openInventory(g.inv);
    }

    /** 每座楼一个按钮，居中排在第二行，最多七座。 */
    private void halls(Gui g, Player p) {
        ConfigurationSection c = getConfig().getConfigurationSection("halls");
        List<String> ids = c == null ? List.of() : c.getKeys(false).stream().limit(7).toList();
        int slot = 13 - ids.size() / 2;
        for (String id : ids) {
            boolean open = project.opened(id);
            String cmd = c.getString(id + ".command", "");
            List<Component> lore = new ArrayList<>();
            c.getStringList(id + ".text").forEach(t -> lore.add(Text.c("&f" + t)));
            lore.add(Text.c("&7在" + c.getString(id + ".where")));
            lore.add(Text.c(""));
            if (!open) {
                project.waiting(id).forEach(t -> lore.add(Text.c(t)));
            } else {
                lore.add(Text.c(cmd.isEmpty() ? "&a已经开张，直接过去就能用" : "&a点击打开 &7/" + cmd));
            }
            Material look = Material.valueOf(c.getString(id + ".icon"));
            g.inv.setItem(slot, Text.icon(open ? look : Material.GRAY_DYE, Text.c((open ? "&6&l" : "&7&l") + c.getString(id + ".name")), lore, open));
            if (open && !cmd.isEmpty()) {
                g.acts.put(slot, s -> p.performCommand(cmd));
            }
            slot++;
        }
    }

    void openKitchen(Player p) {
        if (!kitchen.open()) {
            p.sendMessage(Text.c("&6[食肆] &7食肆还没盖好，大家交齐材料就开张。输入 &a/gongjian &7看看缺什么。"));
            return;
        }
        Gui g = gui(6, "&8桃源食肆");
        closeAct(g, 49, p);
        back(g, 48, p);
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
        List<String> month = season.lines(p);
        if (!month.isEmpty()) {
            g.inv.setItem(0, Text.icon(Material.FIREWORK_ROCKET, Text.c("&d&l本月主题 · " + season.now().getString("name")), month.stream().map(Text::c).toList(), true));
        }
        if (project.opened("jiufang") && brewing) {
            g.inv.setItem(8, Text.icon(Material.BREWING_STAND, Text.c("&6&l酒坊酒单"), List.of(Text.c("&f六种喝的怎么酿，设备怎么搭"), Text.c("&a点击查看")), false));
            g.acts.put(8, shift -> openDrinks(p));
        }
        Meal now = buffs.current(p, Buffs.Slot.DISH);
        g.inv.setItem(4, Text.icon(Material.CAMPFIRE, Text.c("&6&l桃源食肆"), List.of(
                Text.c("&f亲手收成熟的庄稼，偶尔会掉优质作物。"),
                Text.c("&f凑齐材料点一下就能做菜。"),
                Text.c(""),
                Text.c(now == null ? "&7现在没有菜的效果" : "&f正在生效：" + now.name() + " &7还剩 " + Text.minutes(buffs.left(p, Buffs.Slot.DISH)))), false));
        int goal = getConfig().getInt("kitchen.week-goal", 20);
        g.inv.setItem(36, Text.icon(Material.WRITABLE_BOOK, Text.c("&e今日订单"), List.of(
                Text.c("&f每天 " + os.size() + " 张，所有人都一样，每张能交一次。"),
                Text.c("&f这周已交 &e" + Math.min(kitchen.weekCount(p), goal) + "&7/" + goal + "&f，交满送一个 &d自选宝石袋"),
                Text.c("&7每周一重新算")), false));
        p.openInventory(g.inv);
    }

    /** 酒单：六种喝的和三样设备。 */
    void openDrinks(Player p) {
        if (!project.opened("jiufang") || !brewing) {
            p.sendMessage(Text.c("&6[酒坊] &7酒坊还没开张，食肆开张一周后就能酿酒。"));
            return;
        }
        Gui g = gui(5, "&8桃源酒坊");
        closeAct(g, 40, p);
        back(g, 39, p);
        Meal now = buffs.current(p, Buffs.Slot.DRINK);
        g.inv.setItem(4, Text.icon(Material.BREWING_STAND, Text.c("&6&l桃源酒坊"), List.of(
                Text.c("&f在自己家里搭锅、蒸馏器和木桶，慢慢酿。"),
                Text.c("&f用料、时间、木头越准，星星越多，管得越久。"),
                Text.c("&f一道菜加一杯喝的，可以同时生效。"),
                Text.c(""),
                Text.c(now == null ? "&7现在没有喝的效果" : "&f正在生效：" + now.name() + " &7还剩 " + Text.minutes(buffs.left(p, Buffs.Slot.DRINK)))), false));
        int[] slots = {10, 11, 12, 14, 15, 16};
        int i = 0;
        for (Drink d : drinks.values()) {
            if (i < slots.length) {
                List<Component> lore = new ArrayList<>();
                lore.add(Text.c("&f" + effect(d.kind()) + "&7，最好的管 " + Text.minutes(d.seconds())));
                lore.add(Text.c(""));
                d.steps().forEach(t -> lore.add(Text.c("&f" + t)));
                g.inv.setItem(slots[i++], Text.icon(d.look(), Text.c(d.name()), lore, false));
            }
        }
        int at = 29;
        for (Map<?, ?> m : getConfig().getMapList("brew-guide")) {
            List<Component> lore = new ArrayList<>();
            if (m.get("text") instanceof List<?> l) {
                l.forEach(t -> lore.add(Text.c("&f" + t)));
            }
            g.inv.setItem(at, Text.icon(Material.valueOf("" + m.get("icon")), Text.c("&e" + m.get("name")), lore, false));
            at += 2;
        }
        p.openInventory(g.inv);
    }

    void openMuseum(Player p, int page, boolean missing) {
        if (!museum.open()) {
            p.sendMessage(Text.c("&6[珍宝阁] &7珍宝阁还没盖，轮到它的时候会开工。"));
            return;
        }
        List<Material> list = museum.all().stream().filter(m -> !missing || museum.donor(m) == null).toList();
        int pages = Math.max(1, Math.ceilDiv(list.size(), 36));
        int at = Math.clamp(page, 0, pages - 1);
        Gui g = gui(6, "&8万物图鉴 · " + (at + 1) + "/" + pages);
        closeAct(g, 49, p);
        back(g, 48, p);
        for (int i = 0; i < 36 && at * 36 + i < list.size(); i++) {
            g.inv.setItem(9 + i, museum.icon(list.get(at * 36 + i)));
        }
        int lit = museum.lit();
        int all = museum.all().size();
        g.inv.setItem(4, Text.icon(Material.AMETHYST_CLUSTER, Text.c("&6&l万物图鉴"), List.of(
                Text.c("&f每种东西捐一件，全服一起点亮，图鉴上留你的名字。"),
                Text.c(Text.bar((double) lit / all) + " &e" + lit + "&7/" + all),
                Text.c("&f每亮一成，全服技能经验 +50% 一天"),
                Text.c("&f你捐了 &e" + museum.mine(p) + " &f种")), false));
        int ready = museum.ready(p);
        g.inv.setItem(8, Text.icon(ready > 0 ? Material.CHEST : Material.HOPPER, Text.c(ready > 0 ? "&a捐出背包里的 " + ready + " 种新东西" : "&7背包里没有还缺的东西"), List.of(
                Text.c("&f每种只收一件，每件给 &6" + getConfig().getInt("museum.money", 50) + " 金币"),
                Text.c("&f每捐满 " + getConfig().getInt("museum.personal-every", 20) + " 种，再给一张技能经验券"),
                Text.c("&7快捷栏里的不收；附过魔、改过名、用旧了的不收")), ready > 0));
        g.acts.put(8, s -> {
            museum.donate(p);
            openMuseum(p, at, missing);
        });
        g.inv.setItem(47, Text.icon(Material.ARROW, Text.c("&e上一页"), List.of(), false));
        g.acts.put(47, s -> openMuseum(p, at - 1, missing));
        g.inv.setItem(51, Text.icon(Material.ARROW, Text.c("&e下一页"), List.of(), false));
        g.acts.put(51, s -> openMuseum(p, at + 1, missing));
        g.inv.setItem(45, Text.icon(Material.SPYGLASS, Text.c(missing ? "&e看全部" : "&e只看还缺的"), List.of(), false));
        g.acts.put(45, s -> openMuseum(p, 0, !missing));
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
                switch (cmd.getName()) {
                    case "gongjian" -> openProject(p);
                    case "jiufang" -> openDrinks(p);
                    case "zhenbao" -> openMuseum(p, 0, false);
                    default -> openKitchen(p);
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
                    loadDrinks();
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
