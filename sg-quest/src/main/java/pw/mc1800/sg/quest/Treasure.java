package pw.mc1800.sg.quest;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 藏宝图（treasure.yml）：钓鱼和杀戮尖塔掉残片，四张拼一张图，到资源世界按图找到红叉往下挖，打完守卫开宝箱。
 * 不改动世界方块：红叉是粒子，宝箱是展示实体；守卫和宝箱都不存盘，重启就没了，图还在。
 */
final class Treasure implements Listener {

    private static final NamespacedKey PIECE = new NamespacedKey("sgquest", "treasure_piece");
    private static final NamespacedKey MAP = new NamespacedKey("sgquest", "treasure_map");
    private static final NamespacedKey TIER = new NamespacedKey("sgquest", "treasure_tier");
    private static final NamespacedKey SPOT = new NamespacedKey("sgquest", "treasure_spot");
    private static final NamespacedKey GUARD = new NamespacedKey("sgquest", "treasure_guard");
    private static final NamespacedKey MYTHIC = new NamespacedKey("mythicmobs", "type");
    private static final int TRIES = 24;
    private static final String[] SIDES = {"东", "南", "西", "北"};
    private static final String[] ARROWS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
    private static final String[] COMPASS = {"南", "西南", "西", "西北", "北", "东北", "东", "东南"};

    /** 一种守卫。 */
    private record Guard(EntityType type, int count, double health, double damage, String name) {
        static Guard parse(String s) {
            String[] a = s.trim().split("\\s+", 5);
            EntityType t = EntityType.valueOf(a[0]);
            if (t.getEntityClass() == null || !Mob.class.isAssignableFrom(t.getEntityClass())) {
                throw new IllegalArgumentException(a[0] + " 不能当守卫");
            }
            return new Guard(t, Integer.parseInt(a[1]), Double.parseDouble(a[2]), Double.parseDouble(a[3]), a[4]);
        }
    }

    private record Loot(int weight, Reward reward) {
    }

    /** 一档藏宝图。 */
    private record Tier(String id, String name, int weight, boolean broadcast, List<List<Guard>> waves, Guard captain,
                        long minMoney, long maxMoney, int rolls, long helper, List<Loot> loot) {
    }

    /** 正在打的一场。 */
    private static final class Hunt {
        UUID owner;
        String map;
        Tier tier;
        Location center;
        int wave;
        final Set<UUID> alive = new HashSet<>();
        int waveSize;
        /** 每个人（含主人）打掉守卫多少血，帮手奖按它算 */
        final Map<UUID, Double> damage = new HashMap<>();
        BossBar bar;
        final Set<UUID> viewers = new HashSet<>();
        long deadline;
        long awaySince;
        /** 打赢了，等开箱 */
        boolean won;
        final List<Entity> props = new ArrayList<>();
        long money;
        final List<Reward> loot = new ArrayList<>();
    }

    private final QuestPlugin pl;
    private YamlConfiguration cfg = new YamlConfiguration();
    private boolean on;
    private final Map<String, Tier> tiers = new LinkedHashMap<>();
    private final Map<UUID, Hunt> hunts = new HashMap<>();
    private final Map<UUID, BossBar> guides = new HashMap<>();
    private final Map<String, Integer> digs = new HashMap<>();
    private final Set<UUID> locating = new HashSet<>();

    Treasure(QuestPlugin pl) {
        this.pl = pl;
        reload();
    }

    // ------------------------------------------------------------------ 配置

    void reload() {
        File f = new File(pl.getDataFolder(), "treasure.yml");
        on = f.exists();
        tiers.clear();
        if (!on) {
            return;
        }
        cfg = YamlConfiguration.loadConfiguration(f);
        ConfigurationSection root = cfg.getConfigurationSection("tiers");
        if (root != null) {
            for (String id : root.getKeys(false)) {
                try {
                    tiers.put(id, tier(id, root.getConfigurationSection(id)));
                } catch (RuntimeException e) {
                    pl.getLogger().warning("treasure.yml 的 " + id + " 写错了，已跳过：" + e.getMessage());
                }
            }
        }
        on = !tiers.isEmpty();
    }

    private static Tier tier(String id, ConfigurationSection s) {
        List<List<Guard>> waves = new ArrayList<>();
        for (Object o : s.getList("waves", List.of())) {
            List<Guard> w = new ArrayList<>();
            for (Object g : (List<?>) o) {
                w.add(Guard.parse(String.valueOf(g)));
            }
            waves.add(w);
        }
        if (waves.isEmpty()) {
            throw new IllegalArgumentException("waves 不能为空");
        }
        List<Loot> loot = new ArrayList<>();
        for (Map<?, ?> m : s.getMapList("loot")) {
            YamlConfiguration y = new YamlConfiguration();
            m.forEach((k, v) -> y.set(String.valueOf(k), v));
            loot.add(new Loot(Math.max(1, y.getInt("weight", 1)), new Reward(y)));
        }
        List<Long> money = s.getLongList("money");
        long lo = money.isEmpty() ? 0 : money.getFirst();
        return new Tier(id, s.getString("name", id), Math.max(1, s.getInt("weight", 1)), s.getBoolean("broadcast"), waves,
                s.contains("captain") ? Guard.parse(s.getString("captain")) : null, lo, money.size() > 1 ? Math.max(lo, money.get(1)) : lo,
                s.getInt("rolls", 1), s.getLong("helper"), loot);
    }

    boolean enabled() {
        return on;
    }

    String summary() {
        return on ? "藏宝图 " + tiers.size() + " 档" : "藏宝图 关";
    }

    private String world() {
        return cfg.getString("hunt.world", "ziyuan");
    }

    // ------------------------------------------------------------------ 物品

    private static ItemStack piece(int side, int amount) {
        // 用旗帜图案当底：长得像图纸，村民不收、合成用不掉
        ItemStack it = Text.icon(Material.GLOBE_BANNER_PATTERN, "&e藏宝图残片 · " + SIDES[side], List.of(
                "&f东、南、西、北各一张，能拼成一张藏宝图", "&7右键打开拼图，也可以和别人换"), false);
        ItemMeta m = it.getItemMeta();
        m.getPersistentDataContainer().set(PIECE, PersistentDataType.INTEGER, side);
        m.setMaxStackSize(64);
        it.setItemMeta(m);
        it.setAmount(amount);
        return it;
    }

    private static ItemStack map(Tier t) {
        ItemStack it = Text.icon(Material.MAP, t.name, List.of("&f到资源世界里拿着它右键，看清宝藏在哪", "&f走到红叉那里往下挖",
                "&c会有守卫冒出来，可以叫朋友一起打", "&7没打过可以重来，图不会丢"), !t.id.equals("common"));
        ItemMeta m = it.getItemMeta();
        m.getPersistentDataContainer().set(MAP, PersistentDataType.STRING, UUID.randomUUID().toString());
        m.getPersistentDataContainer().set(TIER, PersistentDataType.STRING, t.id);
        m.setMaxStackSize(1);
        it.setItemMeta(m);
        return it;
    }

    private static int side(ItemStack it) {
        if (it == null || !it.hasItemMeta()) {
            return -1;
        }
        Integer i = it.getItemMeta().getPersistentDataContainer().get(PIECE, PersistentDataType.INTEGER);
        return i == null || i < 0 || i > 3 ? -1 : i;
    }

    private static String tag(ItemStack it, NamespacedKey k) {
        return it == null || !it.hasItemMeta() ? null : it.getItemMeta().getPersistentDataContainer().get(k, PersistentDataType.STRING);
    }

    private static int[] pieces(Player p) {
        int[] n = new int[4];
        for (ItemStack it : p.getInventory().getStorageContents()) {
            int s = side(it);
            if (s >= 0) {
                n[s] += it.getAmount();
            }
        }
        return n;
    }

    private static void take(Player p, int side, int amount) {
        ItemStack[] c = p.getInventory().getStorageContents();
        for (int i = 0; i < c.length && amount > 0; i++) {
            if (side(c[i]) == side) {
                int k = Math.min(amount, c[i].getAmount());
                amount -= k;
                c[i].setAmount(c[i].getAmount() - k);
                p.getInventory().setItem(i, c[i].getAmount() > 0 ? c[i] : null);
            }
        }
    }

    private static void give(Player p, ItemStack it) {
        for (ItemStack left : p.getInventory().addItem(it).values()) {
            p.getWorld().dropItemNaturally(p.getLocation(), left);
        }
    }

    // ------------------------------------------------------------------ 残片掉落

    /** 今天捡了几张，过了软上限几率变 1/4。 */
    private void roll(Player p, double chance, String from) {
        if (!on || chance <= 0) {
            return;
        }
        String day = LocalDate.now(ZoneId.of(cfg.getString("zone", "Asia/Shanghai"))).toString();
        if (!day.equals(pl.state.getString("treasure.day"))) {
            pl.state.set("treasure.day", day);
            pl.state.set("treasure.today", null);
        }
        String path = "treasure.today." + p.getUniqueId();
        int today = pl.state.getInt(path);
        if (today >= cfg.getInt("pieces.soft-cap", 8)) {
            chance /= 4;
        }
        if (ThreadLocalRandom.current().nextDouble() >= chance) {
            return;
        }
        pl.state.set(path, today + 1);
        int s = ThreadLocalRandom.current().nextInt(4);
        give(p, piece(s, 1));
        p.sendMessage(click("&6[藏宝图] &f" + from + "一张 &e残片 · " + SIDES[s] + "&f！ &a&l[点我拼图]", "/cangbaotu"));
        p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 1f, 1.2f);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent e) {
        if (e.getState() == PlayerFishEvent.State.CAUGHT_FISH) {
            roll(e.getPlayer(), cfg.getDouble("pieces.fishing-chance"), "鱼钩上还挂着");
        }
    }

    private static Component click(String s, String cmd) {
        return Text.c(s).clickEvent(ClickEvent.runCommand(cmd)).hoverEvent(HoverEvent.showText(Text.c("&f打开藏宝图")));
    }

    // ------------------------------------------------------------------ 看图、指路

    @EventHandler(priority = EventPriority.LOW)
    public void onUse(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        ItemStack it = e.getItem();
        if (side(it) >= 0) {
            e.setCancelled(true);
            open(e.getPlayer());
        } else if (tag(it, MAP) != null) {
            e.setCancelled(true);
            if (on) {
                read(e.getPlayer(), it, e.getHand());
            }
        }
    }

    private void read(Player p, ItemStack it, EquipmentSlot hand) {
        Hunt h = hunts.get(p.getUniqueId());
        if (h != null && h.won) {
            openChest(p, h);   // 宝箱点不到时的后路
            return;
        }
        Tier t = tiers.get(tag(it, TIER));
        if (t == null || used(tag(it, MAP))) {
            p.sendMessage(Text.c("&c这张图已经没用了，宝藏早被挖走了。"));
            return;
        }
        if (!p.getWorld().getName().equals(world())) {
            p.sendMessage(Text.c("&6[藏宝图] &f图上画的是&e资源世界&f，到那边再拿出来看。"));
            return;
        }
        int[] s = spot(it);
        if (s != null) {
            p.sendMessage(Text.c("&6[藏宝图] &f宝藏在 &eX " + s[0] + "  Z " + s[1] + "&f，拿着图屏幕上方会指路。到了红叉那里往下挖。"));
            return;
        }
        if (!locating.add(p.getUniqueId())) {
            return;
        }
        p.sendMessage(Text.c("&6[藏宝图] &7对照着周围的山和水，慢慢看……"));
        locate(p, tag(it, MAP), TRIES);
    }

    /** 在附近随便挑个地方，不要水面、岩浆、树顶。 */
    private void locate(Player p, String id, int tries) {
        World w = p.getWorld();
        List<Integer> d = cfg.getIntegerList("hunt.distance");
        int lo = d.isEmpty() ? 300 : d.getFirst();
        int hi = d.size() > 1 ? Math.max(lo + 1, d.get(1)) : lo + 1;
        var rnd = ThreadLocalRandom.current();
        double a = rnd.nextDouble(Math.PI * 2);
        int far = hi + hi * (TRIES - tries) / TRIES;   // 老是碰到水就往远处找，最多两倍
        double r = rnd.nextInt(lo, far);
        int x = p.getLocation().getBlockX() + (int) (Math.cos(a) * r);
        int z = p.getLocation().getBlockZ() + (int) (Math.sin(a) * r);
        if (!w.getWorldBorder().isInside(new Location(w, x, 64, z))) {
            next(p, w, id, tries);
            return;
        }
        w.getChunkAtAsync(x >> 4, z >> 4).thenAccept(c -> Bukkit.getScheduler().runTask(pl, () -> {
            Block b = w.getHighestBlockAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
            if (!b.getType().isSolid() || Tag.LOGS.isTagged(b.getType()) || Tag.ICE.isTagged(b.getType()) || b.getY() < w.getSeaLevel() - 2) {
                next(p, w, id, tries);
                return;
            }
            locating.remove(p.getUniqueId());
            ItemStack[] inv = p.getInventory().getContents();
            for (int i = 0; i < inv.length; i++) {
                if (id.equals(tag(inv[i], MAP))) {
                    ItemMeta m = inv[i].getItemMeta();
                    m.getPersistentDataContainer().set(SPOT, PersistentDataType.STRING, x + "," + z);
                    List<Component> lore = new ArrayList<>(m.hasLore() ? m.lore() : List.of());
                    lore.add(Text.c("&e红叉：X " + x + "  Z " + z));
                    m.lore(lore);
                    inv[i].setItemMeta(m);
                    p.getInventory().setItem(i, inv[i]);
                    p.sendMessage(Text.c("&6[藏宝图] &f看出来了！宝藏在 &eX " + x + "  Z " + z + "&f，离你约 " + (int) r + " 格。拿着图，屏幕上方会指路。"));
                    p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 1f, 0.8f);
                    return;
                }
            }
        }));
    }

    private void next(Player p, World w, String id, int tries) {
        if (tries > 1 && p.isOnline() && p.getWorld().equals(w)) {
            locate(p, id, tries - 1);
        } else {
            locating.remove(p.getUniqueId());
            p.sendMessage(Text.c("&6[藏宝图] &f周围全是水，跟图上对不上。往陆地走一段再看。"));
        }
    }

    private static int[] spot(ItemStack it) {
        String s = tag(it, SPOT);
        if (s == null) {
            return null;
        }
        String[] a = s.split(",");
        return new int[]{Integer.parseInt(a[0]), Integer.parseInt(a[1])};
    }

    private static Location surface(World w, int x, int z) {
        return w.getHighestBlockAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES).getLocation().add(0.5, 1, 0.5);
    }

    /** 每半秒：给拿着图的人指路，管正在打的。 */
    void tick() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            guide(p);
        }
        for (Hunt h : new ArrayList<>(hunts.values())) {
            run(h);
        }
    }

    private void guide(Player p) {
        ItemStack it = p.getInventory().getItemInMainHand();
        if (tag(it, SPOT) == null) {
            it = p.getInventory().getItemInOffHand();
        }
        int[] s = on && !hunts.containsKey(p.getUniqueId()) && p.getWorld().getName().equals(world()) ? spot(it) : null;
        if (s == null || used(tag(it, MAP))) {
            BossBar b = guides.remove(p.getUniqueId());
            if (b != null) {
                p.hideBossBar(b);
            }
            return;
        }
        Location l = p.getLocation();
        double dx = s[0] + 0.5 - l.getX();
        double dz = s[1] + 0.5 - l.getZ();
        double dist = Math.sqrt(dx * dx + dz * dz);
        double yaw = Math.toDegrees(Math.atan2(-dx, dz));   // 0 = 南，90 = 西
        String dir = COMPASS[(int) Math.floorMod(Math.round(yaw / 45), 8L)];
        String arrow = ARROWS[(int) Math.floorMod(Math.round((yaw - l.getYaw()) / 45), 8L)];
        String text;
        if (dist > 12) {
            text = "&6藏宝图 &e&l" + arrow + " &f" + dir + "方 &e" + (int) dist + " &f格";
        } else {
            int need = cfg.getInt("hunt.digs", 3);
            text = "&6藏宝图 &c✘ &f就在这里，往下挖！ &e" + digs.getOrDefault(tag(it, MAP), 0) + "/" + need;
        }
        BossBar b = guides.computeIfAbsent(p.getUniqueId(), k -> {
            BossBar n = BossBar.bossBar(Component.empty(), 1f, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);
            p.showBossBar(n);
            return n;
        });
        b.name(Text.c(text));
        b.progress((float) Math.max(0, Math.min(1, 1 - dist / 700)));
        if (dist < 40) {
            cross(p, surface(p.getWorld(), s[0], s[1]));
        }
    }

    private static void cross(Player p, Location c) {
        Particle.DustOptions red = new Particle.DustOptions(Color.fromRGB(0xE02020), 1.6f);
        for (double d = -1.2; d <= 1.21; d += 0.3) {
            p.spawnParticle(Particle.DUST, c.getX() + d, c.getY() + 0.15, c.getZ() + d, 1, 0, 0, 0, 0, red, true);
            p.spawnParticle(Particle.DUST, c.getX() + d, c.getY() + 0.15, c.getZ() - d, 1, 0, 0, 0, 0, red, true);
        }
    }

    // ------------------------------------------------------------------ 挖

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDig(BlockBreakEvent e) {
        Player p = e.getPlayer();
        Block b = e.getBlock();
        if (!on || !b.getWorld().getName().equals(world()) || hunts.containsKey(p.getUniqueId()) || !b.getType().isSolid()) {
            return;
        }
        for (ItemStack it : p.getInventory().getContents()) {
            int[] s = spot(it);
            if (s == null || Math.abs(s[0] - b.getX()) > 2 || Math.abs(s[1] - b.getZ()) > 2) {
                continue;
            }
            String id = tag(it, MAP);
            Tier t = tiers.get(tag(it, TIER));
            if (t == null || used(id) || Math.abs(surface(b.getWorld(), s[0], s[1]).getY() - b.getY()) > 8) {
                continue;
            }
            int n = digs.merge(id, 1, Integer::sum);
            if (n < cfg.getInt("hunt.digs", 3)) {
                p.playSound(b.getLocation(), Sound.BLOCK_ROOTED_DIRT_BREAK, 1f, 0.7f);
                return;
            }
            digs.remove(id);
            start(p, t, id, surface(b.getWorld(), s[0], s[1]));
            return;
        }
    }

    // ------------------------------------------------------------------ 守卫

    private void start(Player p, Tier t, String id, Location c) {
        Hunt h = new Hunt();
        h.owner = p.getUniqueId();
        h.map = id;
        h.tier = t;
        h.center = c;
        h.deadline = System.currentTimeMillis() + cfg.getLong("hunt.time-limit", 360) * 1000;
        h.bar = BossBar.bossBar(Component.empty(), 1f, BossBar.Color.RED, BossBar.Overlay.NOTCHED_10);
        hunts.put(h.owner, h);
        p.sendMessage(Text.c("&6[藏宝图] &f铲子碰到了硬东西……&c地底下有动静！"));
        c.getWorld().playSound(c, Sound.ENTITY_WITHER_SPAWN, 0.6f, 1.4f);
        if (t.broadcast) {
            QuestPlugin.broadcast("&6[藏宝图] &e" + p.getName() + " &f在资源世界 &eX " + c.getBlockX() + " Z " + c.getBlockZ()
                    + " &f挖到了" + t.name + "&f的宝藏，守卫很凶，快去帮忙！帮忙打的人也有金币。");
        }
        wave(h);
    }

    private void wave(Hunt h) {
        List<Guard> l = new ArrayList<>(h.tier.waves.get(h.wave));
        boolean last = h.wave == h.tier.waves.size() - 1;
        if (last && h.tier.captain != null) {
            l.add(h.tier.captain);
        }
        h.alive.clear();
        Player p = Bukkit.getPlayer(h.owner);
        for (Guard g : l) {
            for (int i = 0; i < g.count; i++) {
                Mob m = spawn(h, g, g == h.tier.captain);
                if (m != null) {
                    h.alive.add(m.getUniqueId());
                    if (p != null) {
                        m.setTarget(p);
                    }
                }
            }
        }
        h.waveSize = Math.max(1, h.alive.size());
        h.center.getWorld().playSound(h.center, Sound.ENTITY_ZOMBIE_VILLAGER_CURE, 0.5f, 0.6f);
    }

    private Mob spawn(Hunt h, Guard g, boolean captain) {
        var rnd = ThreadLocalRandom.current();
        World w = h.center.getWorld();
        Location at = h.center;
        for (int i = 0; i < 12; i++) {
            double a = rnd.nextDouble(Math.PI * 2);
            double r = rnd.nextDouble(4, 8);
            Location l = surface(w, (int) Math.floor(h.center.getX() + Math.cos(a) * r), (int) Math.floor(h.center.getZ() + Math.sin(a) * r));
            if (Math.abs(l.getY() - h.center.getY()) <= 5 && l.getBlock().getRelative(BlockFace.DOWN).getType().isSolid()) {
                at = l;
                break;
            }
        }
        Entity e = w.spawn(at, g.type.getEntityClass(), x -> {
            Mob m = (Mob) x;
            m.getPersistentDataContainer().set(GUARD, PersistentDataType.STRING, h.owner.toString());
            m.setPersistent(false);
            m.setRemoveWhenFarAway(false);
            m.setCanPickupItems(false);
            m.customName(Text.c(g.name));
            m.setCustomNameVisible(true);
            if (m instanceof Ageable ag) {
                ag.setAdult();
            }
            set(m, Attribute.MAX_HEALTH, g.health);
            m.setHealth(g.health);
            set(m, Attribute.ATTACK_DAMAGE, g.damage);
            set(m, Attribute.FOLLOW_RANGE, 48);
            set(m, Attribute.SPAWN_REINFORCEMENTS, 0);
            if (captain) {
                set(m, Attribute.KNOCKBACK_RESISTANCE, 0.8);
                set(m, Attribute.SCALE, 1.35);
                m.setGlowing(true);
            }
            var eq = m.getEquipment();
            // 拿自带的武器，掉落全关
            for (EquipmentSlot s : new EquipmentSlot[]{EquipmentSlot.HAND, EquipmentSlot.OFF_HAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                eq.setDropChance(s, 0f);
            }
        });
        if (!e.isValid()) {
            return null;
        }
        w.spawnParticle(Particle.SOUL, at, 20, 0.4, 0.6, 0.4, 0.03);
        return (Mob) e;
    }

    private static void set(LivingEntity m, Attribute a, double v) {
        AttributeInstance i = m.getAttribute(a);
        if (i != null) {
            i.setBaseValue(v);
        }
    }

    private void run(Hunt h) {
        long now = System.currentTimeMillis();
        Player p = Bukkit.getPlayer(h.owner);
        if (h.won) {
            if (now > h.deadline || p == null) {
                deliver(h);
            } else {
                h.center.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, h.center.clone().add(0, 0.8, 0), 4, 0.5, 0.4, 0.5);
            }
            return;
        }
        boolean here = p != null && !p.isDead() && p.getWorld().equals(h.center.getWorld()) && p.getLocation().distanceSquared(h.center) < 48 * 48;
        if (here) {
            h.awaySince = 0;
        } else if (h.awaySince == 0) {
            h.awaySince = now;
        }
        if (now > h.deadline) {
            fail(h, "时间到了，守卫又钻回了地下。");
            return;
        }
        if (h.awaySince > 0 && now - h.awaySince > cfg.getLong("hunt.leave-seconds", 90) * 1000) {
            fail(h, "你离开太久，守卫又钻回了地下。");
            return;
        }
        // 掉进虚空、被清理的也算没了；区块没加载时先不动
        if (h.center.getWorld().isChunkLoaded(h.center.getBlockX() >> 4, h.center.getBlockZ() >> 4)) {
            h.alive.removeIf(id -> {
                Entity e = Bukkit.getEntity(id);
                if (e instanceof Mob m && m.isValid()) {
                    if (m.getLocation().distanceSquared(h.center) > 40 * 40) {
                        m.teleport(h.center);
                    } else if (m.getTarget() == null && here) {
                        m.setTarget(p);
                    }
                    return false;
                }
                return here;   // 人在旁边、区块开着，实体却没了
            });
        }
        if (h.alive.isEmpty()) {
            h.wave++;
            if (h.wave >= h.tier.waves.size()) {
                win(h, p);
                return;
            }
            wave(h);
        }
        h.bar.name(Text.c("&c守陵军 &f第 &e" + (h.wave + 1) + "/" + h.tier.waves.size() + " &f波 &7| &f还剩 &e" + h.alive.size()
                + " &f个 &7| &f" + Text.dur(h.deadline - now)));
        h.bar.progress(Math.max(0f, Math.min(1f, h.alive.size() / (float) h.waveSize)));
        view(h);
    }

    private void view(Hunt h) {
        for (Player q : Bukkit.getOnlinePlayers()) {
            boolean near = q.getWorld().equals(h.center.getWorld()) && q.getLocation().distanceSquared(h.center) < 48 * 48;
            if (near && h.viewers.add(q.getUniqueId())) {
                q.showBossBar(h.bar);
            } else if (!near && h.viewers.remove(q.getUniqueId())) {
                q.hideBossBar(h.bar);
            }
        }
    }

    private void end(Hunt h) {
        hunts.remove(h.owner);
        for (UUID id : h.alive) {
            Entity e = Bukkit.getEntity(id);
            if (e != null) {
                e.remove();
            }
        }
        h.alive.clear();
        h.props.forEach(Entity::remove);
        hideBar(h);
    }

    private static void hideBar(Hunt h) {
        for (UUID id : h.viewers) {
            Player q = Bukkit.getPlayer(id);
            if (q != null) {
                q.hideBossBar(h.bar);
            }
        }
        h.viewers.clear();
    }

    private void fail(Hunt h, String why) {
        end(h);
        Player p = Bukkit.getPlayer(h.owner);
        if (p != null) {
            p.sendMessage(Text.c("&6[藏宝图] &f" + why + "&a图还在，准备好了再来挖一次。"));
        }
    }

    // ------------------------------------------------------------------ 宝箱

    private void win(Hunt h, Player p) {
        // 先记作废、收走图、定好奖励，之后掉线也不会丢、不会重复领
        markUsed(h.map);
        if (p != null) {
            ItemStack[] c = p.getInventory().getContents();
            for (int i = 0; i < c.length; i++) {
                if (h.map.equals(tag(c[i], MAP))) {
                    p.getInventory().setItem(i, null);
                }
            }
        }
        h.won = true;
        h.deadline = System.currentTimeMillis() + cfg.getLong("hunt.chest-seconds", 180) * 1000;
        var rnd = ThreadLocalRandom.current();
        h.money = h.tier.maxMoney > h.tier.minMoney ? rnd.nextLong(h.tier.minMoney, h.tier.maxMoney + 1) / 100 * 100 : h.tier.minMoney;
        List<Loot> pool = new ArrayList<>(h.tier.loot);
        for (int i = 0; i < h.tier.rolls && !pool.isEmpty(); i++) {
            int k = rnd.nextInt(pool.stream().mapToInt(Loot::weight).sum());
            for (Loot l : pool) {
                k -= l.weight;
                if (k < 0) {
                    h.loot.add(l.reward);
                    pool.remove(l);
                    break;
                }
            }
        }
        hideBar(h);
        Location c = surface(h.center.getWorld(), h.center.getBlockX(), h.center.getBlockZ());
        h.center = c;
        World w = c.getWorld();
        h.props.add(w.spawn(c.clone().add(-0.5, 0, -0.5), BlockDisplay.class, d -> {
            d.setPersistent(false);
            d.setBlock(Material.CHEST.createBlockData());
            d.setGlowing(true);
        }));
        h.props.add(w.spawn(c.clone().add(0, 1.3, 0), TextDisplay.class, d -> {
            d.setPersistent(false);
            d.setBillboard(Display.Billboard.CENTER);
            d.text(Text.c(h.tier.name + "\n&f右键开箱"));
        }));
        h.props.add(w.spawn(c, Interaction.class, d -> {
            d.setPersistent(false);
            d.setInteractionWidth(1.3f);
            d.setInteractionHeight(1.2f);
            d.getPersistentDataContainer().set(GUARD, PersistentDataType.STRING, h.owner.toString());
        }));
        w.playSound(c, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        double need = h.damage.values().stream().mapToDouble(Double::doubleValue).sum() * cfg.getDouble("helper-min-share", 0.1);
        for (Map.Entry<UUID, Double> en : h.damage.entrySet()) {
            Player q = en.getKey().equals(h.owner) ? null : Bukkit.getPlayer(en.getKey());
            if (q == null || h.tier.helper <= 0) {
                continue;
            }
            if (en.getValue() < need) {
                q.sendMessage(Text.c("&6[藏宝图] &7这次出力太少，没有帮手奖金"));
            } else {
                pl.deposit(q, h.tier.helper);
                GuildHook.activity(q, "cangbao", 1);
                q.sendMessage(Text.c("&6[藏宝图] &f帮忙打守卫，分到 &6" + Text.num(h.tier.helper) + " &f金币"));
            }
        }
        if (p != null) {
            p.sendMessage(Text.c("&6[藏宝图] &a守卫都倒下了！&f右键地上的宝箱。"));
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onChest(PlayerInteractEntityEvent e) {
        if (!(e.getRightClicked() instanceof Interaction i)) {
            return;
        }
        String owner = i.getPersistentDataContainer().get(GUARD, PersistentDataType.STRING);
        if (owner == null) {
            return;
        }
        e.setCancelled(true);
        Hunt h = hunts.get(UUID.fromString(owner));
        if (h == null || !h.won) {
            i.remove();
        } else if (!e.getPlayer().getUniqueId().equals(h.owner)) {
            e.getPlayer().sendMessage(Text.c("&c这是别人挖出来的宝箱"));
        } else {
            openChest(e.getPlayer(), h);
        }
    }

    private void openChest(Player p, Hunt h) {
        Location c = h.center;
        c.getWorld().playSound(c, Sound.BLOCK_CHEST_OPEN, 1f, 1f);
        c.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, c.clone().add(0, 1, 0), 60, 0.4, 0.5, 0.4, 0.3);
        deliver(h);
        p.playSound(c, Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
    }

    /** 发奖。人不在线时金币照发，物品等上线再给。 */
    private void deliver(Hunt h) {
        end(h);
        var op = Bukkit.getOfflinePlayer(h.owner);
        Player p = op.getPlayer();
        if (p != null) {
            pl.deposit(p, h.money);
            GuildHook.activity(p, "cangbao", 1);
            Component msg = Text.c("&6[藏宝图] &f宝箱里有：\n&7 · &6" + Text.num(h.money) + " 金币");
            for (Reward r : h.loot) {
                for (Component l : r.lines) {
                    msg = msg.append(Component.newline()).append(l);
                }
            }
            p.sendMessage(msg);
        } else {
            pl.depositOffline(op, h.money);
        }
        for (Reward r : h.loot) {
            r.giveOffline(pl, op);
        }
        String path = "treasure.found." + h.owner;
        pl.state.set(path + ".name", op.getName());
        pl.state.set(path + ".count", pl.state.getInt(path + ".count") + 1);
        pl.saveState();
    }

    private boolean used(String id) {
        return id == null || pl.state.getStringList("treasure.used").contains(id);
    }

    private void markUsed(String id) {
        List<String> l = new ArrayList<>(pl.state.getStringList("treasure.used"));
        l.add(id);
        while (l.size() > 500) {
            l.removeFirst();
        }
        pl.state.set("treasure.used", l);
        pl.saveState();
    }

    // ------------------------------------------------------------------ 其它事件

    private Hunt huntOf(Entity e) {
        String o = e.getPersistentDataContainer().get(GUARD, PersistentDataType.STRING);
        return o == null ? null : hunts.get(UUID.fromString(o));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(EntityDeathEvent e) {
        LivingEntity v = e.getEntity();
        if (v.getPersistentDataContainer().has(GUARD)) {
            e.getDrops().clear();
            Hunt h = huntOf(v);
            if (h != null) {
                h.alive.remove(v.getUniqueId());
            }
            return;
        }
        Player p = v.getKiller();
        if (on && p != null && !(v instanceof Player) && cfg.getStringList("pieces.kill-worlds").contains(v.getWorld().getName())) {
            AttributeInstance hp = v.getAttribute(Attribute.MAX_HEALTH);
            String id = v.getPersistentDataContainer().get(MYTHIC, PersistentDataType.STRING);
            String kind = hp != null && hp.getValue() >= cfg.getDouble("pieces.boss-health", 800) ? "boss"
                    : id != null && cfg.getStringList("pieces.elite-ids").stream().anyMatch(id::contains) ? "elite" : "kill";
            roll(p, cfg.getDouble("pieces." + kind + "-chance"), "怪物身上掉出");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        Hunt h = huntOf(e.getEntity());
        if (h == null) {
            return;
        }
        Entity by = e.getDamager() instanceof Projectile pr && pr.getShooter() instanceof Entity s ? s : e.getDamager();
        if (by instanceof Player p && e.getEntity() instanceof LivingEntity v) {
            // 只算实际打掉的血，最后一下溢出的不算
            h.damage.merge(p.getUniqueId(), Math.min(e.getFinalDamage(), v.getHealth()), Double::sum);
        }
    }

    /** 守卫不怕太阳。 */
    @EventHandler(ignoreCancelled = true)
    public void onBurn(EntityCombustEvent e) {
        if (e.getClass() == EntityCombustEvent.class && e.getEntity().getPersistentDataContainer().has(GUARD)) {
            e.setCancelled(true);
        }
    }

    /** 残片和图不能当材料合成掉。 */
    @EventHandler
    public void onCraft(PrepareItemCraftEvent e) {
        for (ItemStack it : e.getInventory().getMatrix()) {
            if (side(it) >= 0 || tag(it, MAP) != null) {
                e.getInventory().setResult(null);
                return;
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        guides.remove(e.getPlayer().getUniqueId());
        locating.remove(e.getPlayer().getUniqueId());
        hunts.values().forEach(h -> h.viewers.remove(e.getPlayer().getUniqueId()));
    }

    void shutdown() {
        for (Hunt h : new ArrayList<>(hunts.values())) {
            if (h.won) {
                deliver(h);
            } else {
                end(h);
            }
        }
    }

    // ------------------------------------------------------------------ 界面、指令

    ItemStack icon(Player p) {
        int[] n = pieces(p);
        return Text.icon(Material.FILLED_MAP, "&6&l藏宝图", List.of("&f钓鱼、杀戮尖塔会掉残片，拼齐四张得一张图",
                "&f到资源世界按图找到红叉，挖出宝藏", "", "&f我的残片：&e" + describe(n), "&e▶ 点击打开"), n[0] > 0 && n[1] > 0 && n[2] > 0 && n[3] > 0);
    }

    private static String describe(int[] n) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            b.append(i > 0 ? "  " : "").append(SIDES[i]).append(" ").append(n[i]);
        }
        return b.toString();
    }

    void open(Player p) {
        if (!on) {
            p.sendMessage(Text.c("&c这个服没有开藏宝图"));
            return;
        }
        QuestPlugin.Holder h = new QuestPlugin.Holder("treasure", "");
        Inventory inv = Bukkit.createInventory(h, 45, Text.c("&8藏宝图"));
        h.inv = inv;
        for (int i = 0; i < 9; i++) {
            inv.setItem(i, Text.icon(Material.YELLOW_STAINED_GLASS_PANE, "&r", List.of(), false));
            inv.setItem(36 + i, Text.icon(Material.YELLOW_STAINED_GLASS_PANE, "&r", List.of(), false));
        }
        int[] n = pieces(p);
        int[] at = {23, 31, 21, 13};   // 东右、南下、西左、北上
        boolean all = true;
        int spare = 0;
        for (int i = 0; i < 4; i++) {
            all &= n[i] > 0;
            spare += Math.max(0, n[i] - 1);
            inv.setItem(at[i], n[i] > 0
                    ? Text.icon(Material.GLOBE_BANNER_PATTERN, "&e残片 · " + SIDES[i], List.of("&f背包里有 &a" + n[i] + " &f张"), true)
                    : Text.icon(Material.GRAY_DYE, "&7残片 · " + SIDES[i], List.of("&c还没有"), false));
        }
        inv.setItem(22, Text.icon(all ? Material.FILLED_MAP : Material.MAP, all ? "&a&l拼成藏宝图" : "&7还拼不起来",
                all ? List.of("&f四张各用掉一张", "&f可能拼出普通、稀有或传说藏宝图", "", "&e▶ 点击拼图") : List.of("&f东、南、西、北各要一张"), all));
        h.slots.put(22, "tr:combine");
        int need = cfg.getInt("pieces.exchange", 3);
        inv.setItem(25, Text.icon(Material.HOPPER, "&b多余的换缺的", List.of("&f每 &e" + need + " &f张多余的残片换 1 张缺的", "&f现在多余：&e" + spare + " &f张",
                "", spare >= need ? "&e▶ 点击兑换" : "&c还不够"), spare >= need));
        h.slots.put(25, "tr:exchange");
        List<String> odds = new ArrayList<>(List.of("&71. 钓鱼、打杀戮尖塔的怪会掉残片，精英掉得多", "&72. 东南西北四张拼成一张图",
                "&73. 到资源世界拿着图右键，宝藏就在几百格内", "&74. 走到红叉往下挖，打完守卫开箱", "",
                "&f每天捡满 " + cfg.getInt("pieces.soft-cap", 8) + " 张残片后，再捡就难多了",
                "&f守卫要在 " + cfg.getLong("hunt.time-limit", 360) / 60 + " 分钟内打完，离开或倒下超过 " + cfg.getLong("hunt.leave-seconds", 90) + " 秒算失败",
                "&f没打过图还在；宝箱 " + cfg.getLong("hunt.chest-seconds", 180) / 60 + " 分钟没开会自动收进背包", "", "&f图分三档："));
        int sum = tiers.values().stream().mapToInt(Tier::weight).sum();
        for (Tier t : tiers.values()) {
            odds.add(t.name + " &7" + t.weight * 100 / sum + "% &f金币 &6" + Text.num(t.minMoney) + "~" + Text.num(t.maxMoney) + " &f加 " + t.rolls + " 样东西");
        }
        odds.add("");
        odds.add("&f帮别人打守卫，伤害占到 " + Math.round(cfg.getDouble("helper-min-share", 0.1) * 100) + "% 以上也能分到金币");
        inv.setItem(4, Text.icon(Material.KNOWLEDGE_BOOK, "&6&l怎么玩", odds, false));
        List<String> top = new ArrayList<>();
        ConfigurationSection f = pl.state.getConfigurationSection("treasure.found");
        if (f != null) {
            f.getKeys(false).stream().sorted((a, b) -> f.getInt(b + ".count") - f.getInt(a + ".count")).limit(8)
                    .forEach(k -> top.add("&e" + (top.size() + 1) + ". &f" + f.getString(k + ".name") + " &7挖出 &a" + f.getInt(k + ".count") + " &7个"));
        }
        inv.setItem(19, Text.icon(Material.GOLDEN_SHOVEL, "&e寻宝榜", top.isEmpty() ? List.of("&7还没人挖到过宝藏") : top, false));
        inv.setItem(36, Text.icon(Material.ARROW, "&f&l返回", List.of(), false));
        h.slots.put(36, "main");
        inv.setItem(44, Text.icon(Material.BARRIER, "&c&l关闭", List.of(), false));
        h.slots.put(44, "close");
        p.openInventory(inv);
    }

    void click(Player p, String act) {
        int[] n = pieces(p);
        if (act.equals("tr:combine")) {
            for (int c : n) {
                if (c == 0) {
                    p.sendMessage(Text.c("&c还缺残片：" + describe(n)));
                    return;
                }
            }
            for (int i = 0; i < 4; i++) {
                take(p, i, 1);
            }
            Tier t = draw();
            give(p, map(t));
            p.sendMessage(Text.c("&6[藏宝图] &f拼成了一张" + t.name + "&f！到资源世界拿着它右键。"));
            p.playSound(p.getLocation(), Sound.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 1f, 1f);
            if (t.broadcast) {
                QuestPlugin.broadcast("&6[藏宝图] &e" + p.getName() + " &f拼出了一张" + t.name + "&f！");
            }
        } else if (act.equals("tr:exchange")) {
            int need = cfg.getInt("pieces.exchange", 3);
            int spare = 0;
            int least = 0;
            for (int i = 0; i < 4; i++) {
                spare += Math.max(0, n[i] - 1);
                if (n[i] < n[least]) {
                    least = i;
                }
            }
            if (spare < need) {
                p.sendMessage(Text.c("&c多余的残片不够 " + need + " 张"));
                return;
            }
            while (need-- > 0) {   // 每次从最多的那种里拿
                int most = 0;
                for (int i = 1; i < 4; i++) {
                    if (n[i] > n[most]) {
                        most = i;
                    }
                }
                n[most]--;
                take(p, most, 1);
            }
            give(p, piece(least, 1));
            p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 1f, 1f);
        }
        open(p);
    }

    private Tier draw() {
        int k = ThreadLocalRandom.current().nextInt(tiers.values().stream().mapToInt(Tier::weight).sum());
        for (Tier t : tiers.values()) {
            k -= t.weight;
            if (k < 0) {
                return t;
            }
        }
        return tiers.values().iterator().next();
    }

    /** /sgquest treasure piece <玩家> [数量] | map <玩家> [档位] */
    String admin(String[] a) {
        Player p = a.length > 2 ? Bukkit.getPlayerExact(a[2]) : null;
        if (!on || p == null) {
            return summary() + "，正在打的 " + hunts.size() + " 场。/sgquest treasure piece <在线玩家> [数量] | map <在线玩家> [" + String.join("|", tiers.keySet()) + "]";
        }
        if (a[1].equals("map")) {
            Tier t = a.length > 3 ? tiers.get(a[3]) : draw();
            if (t == null) {
                return "没有这一档";
            }
            give(p, map(t));
            return "给了 " + p.getName() + " 一张 " + QuestPlugin.strip(t.name);
        }
        int n = a.length > 3 ? Integer.parseInt(a[3]) : 1;
        for (int i = 0; i < n; i++) {
            give(p, piece(ThreadLocalRandom.current().nextInt(4), 1));
        }
        return "给了 " + p.getName() + " " + n + " 张残片";
    }
}
