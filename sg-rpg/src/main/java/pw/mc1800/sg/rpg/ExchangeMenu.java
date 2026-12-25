package pw.mc1800.sg.rpg;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** /dh 战利品兑换界面：战斗、工具、道具、技能四页（技能页在 SkillTickets），战斗页里再分武器和护甲，点了进确认页。 */
final class ExchangeMenu implements Listener {

    private final RpgPlugin plugin;

    ExchangeMenu(RpgPlugin plugin) {
        this.plugin = plugin;
    }

    private GearCatalog cat() {
        return plugin.gear();
    }

    private enum Mode { MAIN, CONFIRM_BUY, CONFIRM_SALVAGE }

    private static final class Holder implements InventoryHolder {
        Inventory inv;
        Mode mode = Mode.MAIN;
        int tier;
        final Map<Integer, Integer> tierSlots = new HashMap<>();
        final Map<Integer, GearCatalog.Piece> pieces = new HashMap<>();
        GearCatalog.Piece target;
        int salvageSlot = -1;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    // ---------- 主界面 ----------

    static final int PAGE_FIGHT = 0;
    static final int PAGE_TOOL = 1;
    static final int PAGE_ITEM = 2;
    static final int PAGE_SKILL = 3;
    /** 战斗页的护甲那半边，不占页签。 */
    static final int PAGE_ARMOR = 4;
    private static final int[] TABS = {1, 3, 5, 7};
    private static final int SALVAGE_SLOT = 45;
    static final int INFO_SLOT = 49;
    private static final int RECOVER_SLOT = 52;
    static final int CLOSE_SLOT = 53;
    /** 战斗页：武器和护甲互相切换。 */
    private static final int SWAP_SLOT = 49;

    /** 武器、护甲每种固定一列，从第 2 格起；第 1 格是这一档的说明。 */
    private static final Map<GearCatalog.Slot, Integer> FIGHT_COLUMNS = Map.of(
            GearCatalog.Slot.SWORD, 2, GearCatalog.Slot.BOW, 3, GearCatalog.Slot.CROSSBOW, 4,
            GearCatalog.Slot.SPEAR, 5, GearCatalog.Slot.MACE, 6, GearCatalog.Slot.TRIDENT, 7,
            GearCatalog.Slot.HELMET, 3, GearCatalog.Slot.CHESTPLATE, 4, GearCatalog.Slot.LEGGINGS, 5, GearCatalog.Slot.BOOTS, 6);
    private static final Map<GearCatalog.Slot, String> WEAPON_NAMES = Map.of(
            GearCatalog.Slot.SWORD, "剑", GearCatalog.Slot.BOW, "弓", GearCatalog.Slot.CROSSBOW, "弩",
            GearCatalog.Slot.SPEAR, "矛", GearCatalog.Slot.MACE, "重锤", GearCatalog.Slot.TRIDENT, "三叉戟");

    /** 各档装备以外的东西默认放哪格（装备 id → 格子）。gear.yml 写了 menu-page 的按那边。 */
    private static final Map<String, Integer> DEFAULT_SLOTS = Map.ofEntries(
            Map.entry("xuantie_dun", 47), Map.entry("shenjian", 51),
            Map.entry("ay_pickaxe", 21), Map.entry("wz_pickaxe", 23),
            Map.entry("ronglu_gao", 28), Map.entry("shuangmo_gao", 30), Map.entry("famu_fu", 32), Map.entry("kaishan_gao", 34),
            Map.entry("baibao_dai", 20), Map.entry("yemingzhu", 22), Map.entry("cishi_hufu", 24),
            Map.entry("xuanfeng", 30), Map.entry("latiao", 32));

    private static Material pane(String color) {
        return switch (color.replace("&", "").toLowerCase(java.util.Locale.ROOT)) {
            case "a" -> Material.LIME_STAINED_GLASS_PANE;
            case "2" -> Material.GREEN_STAINED_GLASS_PANE;
            case "5", "d" -> Material.PURPLE_STAINED_GLASS_PANE;
            case "9", "1" -> Material.BLUE_STAINED_GLASS_PANE;
            case "b", "3" -> Material.LIGHT_BLUE_STAINED_GLASS_PANE;
            case "6" -> Material.ORANGE_STAINED_GLASS_PANE;
            case "e" -> Material.YELLOW_STAINED_GLASS_PANE;
            case "c", "4" -> Material.RED_STAINED_GLASS_PANE;
            default -> Material.WHITE_STAINED_GLASS_PANE;
        };
    }

    private static boolean combatTier(GearCatalog.Tier t) {
        return t != null && (t.damageBonus() > 0 || t.reduction() > 0);
    }

    /** 这件在哪一页。gear.yml 的 menu-page（zhandou / gongju / daoju）优先，没写就按东西的用处分。 */
    static int pageOf(GearCatalog cat, GearCatalog.Piece pc) {
        if (combatTier(cat.tier(pc.tier()))) {
            return PAGE_FIGHT;
        }
        if (pc.menuPage() != null) {
            switch (pc.menuPage()) {
                case "zhandou":
                    return PAGE_FIGHT;
                case "gongju":
                    return PAGE_TOOL;
                case "daoju":
                    return PAGE_ITEM;
                default:
                    break;
            }
        }
        if (pc.slot() == GearCatalog.Slot.PICKAXE) {
            return PAGE_TOOL;
        }
        if (pc.ability() != null) {
            return switch (pc.ability().toUpperCase(java.util.Locale.ROOT)) {
                case "AUTO_SMELT", "DUAL_MODE", "TREE_FELL", "AREA_MINE" -> PAGE_TOOL;
                default -> PAGE_ITEM;
            };
        }
        return pc.attackDamage() > 0 || pc.material() == Material.SHIELD ? PAGE_FIGHT : PAGE_ITEM;
    }

    void open(Player p, int page) {
        GearCatalog cat = cat();
        if (cat.tiers().isEmpty()) {
            plugin.send(p, "<red>兑换还没配置（gear.yml）");
            return;
        }
        if (page == PAGE_SKILL) {
            if (plugin.tickets().enabled()) {
                plugin.tickets().openExchange(p);
                return;
            }
            page = PAGE_FIGHT;
        }
        GearItems.refresh(cat, p);
        Holder h = new Holder();
        h.tier = page;
        h.inv = Bukkit.createInventory(h, 54, GearItems.c("&8战利品兑换 · "
                + (page == PAGE_FIGHT ? "&c战斗 · 武器" : page == PAGE_ARMOR ? "&c战斗 · 护甲" : page == PAGE_TOOL ? "&9工具" : "&6道具")));
        boolean fight = page == PAGE_FIGHT || page == PAGE_ARMOR;
        tabs(h.inv, fight ? PAGE_FIGHT : page);
        for (int i = 0; i < TABS.length; i++) {
            h.tierSlots.put(TABS[i], i);
        }
        if (fight) {
            tierRows(p, h, page == PAGE_FIGHT);
        }
        extras(p, h, page);
        if (page != PAGE_ITEM) {
            h.inv.setItem(SALVAGE_SLOT, icon(Material.GRINDSTONE, "&6&l分解装备",
                    List.of("&7把要分解的兑换装备&f拿在主手&7，点这里",
                            "&7返还 &f" + GearItems.pct(cat.salvageRatio()) + " &7材料（不返金币）",
                            "&7升级时交上来的上一档装备不返")));
        }
        if (!fight) {
            h.inv.setItem(RECOVER_SLOT, icon(Material.RECOVERY_COMPASS, "&b&l找回神器",
                    List.of("&7神器丢了（箱子被炸、掉进虚空……）点这里", "&7花原价 &f" + GearItems.pct(cat.recoverRatio())
                            + " &7补发一件，旧的那件立刻作废", "&7每件 " + cat.recoverCooldownHours() + " 小时只能找回一次")));
            h.inv.setItem(INFO_SLOT, page == PAGE_TOOL
                    ? icon(Material.BOOK, "&9&l工具说明", List.of(
                            "&7没有等级门槛，都不会坏", "&7上面一行要杀戮尖塔材料，下面一行只要金币",
                            "&7买后绑定给你：别人拿着没效果", "&7下面一行每人每种一件，在主城、杀戮尖塔里不生效"))
                    : icon(Material.BOOK, "&6&l道具说明", List.of(
                            "&7没有等级门槛，只要金币", "&7买后绑定给你：别人拿着没效果",
                            "&7百宝袋、夜明珠、磁石护符每人一件", "&7夜明珠、磁石护符在主城、杀戮尖塔里不生效")));
        }
        border(h.inv, pane(fight ? "&c" : page == PAGE_TOOL ? "&9" : "&6"));
        p.openInventory(h.inv);
    }

    /** 战斗页：一行一档，最左边是这一档的说明，每种装备固定一列。 */
    private void tierRows(Player p, Holder h, boolean weapons) {
        GearCatalog cat = cat();
        int row = 1;
        for (GearCatalog.Tier t : cat.tiers().values()) {
            if (row > 4 || !combatTier(t)) {
                continue;
            }
            boolean ok = plugin.meets(p, t.minRank(), t.minFighting());
            List<String> info = new ArrayList<>();
            info.add("&7门槛：&f" + t.requireText() + (ok ? " &a✔" : " &c✘"));
            if (weapons) {
                info.add("&7每件武器的加成见武器说明");
                if (t.swordLifesteal() > 0) {
                    info.add("&7剑吸血 &c" + GearItems.pct(t.swordLifesteal()));
                }
            } else {
                info.add("&7每件甲减少怪物伤害 &a" + GearItems.pct(t.reduction()));
                info.add("&74 件甲套装（武器不算）：");
                info.addAll(GearItems.setEffects(cat, t.level()));
            }
            h.inv.setItem(row * 9, icon(pane(t.color()), t.color() + "&l" + t.name(), info));
            for (GearCatalog.Piece pc : cat.piecesOf(t.level())) {
                Integer col = FIGHT_COLUMNS.get(pc.slot());
                if (col == null || pc.slot().weapon() != weapons) {
                    if (col == null) {
                        plugin.getLogger().warning("兑换界面放不下 " + pc.id());
                    }
                    continue;
                }
                int slot = row * 9 + col;
                h.inv.setItem(slot, display(p, pc, ok));
                h.pieces.put(slot, pc);
            }
            if (weapons) {
                for (Map.Entry<GearCatalog.Slot, String> w : WEAPON_NAMES.entrySet()) {
                    int slot = row * 9 + FIGHT_COLUMNS.get(w.getKey());
                    if (!h.pieces.containsKey(slot)) {
                        h.inv.setItem(slot, icon(Material.LIGHT_GRAY_STAINED_GLASS_PANE, "&7" + t.name() + "没有" + w.getValue(), List.of()));
                    }
                }
            }
            row++;
        }
        h.inv.setItem(SWAP_SLOT, weapons
                ? icon(Material.NETHERITE_CHESTPLATE, "&9&l看护甲", List.of("&7头盔、胸甲、护腿、战靴", "&e点击切换"))
                : icon(Material.NETHERITE_SWORD, "&c&l看武器", List.of("&7剑、弓、弩、矛、重锤、三叉戟", "&e点击切换")));
        h.tierSlots.put(SWAP_SLOT, weapons ? PAGE_ARMOR : PAGE_FIGHT);
    }

    /** 各档装备以外的东西：先放有固定格子的，再把剩下的补进空格。 */
    private void extras(Player p, Holder h, int page) {
        GearCatalog cat = cat();
        List<GearCatalog.Piece> rest = new ArrayList<>();
        for (GearCatalog.Piece pc : cat.pieces().values()) {
            if (combatTier(cat.tier(pc.tier())) || pageOf(cat, pc) != page) {
                continue;
            }
            int slot = pc.menuPage() != null ? pc.menuSlot() : DEFAULT_SLOTS.getOrDefault(pc.id(), -1);
            if (slot < 9 || slot > 51 || h.inv.getItem(slot) != null) {
                rest.add(pc);
            } else {
                put(p, h, slot, pc);
            }
        }
        int next = 9;
        for (GearCatalog.Piece pc : rest) {
            while (next < 45 && h.inv.getItem(next) != null) {
                next++;
            }
            if (next >= 45) {
                plugin.getLogger().warning("兑换界面放不下 " + pc.id());
                return;
            }
            put(p, h, next, pc);
        }
    }

    private void put(Player p, Holder h, int slot, GearCatalog.Piece pc) {
        GearCatalog.Tier t = cat().tier(pc.tier());
        h.inv.setItem(slot, display(p, pc, plugin.meets(p, t.minRank(), t.minFighting())));
        h.pieces.put(slot, pc);
    }

    /** 四页共用的页签和右下角的关闭。 */
    static void tabs(Inventory inv, int page) {
        tab(inv, PAGE_FIGHT, Material.NETHERITE_SWORD, "&c", "战斗", "&7各档武器和护甲，还有盾牌", page);
        tab(inv, PAGE_TOOL, Material.NETHERITE_PICKAXE, "&9", "工具", "&7挖矿、砍树用的", page);
        tab(inv, PAGE_ITEM, Material.BUNDLE, "&6", "道具", "&7随身带着用的", page);
        tab(inv, PAGE_SKILL, Material.EXPERIENCE_BOTTLE, "&2", "技能", "&7用杀戮尖塔战利品换技能经验券", page);
        inv.setItem(CLOSE_SLOT, icon(Material.BARRIER, "&c关闭", List.of()));
    }

    private static void tab(Inventory inv, int tab, Material m, String color, String name, String desc, int page) {
        boolean on = tab == page;
        ItemStack it = icon(m, on ? color + "&l▶ " + name + " ◀" : color + name,
                List.of(desc, on ? "&a▲ 正在查看" : "&e点击切换"));
        ItemMeta meta = it.getItemMeta();
        meta.setEnchantmentGlintOverride(on);
        it.setItemMeta(meta);
        inv.setItem(TABS[tab], it);
    }

    static Integer tabPage(int slot) {
        for (int i = 0; i < TABS.length; i++) {
            if (TABS[i] == slot) {
                return i;
            }
        }
        return null;
    }

    /** 空格补玻璃：首尾两行用 edge，中间用灰色。 */
    static void border(Inventory inv, Material edge) {
        ItemStack border = icon(edge, " ", List.of());
        ItemStack gray = icon(Material.GRAY_STAINED_GLASS_PANE, " ", List.of());
        int last = inv.getSize() / 9 - 1;
        for (int i = 0; i < inv.getSize(); i++) {
            if (inv.getItem(i) == null) {
                inv.setItem(i, i / 9 == 0 || i / 9 == last ? border : gray);
            }
        }
    }

    private ItemStack display(Player p, GearCatalog.Piece piece, boolean gateOk) {
        GearCatalog cat = cat();
        List<String> lore = new ArrayList<>(GearItems.describe(cat, piece, null));
        lore.add("");
        lore.add("&f所需材料：");
        boolean enough = true;
        if (piece.upgradeFrom() != null) {
            GearCatalog.Piece prev = cat.pieces().get(piece.upgradeFrom());
            boolean has = findOwned(p, piece.upgradeFrom()) >= 0;
            enough &= has;
            lore.add((has ? "&a✔ " : "&c✘ ") + (prev == null ? piece.upgradeFrom() : GearItems.displayName(cat, prev))
                    + " &7（交上一档，附魔保留）");
        }
        for (Map.Entry<String, Integer> e : piece.cost().entrySet()) {
            int have = GearItems.count(p, e.getKey());
            boolean has = have >= e.getValue();
            enough &= has;
            lore.add((has ? "&a✔ " : "&c✘ ") + cat.materialName(e.getKey()) + " &7×" + e.getValue()
                    + " &8(背包 " + have + ")");
        }
        if (piece.gold() > 0) {
            net.milkbowl.vault.economy.Economy eco = plugin.economy();
            boolean has = eco != null && eco.has(p, piece.gold());
            enough &= has;
            lore.add((has ? "&a✔ " : "&c✘ ") + "&6金币 &7×" + money(piece.gold())
                    + (eco == null ? " &8(经济插件没找到)" : " &8(余额 " + money(eco.getBalance(p)) + ")"));
        }
        lore.add("");
        if (!gateOk) {
            lore.add("&c需要 " + cat.tier(piece.tier()).requireText());
        } else if (!enough) {
            lore.add("&c材料不够");
        } else {
            lore.add("&e点击兑换");
        }
        ItemStack it = icon(piece.material(), GearItems.displayName(cat, piece), lore);
        if (!gateOk) {
            it = it.withType(Material.GRAY_DYE);
        }
        return it;
    }

    // ---------- 确认页 ----------

    private void openConfirmBuy(Player p, GearCatalog.Piece piece, int backTier) {
        Holder h = new Holder();
        h.mode = Mode.CONFIRM_BUY;
        h.tier = backTier;
        h.target = piece;
        h.inv = Bukkit.createInventory(h, 27, GearItems.c("&8确认兑换"));
        h.inv.setItem(11, icon(Material.LIME_CONCRETE, "&a&l确认兑换", List.of("&7扣掉材料，得到 " + GearItems.displayName(cat(), piece))));
        h.inv.setItem(13, display(p, piece, true));
        h.inv.setItem(15, icon(Material.RED_CONCRETE, "&c&l取消", List.of("&7返回")));
        fill(h.inv);
        p.openInventory(h.inv);
    }

    private void openConfirmSalvage(Player p, int backTier) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        GearCatalog cat = cat();
        if (!GearItems.isGear(hand)) {
            plugin.send(p, "<red>主手要拿着要分解的兑换装备");
            return;
        }
        if (!GearItems.ownedBy(hand, p.getUniqueId())) {
            plugin.send(p, "<red>这件装备不是你的，不能分解");
            return;
        }
        GearCatalog.Piece piece = cat.pieces().get(GearItems.pieceId(hand));
        if (piece == null) {
            plugin.send(p, "<red>这件装备已经不在兑换表里，不能分解");
            return;
        }
        if (GearItems.salvage(cat, piece).isEmpty()) {
            plugin.send(p, "<red>这件不能分解（没有可返还的材料）");
            return;
        }
        Holder h = new Holder();
        h.mode = Mode.CONFIRM_SALVAGE;
        h.tier = backTier;
        h.target = piece;
        h.salvageSlot = p.getInventory().getHeldItemSlot();
        h.inv = Bukkit.createInventory(h, 27, GearItems.c("&8确认分解"));
        List<String> lore = new ArrayList<>();
        lore.add("&7分解后得到：");
        for (Map.Entry<String, Integer> e : GearItems.salvage(cat, piece).entrySet()) {
            lore.add("&f" + cat.materialName(e.getKey()) + " &7×" + e.getValue());
        }
        lore.add("&c装备上的附魔会消失，上一档装备不返");
        h.inv.setItem(11, icon(Material.LIME_CONCRETE, "&a&l确认分解", lore));
        h.inv.setItem(13, hand.clone());
        h.inv.setItem(15, icon(Material.RED_CONCRETE, "&c&l取消", List.of("&7返回")));
        fill(h.inv);
        p.openInventory(h.inv);
    }

    // ---------- 点击 ----------

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder h) || !(e.getWhoClicked() instanceof Player p)) {
            return;
        }
        e.setCancelled(true);
        int s = e.getRawSlot();
        if (s < 0 || s >= e.getInventory().getSize()) {
            return;
        }
        switch (h.mode) {
            case MAIN -> {
                Integer t = h.tierSlots.get(s);
                if (t != null) {
                    if (t != h.tier) {
                        later(() -> open(p, t));
                    }
                    return;
                }
                if (s == CLOSE_SLOT) {
                    later(p::closeInventory);
                    return;
                }
                if (s == RECOVER_SLOT && (h.tier == PAGE_TOOL || h.tier == PAGE_ITEM)) {
                    later(() -> plugin.shenqiStore().openRecover(p, h.tier));
                    return;
                }
                if (s == SALVAGE_SLOT && h.tier != PAGE_ITEM) {
                    later(() -> openConfirmSalvage(p, h.tier));
                    return;
                }
                GearCatalog.Piece piece = h.pieces.get(s);
                if (piece != null && check(p, piece, true)) {
                    later(() -> openConfirmBuy(p, piece, h.tier));
                }
            }
            case CONFIRM_BUY -> {
                if (s == 11) {
                    buy(p, h.target);
                    later(() -> open(p, h.tier));
                } else if (s == 15) {
                    later(() -> open(p, h.tier));
                }
            }
            case CONFIRM_SALVAGE -> {
                if (s == 11) {
                    salvage(p, h);
                    later(() -> open(p, h.tier));
                } else if (s == 15) {
                    later(() -> open(p, h.tier));
                }
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) {
            e.setCancelled(true);
        }
    }

    private void later(Runnable r) {
        Bukkit.getScheduler().runTask(plugin, r);
    }

    /** 门槛和材料够不够；tell=true 时把原因告诉玩家。 */
    private boolean check(Player p, GearCatalog.Piece piece, boolean tell) {
        GearCatalog cat = cat();
        GearCatalog.Tier t = cat.tier(piece.tier());
        if (!plugin.meets(p, t.minRank(), t.minFighting())) {
            if (tell) {
                plugin.send(p, "<red>兑换" + t.name() + "装备需要 " + t.requireText());
            }
            return false;
        }
        if (Shenqi.alreadyOwns(p, piece)) {
            if (tell) {
                plugin.send(p, "<red>你已经有一件" + piece.name() + "了（背包或末影箱里），每人限一件");
            }
            return false;
        }
        if (piece.upgradeFrom() != null && findOwned(p, piece.upgradeFrom()) < 0) {
            if (tell) {
                GearCatalog.Piece prev = cat.pieces().get(piece.upgradeFrom());
                plugin.send(p, "<red>需要先有上一档的 " + (prev == null ? piece.upgradeFrom() : prev.name()) + "（自己的）");
            }
            return false;
        }
        for (Map.Entry<String, Integer> e : piece.cost().entrySet()) {
            if (GearItems.count(p, e.getKey()) < e.getValue()) {
                if (tell) {
                    plugin.send(p, "<red>材料不够：" + strip(cat.materialName(e.getKey())) + " 需要 " + e.getValue()
                            + " 个，背包里有 " + GearItems.count(p, e.getKey()) + " 个");
                }
                return false;
            }
        }
        if (piece.gold() > 0) {
            net.milkbowl.vault.economy.Economy eco = plugin.economy();
            if (eco == null || !eco.has(p, piece.gold())) {
                if (tell) {
                    plugin.send(p, eco == null ? "<red>经济插件没找到，暂时不能兑换要金币的装备"
                            : "<red>金币不够：需要 " + money(piece.gold()) + "，你有 " + money(eco.getBalance(p)));
                }
                return false;
            }
        }
        if (piece.upgradeFrom() == null && p.getInventory().firstEmpty() < 0) {
            if (tell) {
                plugin.send(p, "<red>背包满了，先空出一格");
            }
            return false;
        }
        return true;
    }

    private void buy(Player p, GearCatalog.Piece piece) {
        if (!check(p, piece, true)) {
            return;
        }
        GearCatalog cat = cat();
        ItemStack made = GearItems.create(cat, piece, p);
        PlayerInventory inv = p.getInventory();
        int prevSlot = -1;
        if (piece.upgradeFrom() != null) {
            prevSlot = findOwned(p, piece.upgradeFrom());
            ItemStack prev = inv.getItem(prevSlot);
            if (prev != null && prev.hasItemMeta()) {
                ItemMeta m = made.getItemMeta();
                for (Map.Entry<Enchantment, Integer> en : prev.getItemMeta().getEnchants().entrySet()) {
                    if ((en.getKey().canEnchantItem(made) || m.hasEnchant(en.getKey()))
                            && m.getEnchantLevel(en.getKey()) < en.getValue()) {
                        m.addEnchant(en.getKey(), en.getValue(), true);
                    }
                }
                if (m instanceof ArmorMeta am && prev.getItemMeta() instanceof ArmorMeta pm && pm.hasTrim()) {
                    am.setTrim(pm.getTrim());   // 升级时纹饰跟着走
                }
                made.setItemMeta(m);
            }
        }
        if (piece.gold() > 0) {
            net.milkbowl.vault.economy.Economy eco = plugin.economy();
            if (eco == null || !eco.withdrawPlayer(p, piece.gold()).transactionSuccess()) {
                plugin.send(p, "<red>扣金币失败，没有兑换");
                return;
            }
        }
        if (piece.ability() != null) {   // 扣款成功才登记编号，不然没买到也能「找回」
            plugin.shenqiStore().issue(made, p, piece, "buy");
        }
        for (Map.Entry<String, Integer> e : piece.cost().entrySet()) {
            GearItems.take(p, e.getKey(), e.getValue());
        }
        if (prevSlot >= 0) {
            inv.setItem(prevSlot, made);   // 原位替换（穿在身上的也直接换上）
        } else {
            GearItems.give(p, made);
        }
        p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_USE, 0.8f, 1.2f);
        plugin.send(p, "<green>[兑换]</green> 兑换成功：" + strip(GearItems.displayName(cat, piece)));
        plugin.getLogger().info(p.getName() + " 兑换了 " + piece.id());
        if (cat.broadcastTier() > 0 && piece.tier() >= cat.broadcastTier()
                && (cat.tier(piece.tier()).damageBonus() > 0 || piece.flag("broadcast", false))) {
            plugin.broadcast(cat.broadcast(), RpgPlugin.text("player", p.getName()),
                    net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component("item",
                            GearItems.c(GearItems.displayName(cat, piece))));
        }
    }

    private void salvage(Player p, Holder h) {
        GearCatalog cat = cat();
        PlayerInventory inv = p.getInventory();
        ItemStack it = h.salvageSlot >= 0 ? inv.getItem(h.salvageSlot) : null;
        if (it == null || !h.target.id().equals(GearItems.pieceId(it)) || !GearItems.ownedBy(it, p.getUniqueId())) {
            plugin.send(p, "<red>手上的装备变了，没有分解");
            return;
        }
        Map<String, Integer> back = GearItems.salvage(cat, h.target);
        for (String id : back.keySet()) {
            if (!GearItems.mythicExists(id)) {
                plugin.send(p, "<red>MythicMobs 里找不到材料 " + id + "，没有分解，请告诉管理员");
                return;
            }
        }
        inv.setItem(h.salvageSlot, null);
        for (Map.Entry<String, Integer> e : back.entrySet()) {
            GearItems.giveMythic(p, e.getKey(), e.getValue());
        }
        p.playSound(p.getLocation(), Sound.BLOCK_GRINDSTONE_USE, 0.8f, 1f);
        plugin.send(p, "<green>[兑换]</green> 已分解 " + strip(GearItems.displayName(cat, h.target)) + "，材料已放进背包");
        plugin.getLogger().info(p.getName() + " 分解了 " + h.target.id());
    }

    /** 找玩家身上（背包、盔甲栏、副手）自己的某件装备，返回格子号，没有返回 -1。 */
    static int findOwned(Player p, String pieceId) {
        ItemStack[] all = p.getInventory().getContents();
        for (int i = 0; i < all.length; i++) {
            if (pieceId.equals(GearItems.pieceId(all[i])) && GearItems.ownedBy(all[i], p.getUniqueId())) {
                return i;
            }
        }
        return -1;
    }

    static String money(double v) {
        return String.format("%,d", Math.round(v));
    }

    private static String strip(String legacy) {
        return legacy.replaceAll("&[0-9a-fk-orA-FK-OR]", "");
    }

    static ItemStack icon(Material m, String name, List<String> lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(GearItems.c(name));
        meta.lore(GearItems.lines(lore));
        meta.addItemFlags(ItemFlag.values());
        it.setItemMeta(meta);
        return it;
    }

    private static void fill(Inventory inv) {
        ItemStack pane = icon(Material.GRAY_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 0; i < inv.getSize(); i++) {
            if (inv.getItem(i) == null) {
                inv.setItem(i, pane);
            }
        }
    }
}
