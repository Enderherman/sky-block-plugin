package pw.mc1800.sg.rpg;

import dev.aurelium.auraskills.api.AuraSkillsApi;
import dev.aurelium.auraskills.api.skill.Skill;
import dev.aurelium.auraskills.api.skill.Skills;
import dev.aurelium.auraskills.api.user.SkillsUser;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import pw.mc1800.sg.yaml.SafeYaml;

import java.io.File;
import java.io.IOException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 技能经验券：/dh「技能」页用杀戮尖塔战利品换，拿在手里右键选一个技能加经验。
 * 券的经验是实数，不吃经验倍率；受军衔技能上限限制，超过上限的部分不会扣券白费（只扣用得上的张数）。
 * 配置在 skill-tickets.yml，/sgrpg reload 生效。
 */
final class SkillTickets implements Listener {

    static final NamespacedKey KEY = new NamespacedKey("sgrpg", "skill_ticket");
    private static final Locale ZH = Locale.forLanguageTag("zh-CN");
    private static final Map<Skills, Material> ICONS = new LinkedHashMap<>();

    static {
        ICONS.put(Skills.FIGHTING, Material.DIAMOND_SWORD);
        ICONS.put(Skills.ARCHERY, Material.BOW);
        ICONS.put(Skills.DEFENSE, Material.SHIELD);
        ICONS.put(Skills.AGILITY, Material.FEATHER);
        ICONS.put(Skills.MINING, Material.IRON_PICKAXE);
        ICONS.put(Skills.EXCAVATION, Material.IRON_SHOVEL);
        ICONS.put(Skills.FORAGING, Material.IRON_AXE);
        ICONS.put(Skills.FARMING, Material.IRON_HOE);
        ICONS.put(Skills.FISHING, Material.FISHING_ROD);
        ICONS.put(Skills.ALCHEMY, Material.BREWING_STAND);
        ICONS.put(Skills.ENCHANTING, Material.ENCHANTING_TABLE);
        ICONS.put(Skills.ENDURANCE, Material.GOLDEN_CARROT);
        ICONS.put(Skills.SORCERY, Material.BLAZE_ROD);
        ICONS.put(Skills.HEALING, Material.GLISTERING_MELON_SLICE);
        ICONS.put(Skills.FORGING, Material.ANVIL);
    }

    record Ticket(String id, String name, Material material, double xp) {
    }

    /** weekly：每人每周最多换几次，0 = 不限。 */
    record Recipe(String id, int slot, Ticket ticket, int amount, double gold, int weekly, Map<String, Integer> cost) {
    }

    private static final class Holder implements InventoryHolder {
        Inventory inv;
        String using;   // null = 兑换页，否则是正在用的券 id
        final Map<Integer, Recipe> recipes = new HashMap<>();
        final Map<Integer, Skill> skills = new HashMap<>();

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private final RpgPlugin plugin;
    private final Map<String, Ticket> tickets = new LinkedHashMap<>();
    private final List<Recipe> recipes = new ArrayList<>();
    private boolean enabled;
    private final File weeklyFile;
    /** 本周换过几次：玩家 uuid.配方 id = 次数；week = 哪一周。 */
    private final YamlConfiguration weekly;

    SkillTickets(RpgPlugin plugin) {
        this.plugin = plugin;
        this.weeklyFile = new File(plugin.getDataFolder(), "tickets-weekly.yml");
        this.weekly = weeklyFile.exists() ? SafeYaml.load(weeklyFile, plugin.getLogger()) : new YamlConfiguration();
    }

    void load() {
        File f = new File(plugin.getDataFolder(), "skill-tickets.yml");
        if (!f.exists()) {
            plugin.saveResource("skill-tickets.yml", false);
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        tickets.clear();
        recipes.clear();
        enabled = y.getBoolean("enabled", true);
        ConfigurationSection ts = y.getConfigurationSection("tickets");
        if (ts != null) {
            for (String id : ts.getKeys(false)) {
                Material m = Material.matchMaterial(ts.getString(id + ".material", "PAPER"));
                double xp = ts.getDouble(id + ".xp");
                if (m == null || !m.isItem() || xp <= 0) {
                    plugin.getLogger().warning("skill-tickets.yml tickets." + id + " 写错了，已跳过");
                    continue;
                }
                tickets.put(id, new Ticket(id, ts.getString(id + ".name", id), m, xp));
            }
        }
        ConfigurationSection rs = y.getConfigurationSection("recipes");
        if (rs != null) {
            for (String id : rs.getKeys(false)) {
                ConfigurationSection r = rs.getConfigurationSection(id);
                Ticket t = r == null ? null : tickets.get(r.getString("ticket", ""));
                ConfigurationSection cs = r == null ? null : r.getConfigurationSection("cost");
                int slot = r == null ? -1 : r.getInt("slot", -1);
                if (t == null || cs == null || slot < 9 || slot > 44) {
                    plugin.getLogger().warning("skill-tickets.yml recipes." + id + " 写错了，已跳过");
                    continue;
                }
                Map<String, Integer> cost = new LinkedHashMap<>();
                boolean ok = true;
                for (String k : cs.getKeys(false)) {
                    int n = cs.getInt(k);
                    if (n <= 0 || (GearCatalog.vanilla(k) ? GearCatalog.vanillaMaterial(k) == null : !GearItems.mythicExists(k))) {
                        plugin.getLogger().warning("skill-tickets.yml recipes." + id + " 的材料 " + k + " 找不到或数量不对，已跳过这条");
                        ok = false;
                    }
                    cost.put(k, n);
                }
                if (ok && !cost.isEmpty()) {
                    recipes.add(new Recipe(id, slot, t, Math.max(1, r.getInt("amount", 1)), Math.max(0, r.getDouble("gold", 0)),
                            Math.max(0, r.getInt("weekly-limit", 0)), cost));
                }
            }
        }
    }

    int size() {
        return enabled ? recipes.size() : 0;
    }

    boolean enabled() {
        return enabled;
    }

    java.util.Set<String> ids() {
        return tickets.keySet();
    }

    ItemStack create(String id, int amount) {
        Ticket t = tickets.get(id);
        if (t == null) {
            return null;
        }
        ItemStack it = new ItemStack(t.material(), amount);
        ItemMeta m = it.getItemMeta();
        m.displayName(GearItems.c(t.name()));
        m.lore(GearItems.lines(List.of("&f给一个技能加 &a" + ExchangeMenu.money(t.xp()) + " &f点经验", "&e拿在手里右键，选想升的技能",
                "&7不吃经验倍率，可以交易")));
        m.setEnchantmentGlintOverride(true);
        m.getPersistentDataContainer().set(KEY, PersistentDataType.STRING, id);
        it.setItemMeta(m);
        return it;
    }

    static String ticketId(ItemStack it) {
        return it == null || !it.hasItemMeta() ? null
                : it.getItemMeta().getPersistentDataContainer().get(KEY, PersistentDataType.STRING);
    }

    // ---------- 兑换页 ----------

    void openExchange(Player p) {
        Holder h = new Holder();
        h.inv = Bukkit.createInventory(h, 54, GearItems.c("&8战利品兑换 · &2技能"));
        ExchangeMenu.tabs(h.inv, ExchangeMenu.PAGE_SKILL);
        for (Recipe r : recipes) {
            ItemStack it = create(r.ticket().id(), r.amount());
            ItemMeta m = it.getItemMeta();
            List<String> lore = new ArrayList<>();
            lore.add("&f每张给一个技能加 &a" + ExchangeMenu.money(r.ticket().xp()) + " &f点经验");
            lore.add("");
            lore.add("&f所需材料：");
            for (Map.Entry<String, Integer> e : r.cost().entrySet()) {
                int have = GearItems.count(p, e.getKey());
                lore.add((have >= e.getValue() ? "&a✔ " : "&c✘ ") + plugin.gear().materialName(e.getKey())
                        + " &7×" + e.getValue() + " &8(背包 " + have + ")");
            }
            if (r.gold() > 0) {
                net.milkbowl.vault.economy.Economy eco = plugin.economy();
                lore.add((eco != null && eco.has(p, r.gold()) ? "&a✔ " : "&c✘ ") + "&6金币 &7×" + ExchangeMenu.money(r.gold()));
            }
            if (r.weekly() > 0) {
                lore.add("&f这周还能换 &e" + weeklyLeft(p, r) + " &f次（每周 " + r.weekly() + " 次）");
            }
            lore.add("");
            int can = affordable(p, r);
            lore.add(can > 0 ? "&e左键换 1 次，Shift+左键全换（" + can + " 次）" : weeklyLeft(p, r) <= 0 ? "&c这周换满了" : "&c材料不够");
            m.lore(GearItems.lines(lore));
            it.setItemMeta(m);
            h.inv.setItem(r.slot(), it);
            h.recipes.put(r.slot(), r);
        }
        h.inv.setItem(ExchangeMenu.INFO_SLOT, ExchangeMenu.icon(Material.BOOK, "&2&l技能经验券说明", List.of(
                "&7多出来的杀戮尖塔战利品可以换成券", "&7券拿在手里右键，选想升的技能",
                "&7技能到了军衔上限就用不了，先升军衔", "&7券不吃经验倍率，可以交易")));
        ExchangeMenu.border(h.inv, Material.GREEN_STAINED_GLASS_PANE);
        p.openInventory(h.inv);
    }

    /** 这一周（周一开始）还能换几次。 */
    private int weeklyLeft(Player p, Recipe r) {
        if (r.weekly() <= 0) {
            return Integer.MAX_VALUE;
        }
        String week = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString();
        if (!week.equals(weekly.getString("week"))) {
            weekly.getKeys(false).forEach(k -> weekly.set(k, null));
            weekly.set("week", week);
        }
        return Math.max(0, r.weekly() - weekly.getInt(p.getUniqueId() + "." + r.id()));
    }

    private void countWeekly(Player p, Recipe r, int times) {
        if (r.weekly() <= 0) {
            return;
        }
        String k = p.getUniqueId() + "." + r.id();
        weekly.set(k, weekly.getInt(k) + times);
        try {
            SafeYaml.save(weekly, weeklyFile);
        } catch (IOException ex) {
            plugin.getLogger().warning("tickets-weekly.yml 存盘失败：" + ex.getMessage());
        }
    }

    /** 材料、金币和每周次数最多够换几次（一次点击最多 64 次）。 */
    private int affordable(Player p, Recipe r) {
        int n = Math.min(64, weeklyLeft(p, r));
        for (Map.Entry<String, Integer> e : r.cost().entrySet()) {
            n = Math.min(n, GearItems.count(p, e.getKey()) / e.getValue());
        }
        if (r.gold() > 0) {
            net.milkbowl.vault.economy.Economy eco = plugin.economy();
            n = eco == null ? 0 : (int) Math.min(n, Math.floor(eco.getBalance(p) / r.gold()));
        }
        return n;
    }

    private void exchange(Player p, Recipe r, boolean all) {
        int can = affordable(p, r);
        if (can <= 0) {
            plugin.send(p, weeklyLeft(p, r) <= 0 ? "<red>这一条这周换满了，周一再来" : "<red>材料不够，换不了");
            return;
        }
        int times = all ? can : 1;
        if (r.gold() > 0 && !plugin.economy().withdrawPlayer(p, r.gold() * times).transactionSuccess()) {
            plugin.send(p, "<red>扣金币失败，没有兑换");
            return;
        }
        for (Map.Entry<String, Integer> e : r.cost().entrySet()) {
            GearItems.take(p, e.getKey(), e.getValue() * times);
        }
        countWeekly(p, r, times);
        int left = r.amount() * times;
        while (left > 0) {
            int n = Math.min(64, left);
            GearItems.give(p, create(r.ticket().id(), n));
            left -= n;
        }
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f);
        plugin.send(p, "<green>[兑换]</green> 换到 <name> ×<n>，拿在手里右键使用",
                RpgPlugin.text("name", plain(r.ticket().name())), RpgPlugin.text("n", r.amount() * times));
        plugin.getLogger().info(p.getName() + " 兑换了技能经验券 " + r.ticket().id() + " x" + r.amount() * times);
    }

    // ---------- 用券 ----------

    private void openUse(Player p, String id) {
        Ticket t = tickets.get(id);
        SkillsUser u = AuraSkillsApi.get().getUser(p.getUniqueId());
        if (t == null || u == null || !u.isLoaded()) {
            plugin.send(p, t == null ? "<red>这种券已经停用，请告诉管理员" : "<red>技能数据还没加载好，稍等再试");
            return;
        }
        Holder h = new Holder();
        h.using = id;
        h.inv = Bukkit.createInventory(h, 36, GearItems.c("&8选一个技能 · &2+" + ExchangeMenu.money(t.xp()) + " 经验"));
        int slot = 10;
        for (Map.Entry<Skills, Material> e : ICONS.entrySet()) {
            Skill s = e.getKey();
            if (!s.isEnabled()) {
                continue;
            }
            if (slot % 9 == 8) {
                slot += 2;
            }
            int lv = u.getSkillLevel(s);
            int cap = cap(p, s);
            List<String> lore = new ArrayList<>();
            lore.add("&f等级 &a" + lv + " &7/ 当前上限 " + cap);
            if (lv < cap) {
                lore.add("&f经验 &b" + ExchangeMenu.money(u.getSkillXp(s)) + " &7/ "
                        + ExchangeMenu.money(required(s, lv + 1)));
                lore.add("");
                lore.add("&e左键用 1 张，Shift+左键用完手里这一叠");
            } else {
                lore.add("");
                lore.add(cap >= s.getMaxLevel() ? "&a已满级" : "&c到军衔上限了，升军衔后再用");
            }
            h.inv.setItem(slot, ExchangeMenu.icon(e.getValue(), "&2&l" + s.getDisplayName(ZH, false), lore));
            h.skills.put(slot, s);
            slot++;
        }
        ExchangeMenu.border(h.inv, Material.GREEN_STAINED_GLASS_PANE);
        p.openInventory(h.inv);
    }

    private int cap(Player p, Skill s) {
        RpgSettings st = plugin.settings();
        return st.capEnabled() ? Math.min(s.getMaxLevel(), st.capFor(plugin.rankLevel(p))) : s.getMaxLevel();
    }

    private static double required(Skill s, int level) {
        return AuraSkillsApi.get().getXpRequirements().getXpRequired(s, level);
    }

    private void use(Player p, String id, Skill s, boolean all) {
        Ticket t = tickets.get(id);
        ItemStack hand = p.getInventory().getItemInMainHand();
        SkillsUser u = AuraSkillsApi.get().getUser(p.getUniqueId());
        if (t == null || u == null || !u.isLoaded() || !id.equals(ticketId(hand))) {
            plugin.send(p, "<red>手里的券变了，没有使用");
            return;
        }
        String name = s.getDisplayName(ZH, false);
        int lv = u.getSkillLevel(s);
        int cap = cap(p, s);
        double room = -u.getSkillXp(s);
        for (int l = lv + 1; l <= cap; l++) {
            room += required(s, l);
        }
        if (lv >= cap || room <= 0) {
            plugin.send(p, "<red><skill> 已到当前上限 Lv.<cap>，没有用券", RpgPlugin.text("skill", name), RpgPlugin.text("cap", cap));
            return;
        }
        int n = all ? (int) Math.min(hand.getAmount(), Math.ceil(room / t.xp())) : 1;
        double xp = Math.min(room, t.xp() * n);   // 最后一张多出来的部分不加，保证不超过军衔上限
        hand.setAmount(hand.getAmount() - n);
        p.getInventory().setItemInMainHand(hand.getAmount() <= 0 ? null : hand);
        u.addSkillXpRaw(s, xp);
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.4f);
        plugin.send(p, "<green>[技能]</green> 用了 <n> 张券，<yellow><skill></yellow> 经验 <green>+<xp></green>",
                RpgPlugin.text("n", n), RpgPlugin.text("skill", name), RpgPlugin.text("xp", ExchangeMenu.money(xp)));
        plugin.getLogger().info(p.getName() + " 用技能经验券 " + id + " x" + n + " → " + s.getId() + " +" + (long) xp);
    }

    private static String plain(String legacy) {
        return legacy.replaceAll("&[0-9a-fk-orA-FK-OR]", "");
    }

    // ---------- 事件 ----------

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent e) {
        if (!e.getAction().isRightClick() || ticketId(e.getItem()) == null) {
            return;
        }
        e.setUseItemInHand(Event.Result.DENY);
        e.setUseInteractedBlock(Event.Result.DENY);
        if (e.getHand() != EquipmentSlot.HAND) {
            plugin.send(e.getPlayer(), "<yellow>把券换到主手再右键");
            return;
        }
        String id = ticketId(e.getItem());
        Bukkit.getScheduler().runTask(plugin, () -> openUse(e.getPlayer(), id));
    }

    /** 券是纸做的，别让它被拿去合成。 */
    @EventHandler
    public void onCraft(PrepareItemCraftEvent e) {
        for (ItemStack it : e.getInventory().getMatrix()) {
            if (ticketId(it) != null) {
                e.getInventory().setResult(null);
                return;
            }
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder h) || !(e.getWhoClicked() instanceof Player p)) {
            return;
        }
        e.setCancelled(true);
        int slot = e.getRawSlot();
        if (slot < 0 || slot >= h.inv.getSize() || !e.isLeftClick()) {
            return;
        }
        if (h.using == null) {
            Integer page = ExchangeMenu.tabPage(slot);
            Recipe r = h.recipes.get(slot);
            if (slot == ExchangeMenu.CLOSE_SLOT) {
                Bukkit.getScheduler().runTask(plugin, () -> p.closeInventory());
            } else if (page != null && page != ExchangeMenu.PAGE_SKILL) {
                Bukkit.getScheduler().runTask(plugin, () -> plugin.exchange().open(p, page));
            } else if (r != null) {
                exchange(p, r, e.isShiftClick());
                Bukkit.getScheduler().runTask(plugin, () -> openExchange(p));
            }
            return;
        }
        Skill s = h.skills.get(slot);
        if (s == null) {
            return;
        }
        use(p, h.using, s, e.isShiftClick());
        // 升级是分几 tick 连着升的，等一下再刷新界面
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.getOpenInventory().getTopInventory().getHolder() != h) {
                return;
            }
            if (h.using.equals(ticketId(p.getInventory().getItemInMainHand()))) {
                openUse(p, h.using);
            } else {
                p.closeInventory();
            }
        }, 5L);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) {
            e.setCancelled(true);
        }
    }
}
