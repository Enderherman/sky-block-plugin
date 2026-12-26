package pw.mc1800.sg.rpg;

import io.lumine.mythic.bukkit.MythicBukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import pw.mc1800.sg.yaml.SafeYaml;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;

/** 宝石：配置、物品、镶在装备上的记录、属性合计、发放。界面在 GemMenu。没有 gems.yml 的区整个不开。 */
final class Gems implements Listener {

    static final int MAX_LEVEL = 3;

    /** 界面里「宝石从哪来」的说明，gems.yml 没写 info-lore 时用。各区来源不同，别的区自己写。 */
    private static final List<String> INFO_LORE = List.of(
            "&7资源世界的精英、遗迹宝箱、空投、陨石", "&7每天做完全部委托、每晚钓鱼大赛", "&7杀戮尖塔不出宝石，出合成要的材料",
            "", "&7宝石不绑定，可以上架拍卖",
            "&7镶上去的宝石，装备升级时跟着走，分解时退回来",
            "&7主城、深渊之塔里不生效，打世界 BOSS、打玩家不加伤害");

    /** 宝石物品：「id:等级」。 */
    private static final NamespacedKey GEM = new NamespacedKey("sgrpg", "gem");
    /** 装备或箭上镶的宝石：「id:等级,id:等级」。 */
    private static final NamespacedKey SOCKETS = new NamespacedKey("sgrpg", "gems");

    enum Kind {
        MOB_DAMAGE, ELITE_DAMAGE, HEALTH, SPEED, KILL_HEAL, GUARD_COOLDOWN;

        boolean weapon() {
            return this == MOB_DAMAGE || this == ELITE_DAMAGE;
        }
    }

    record Type(String id, String name, String color, NamespacedKey model, Kind kind, double[] values, double cap, int weight, Set<Integer> tiers) {

        /** 这一级的效果，写在宝石和装备说明上。 */
        String effect(int level) {
            return effect(kind, values[level - 1]);
        }

        static String effect(Kind kind, double v) {
            return switch (kind) {
                case MOB_DAMAGE -> "对怪物伤害 +" + GearItems.pct(v);
                case ELITE_DAMAGE -> "对精英、首领伤害 +" + GearItems.pct(v);
                case HEALTH -> "生命 +" + GearItems.fmt(v) + " 点";
                case SPEED -> "移动速度 +" + GearItems.pct(v);
                case KILL_HEAL -> "打死一只怪回 " + GearItems.fmt(v) + " 点生命";
                case GUARD_COOLDOWN -> "圣佑冷却 -" + GearItems.fmt(v) + " 秒";
            };
        }

        boolean fits(GearCatalog.Piece piece) {
            return (kind.weapon() ? piece.slot().weapon() : piece.slot().armor()) && (tiers.isEmpty() || tiers.contains(piece.tier()));
        }

        String where() {
            return kind.weapon() ? "武器" : tiers.isEmpty() ? "护甲" : "圣光护甲";
        }
    }

    record Gem(Type type, int level) {
        String title() {
            return type.color + type.name + "·" + levelName(level);
        }

        String code() {
            return type.id + ":" + level;
        }
    }

    record Upgrade(int gems, double gold, Map<String, Integer> cost) {
    }

    private final RpgPlugin plugin;
    private final File pendingFile;
    private final YamlConfiguration pending;
    private final Map<String, Type> types = new LinkedHashMap<>();
    private final Map<Integer, Integer> holes = new LinkedHashMap<>();
    private final Map<Integer, Upgrade> upgrades = new LinkedHashMap<>();
    private Set<String> disabledWorlds = Set.of();
    private Pattern elite = Pattern.compile("(?!)");
    private Pattern immune = Pattern.compile("(?!)");
    private double removeGold;
    private String randomItem = "";
    private String chooseItem = "";
    private List<String> infoLore = List.of();
    private boolean enabled;

    Gems(RpgPlugin plugin) {
        this.plugin = plugin;
        this.pendingFile = new File(plugin.getDataFolder(), "gems-pending.yml");
        this.pending = SafeYaml.load(pendingFile, plugin.getLogger());
    }

    List<String> infoLore() {
        return infoLore;
    }

    static String levelName(int level) {
        return switch (level) {
            case 1 -> "一级";
            case 2 -> "二级";
            default -> "三级";
        };
    }

    void load() {
        File f = new File(plugin.getDataFolder(), "gems.yml");
        if (!f.exists()) {
            enabled = false;
            types.clear();
            holes.clear();
            return;
        }
        YamlConfiguration y = new YamlConfiguration();
        try {
            y.load(f);
        } catch (IOException | org.bukkit.configuration.InvalidConfigurationException e) {
            plugin.getLogger().severe("gems.yml 读不出来，宝石保持原来的设置：" + e.getMessage());
            return;
        }
        types.clear();
        holes.clear();
        upgrades.clear();
        ConfigurationSection hs = y.getConfigurationSection("holes");
        if (hs != null) {
            for (String k : hs.getKeys(false)) {
                holes.put(Integer.parseInt(k), Math.clamp(hs.getInt(k), 0, 2));
            }
        }
        disabledWorlds = Set.copyOf(y.getStringList("disabled-worlds"));
        elite = Pattern.compile(y.getString("elite-pattern", "(?!)"));
        immune = Pattern.compile(y.getString("immune-pattern", "(?!)"));
        removeGold = y.getDouble("remove-gold", 10000);
        randomItem = y.getString("random-item", "");
        chooseItem = y.getString("choose-item", "");
        infoLore = y.isList("info-lore") ? y.getStringList("info-lore") : INFO_LORE;
        for (int lv = 2; lv <= MAX_LEVEL; lv++) {
            ConfigurationSection u = y.getConfigurationSection("upgrade." + lv);
            if (u == null) {
                continue;
            }
            Map<String, Integer> cost = new LinkedHashMap<>();
            ConfigurationSection cs = u.getConfigurationSection("cost");
            if (cs != null) {
                for (String k : cs.getKeys(false)) {
                    cost.put(k, cs.getInt(k));
                }
            }
            upgrades.put(lv, new Upgrade(Math.max(1, u.getInt("gems", 3)), u.getDouble("gold", 0), cost));
        }
        ConfigurationSection gs = y.getConfigurationSection("gems");
        if (gs != null) {
            for (String id : gs.getKeys(false)) {
                ConfigurationSection g = gs.getConfigurationSection(id);
                try {
                    List<Double> v = g.getDoubleList("values");
                    if (v.size() != MAX_LEVEL) {
                        throw new IllegalArgumentException("values 要写 " + MAX_LEVEL + " 个数");
                    }
                    types.put(id, new Type(id, g.getString("name", id), g.getString("color", "&f"),
                            NamespacedKey.minecraft(g.getString("model", "echo_shard")), Kind.valueOf(g.getString("kind", "")),
                            v.stream().mapToDouble(Double::doubleValue).toArray(), g.getDouble("cap", Double.MAX_VALUE),
                            Math.max(0, g.getInt("weight", 1)), Set.copyOf(g.getIntegerList("tiers"))));
                } catch (RuntimeException e) {
                    plugin.getLogger().warning("gems.yml gems." + id + " 写错了（" + e.getMessage() + "），已跳过");
                }
            }
        }
        enabled = y.getBoolean("enabled", true) && !types.isEmpty();
        if (!enabled) {
            return;
        }
        for (String id : List.of(randomItem, chooseItem)) {
            if (!id.isEmpty() && !GearItems.mythicExists(id)) {
                plugin.getLogger().warning("gems.yml 用的 " + id + " 在 MythicMobs 物品里找不到");
            }
        }
        plugin.getLogger().info("宝石 " + types.size() + " 种");
    }

    boolean enabled() {
        return enabled;
    }

    Map<String, Type> types() {
        return types;
    }

    Upgrade upgrade(int to) {
        return upgrades.get(to);
    }

    double removeGold() {
        return removeGold;
    }

    int holes(GearCatalog.Piece piece) {
        return enabled && piece != null && (piece.slot().weapon() || piece.slot().armor()) ? holes.getOrDefault(piece.tier(), 0) : 0;
    }

    // ---------- 物品 ----------

    private Gem parse(String code) {
        String[] a = code == null ? new String[0] : code.split(":");
        Type t = a.length == 2 ? types.get(a[0]) : null;
        if (t == null) {
            return null;
        }
        try {
            int lv = Integer.parseInt(a[1]);
            return lv >= 1 && lv <= MAX_LEVEL ? new Gem(t, lv) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    ItemStack item(Gem g, int amount) {
        ItemStack it = new ItemStack(Material.ECHO_SHARD, amount);
        ItemMeta m = it.getItemMeta();
        m.displayName(GearItems.c(g.type.color + "&l" + g.type.name + " &7· &f" + levelName(g.level)));
        List<String> lore = new ArrayList<>(List.of("&f" + g.type.effect(g.level), "&7镶在：&f" + g.type.where()
                + " &7（王者 1 孔，圣光 2 孔）", "&7全身最多：&f" + Type.effect(g.type.kind, g.type.cap)));
        lore.add("&e输入 /dh baoshi 打开宝石台");
        m.lore(GearItems.lines(lore));
        m.setItemModel(g.type.model);
        m.setEnchantmentGlintOverride(g.level == MAX_LEVEL);
        m.getPersistentDataContainer().set(GEM, PersistentDataType.STRING, g.code());
        it.setItemMeta(m);
        return it;
    }

    Gem gemOf(ItemStack it) {
        return it == null || !it.hasItemMeta() ? null
                : parse(it.getItemMeta().getPersistentDataContainer().get(GEM, PersistentDataType.STRING));
    }

    int count(Player p, Gem g) {
        int n = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) {
            if (g.equals(gemOf(it))) {
                n += it.getAmount();
            }
        }
        return n;
    }

    /** 扣掉 n 颗，不够就一颗都不扣并返回 false。 */
    boolean take(Player p, Gem g, int n) {
        if (count(p, g) < n) {
            return false;
        }
        for (int i = 0; i < 36 && n > 0; i++) {
            ItemStack it = p.getInventory().getItem(i);
            if (g.equals(gemOf(it))) {
                int use = Math.min(n, it.getAmount());
                n -= use;
                p.getInventory().setItem(i, use == it.getAmount() ? null : it.asQuantity(it.getAmount() - use));
            }
        }
        return true;
    }

    // ---------- 镶在装备上 ----------

    /** 一个孔一格；配置里已经没有的宝石会跳过。 */
    List<Gem> sockets(PersistentDataContainer pdc) {
        String s = pdc.get(SOCKETS, PersistentDataType.STRING);
        List<Gem> out = new ArrayList<>();
        if (s != null) {
            for (String c : s.split(",")) {
                Gem g = parse(c);
                if (g != null) {
                    out.add(g);
                }
            }
        }
        return out;
    }

    List<Gem> sockets(ItemStack it) {
        return it == null || !it.hasItemMeta() ? List.of() : sockets(it.getItemMeta().getPersistentDataContainer());
    }

    static void setSockets(PersistentDataContainer pdc, List<Gem> gems) {
        if (gems.isEmpty()) {
            pdc.remove(SOCKETS);
        } else {
            pdc.set(SOCKETS, PersistentDataType.STRING, String.join(",", gems.stream().map(Gem::code).toList()));
        }
    }

    /** 原样搬过去（升级装备、射出的箭），不解析，配置临时写错也不会丢。 */
    static void copy(PersistentDataContainer from, PersistentDataContainer to) {
        String s = from.get(SOCKETS, PersistentDataType.STRING);
        if (s != null) {
            to.set(SOCKETS, PersistentDataType.STRING, s);
        }
    }

    /** 有镶嵌记录，但现在认不全（gems.yml 没了或写错了）：这时不许分解，免得宝石跟着没了。 */
    boolean unreadable(ItemStack it) {
        String s = it.getItemMeta().getPersistentDataContainer().get(SOCKETS, PersistentDataType.STRING);
        return s != null && s.split(",").length != sockets(it).size();
    }

    /** 装备说明里的宝石几行。pdc 为空 = 兑换界面里的样品，只写有几个孔。 */
    List<String> describe(GearCatalog.Piece piece, PersistentDataContainer pdc) {
        int n = holes(piece);
        if (n == 0) {
            return List.of();
        }
        if (pdc == null) {
            return List.of("&7宝石孔 &f" + n + " &7个");
        }
        List<String> out = new ArrayList<>();
        List<Gem> in = sockets(pdc);
        for (int i = 0; i < Math.max(n, in.size()); i++) {
            out.add(i < in.size() ? "&f◆ " + in.get(i).title() + " &7" + in.get(i).type.effect(in.get(i).level) : "&8◇ 空的宝石孔 &7/dh baoshi");
        }
        return out;
    }

    // ---------- 属性合计 ----------

    boolean off(Entity where) {
        return !enabled || disabledWorlds.contains(where.getWorld().getName());
    }

    static double sum(List<Gem> gems, Kind kind) {
        double v = 0;
        double cap = 0;
        for (Gem g : gems) {
            if (g.type.kind == kind) {
                v += g.type.values[g.level - 1];
                cap = Math.max(cap, g.type.cap);
            }
        }
        return Math.min(v, cap);
    }

    /** 武器上的宝石对这只怪加多少（和装备加成相加的那部分）。 */
    double damage(List<Gem> gems, Entity victim) {
        double v = sum(gems, Kind.MOB_DAMAGE);
        double e = sum(gems, Kind.ELITE_DAMAGE);
        String type = MythicBukkit.inst().getMobManager().getActiveMob(victim.getUniqueId()).map(am -> am.getMobType()).orElse("");
        if (immune.matcher(type).matches()) {
            return 0;
        }
        return elite.matcher(type).matches() ? v + e : v;
    }

    /** 身上四件自己的护甲合计。这个世界不生效时是 0。 */
    double armor(Player p, Kind kind) {
        if (off(p)) {
            return 0;
        }
        return armorAnywhere(p, kind);
    }

    double armorAnywhere(Player p, Kind kind) {
        List<Gem> all = new ArrayList<>();
        for (ItemStack it : p.getInventory().getArmorContents()) {
            if (enabled && GearItems.ownTier(it, p.getUniqueId()) > 0) {
                all.addAll(sockets(it));
            }
        }
        return sum(all, kind);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKill(EntityDeathEvent e) {
        Player p = e.getEntity().getKiller();
        if (p == null || p.isDead() || e.getEntity() instanceof Player || e.getEntity() instanceof ArmorStand) {
            return;
        }
        double v = armor(p, Kind.KILL_HEAL);
        if (v > 0) {
            p.heal(v, EntityRegainHealthEvent.RegainReason.CUSTOM);
        }
    }

    // ---------- 开未鉴定的宝石 ----------

    private Gem roll() {
        int sum = types.values().stream().mapToInt(Type::weight).sum();
        int r = ThreadLocalRandom.current().nextInt(Math.max(1, sum));
        for (Type t : types.values()) {
            r -= t.weight;
            if (r < 0) {
                return new Gem(t, 1);
            }
        }
        return new Gem(types.values().iterator().next(), 1);
    }

    boolean isChoose(ItemStack it) {
        return !chooseItem.isEmpty() && chooseItem.equals(GearItems.mythicType(it));
    }

    /** 右键：未鉴定的开出一颗，潜行时把手上这叠全开；自选袋打开选择界面。 */
    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent e) {
        if (!enabled || e.getHand() != EquipmentSlot.HAND || !e.getAction().isRightClick()) {
            return;
        }
        Player p = e.getPlayer();
        ItemStack it = p.getInventory().getItemInMainHand();
        String type = GearItems.mythicType(it);
        if (type == null || !type.equals(randomItem) && !type.equals(chooseItem)) {
            return;
        }
        e.setCancelled(true);
        if (type.equals(chooseItem)) {
            plugin.gemMenu().openChoose(p);
            return;
        }
        int n = p.isSneaking() ? it.getAmount() : 1;
        p.getInventory().setItemInMainHand(n == it.getAmount() ? null : it.asQuantity(it.getAmount() - n));
        Map<Gem, Integer> got = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            got.merge(roll(), 1, Integer::sum);
        }
        StringBuilder s = new StringBuilder();
        for (Map.Entry<Gem, Integer> g : got.entrySet()) {
            GearItems.give(p, item(g.getKey(), g.getValue()));
            s.append(s.isEmpty() ? "" : "&7、").append(g.getKey().title()).append(" &f×").append(g.getValue());
        }
        p.sendMessage(GearItems.c("&6[宝石] &f开出了 " + s));
        p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.2f);
        plugin.getLogger().info(p.getName() + " 开宝石 " + codes(got));
    }

    static String codes(Map<Gem, Integer> m) {
        return String.join(" ", m.entrySet().stream().map(x -> x.getKey().code() + "x" + x.getValue()).toList());
    }

    // ---------- 发放：/dh givegem <玩家> <suiji|zixuan|宝石id:等级> [数量]，不在线的先记账，进服再给 ----------

    private ItemStack prize(String what, int n) {
        String mythic = what.equals("suiji") ? randomItem : what.equals("zixuan") ? chooseItem : null;
        if (mythic != null) {
            return MythicBukkit.inst().getItemManager().getItemStack(mythic, n);
        }
        Gem g = parse(what);
        return g == null ? null : item(g, n);
    }

    List<String> prizeIds() {
        List<String> l = new ArrayList<>(List.of("suiji", "zixuan"));
        for (String id : types.keySet()) {
            for (int lv = 1; lv <= MAX_LEVEL; lv++) {
                l.add(id + ":" + lv);
            }
        }
        return l;
    }

    /** 返回给控制台看的结果。 */
    String grant(String name, String what, int n) {
        ItemStack it = enabled ? prize(what, n) : null;
        if (it == null) {
            return "<red>" + (enabled ? "/dh givegem <玩家> <宝石> [数量]，宝石：" + String.join("、", prizeIds()) : "这个区没开宝石");
        }
        Player p = plugin.getServer().getPlayerExact(name);
        if (p != null) {
            GearItems.give(p, it);
            p.sendMessage(GearItems.c("&6[宝石] &f收到 ").append(it.displayName()).append(GearItems.c(" &f×" + n)));
            plugin.getLogger().info("发给 " + name + " 宝石 " + what + " x" + n);
            return "<green>已给 " + name + " " + what + " ×" + n;
        }
        OfflinePlayer op = plugin.getServer().getOfflinePlayerIfCached(name);
        if (op == null) {
            return "<red>没有这个玩家：" + name;
        }
        List<String> l = pending.getStringList(op.getUniqueId().toString());
        l.add(what + " " + n);
        pending.set(op.getUniqueId().toString(), l);
        savePending();
        plugin.getLogger().info(name + " 不在线，宝石 " + what + " x" + n + " 等进服再给");
        return "<green>" + name + " 不在线，进服时补发 " + what + " ×" + n;
    }

    private void savePending() {
        try {
            SafeYaml.save(pending, pendingFile);
        } catch (IOException e) {
            plugin.getLogger().severe("gems-pending.yml 存不了：" + e);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        if (!enabled || !pending.contains(id.toString())) {
            return;
        }
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            Player p = plugin.getServer().getPlayer(id);
            List<String> l = pending.getStringList(id.toString());
            if (p == null || l.isEmpty()) {
                return;
            }
            pending.set(id.toString(), null);
            savePending();
            for (String s : l) {
                String[] a = s.split(" ");
                grant(p.getName(), a[0], Integer.parseInt(a[1]));
            }
        }, 60L);
    }

    // ---------- 宝石不能拿去合成、上铁砧 ----------

    private boolean guarded(ItemStack it) {
        if (it == null || !it.hasItemMeta()) {
            return false;
        }
        if (it.getItemMeta().getPersistentDataContainer().has(GEM)) {
            return true;
        }
        String t = GearItems.mythicType(it);
        return t != null && (t.equals(randomItem) || t.equals(chooseItem));
    }

    private boolean any(ItemStack[] items) {
        for (ItemStack it : items) {
            if (guarded(it)) {
                return true;
            }
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCraft(PrepareItemCraftEvent e) {
        if (any(e.getInventory().getMatrix())) {
            e.getInventory().setResult(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCrafter(CrafterCraftEvent e) {
        if (e.getBlock().getState() instanceof org.bukkit.block.Crafter c && any(c.getInventory().getContents())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAnvil(PrepareAnvilEvent e) {
        if (any(e.getInventory().getContents())) {
            e.setResult(null);
        }
    }
}
