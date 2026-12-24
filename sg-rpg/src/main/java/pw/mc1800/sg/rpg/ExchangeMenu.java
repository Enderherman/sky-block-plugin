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

/** /dh 战利品兑换界面（样子照 /sd）：上面一排选档位，中间 6 件装备，点了进确认页。 */
final class ExchangeMenu implements Listener {

    private static final int[] PIECE_SLOTS = {19, 20, 22, 23, 24, 25, 31, 30, 32};
    private static final int SALVAGE_SLOT = 8;
    private static final int INFO_SLOT = 40;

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

    static final int PAGE_WEAPON = 0;
    static final int PAGE_SHENQI = 1;
    static final int PAGE_SKILL = 2;
    static final int PAGE_ARMOR = 3;
    private static final int TAB_WEAPON = 1;
    private static final int TAB_ARMOR = 3;
    private static final int TAB_SHENQI = 5;
    private static final int TAB_SKILL = 7;
    static final int RECOVER_SLOT = 49;

    private static Material pane(String color) {
        return switch (color.replace("&", "").toLowerCase(java.util.Locale.ROOT)) {
            case "a" -> Material.LIME_STAINED_GLASS_PANE;
            case "2" -> Material.GREEN_STAINED_GLASS_PANE;
            case "5", "d" -> Material.PURPLE_STAINED_GLASS_PANE;
            case "9", "1" -> Material.BLUE_STAINED_GLASS_PANE;
            case "b", "3" -> Material.LIGHT_BLUE_STAINED_GLASS_PANE;
            case "6", "e" -> Material.ORANGE_STAINED_GLASS_PANE;
            case "c", "4" -> Material.RED_STAINED_GLASS_PANE;
            default -> Material.WHITE_STAINED_GLASS_PANE;
        };
    }

    /** 这件是不是「武器」「护甲」页的：三档装备 + 镐。其余（辣条、闪烁、旋风棒、神器）都在「神器」页。 */
    private static boolean combatPiece(GearCatalog cat, GearCatalog.Piece pc) {
        GearCatalog.Tier t = cat.tier(pc.tier());
        boolean combatTier = t != null && (t.damageBonus() > 0 || t.reduction() > 0);
        return combatTier || pc.slot() == GearCatalog.Slot.PICKAXE;
    }

    /** 兼容旧写法：/dh <档位数字>。神器档、特殊档进「神器」页，其余进「武器」页。 */
    void open(Player p, int page) {
        GearCatalog cat = cat();
        if (cat.tiers().isEmpty()) {
            plugin.send(p, "<red>兑换还没配置（gear.yml）");
            return;
        }
        if (page == PAGE_SKILL && plugin.tickets().enabled()) {
            plugin.tickets().openExchange(p);
            return;
        }
        page = page == PAGE_SHENQI || page == PAGE_ARMOR ? page : PAGE_WEAPON;
        GearItems.refresh(cat, p);
        Holder h = new Holder();
        h.tier = page;
        boolean combat = page != PAGE_SHENQI;
        boolean weapon = page == PAGE_WEAPON;
        h.inv = Bukkit.createInventory(h, 54, GearItems.c(weapon ? "&8战利品兑换 · &c武器" : combat ? "&8战利品兑换 · &9护甲" : "&8战利品兑换 · &e神器"));
        tabs(h.inv, page);
        for (int tab : new int[]{TAB_WEAPON, TAB_ARMOR, TAB_SHENQI, TAB_SKILL}) {
            h.tierSlots.put(tab, tabPage(tab));
        }
        if (combat) {
            h.inv.setItem(SALVAGE_SLOT, icon(Material.GRINDSTONE, "&6&l分解装备",
                    List.of("&7把要分解的兑换装备&f拿在主手&7，点这里",
                            "&7返还 &f" + GearItems.pct(cat.salvageRatio()) + " &7材料（不返金币）",
                            "&7升级时交上来的上一档装备不返")));
            int row = 1;
            for (GearCatalog.Tier t : cat.tiers().values()) {
                if (row > 3 || (t.damageBonus() <= 0 && t.reduction() <= 0)) {
                    continue;
                }
                boolean ok = plugin.meets(p, t.minRank(), t.minFighting());
                List<String> info = new ArrayList<>();
                info.add("&7门槛：&f" + t.requireText() + (ok ? " &a✔" : " &c✘"));
                if (weapon) {
                    info.add("&7每件武器的加成见武器说明");
                    if (t.swordLifesteal() > 0) {
                        info.add("&7剑吸血 &c" + GearItems.pct(t.swordLifesteal()));
                    }
                } else {
                    info.add("&7每件甲减少怪物伤害 &a" + GearItems.pct(t.reduction()));
                    info.add("&74 件甲套装（武器不算）：");
                    info.addAll(GearItems.setEffects(cat, t.level()));
                }
                ItemStack label = icon(pane(t.color()), t.color() + "&l" + t.name(), info);
                h.inv.setItem(row * 9, label);
                List<GearCatalog.Piece> list = new ArrayList<>(cat.piecesOf(t.level()));
                list.sort(java.util.Comparator.comparingInt(pc -> pc.slot().ordinal()));
                int col = 1;
                for (GearCatalog.Piece pc : list) {
                    if (pc.slot().weapon() != weapon || (!weapon && !pc.slot().armor())) {
                        continue;
                    }
                    // 武器每种固定一列（剑 弓 矛 重锤 三叉戟），护甲挨着排
                    int slot = row * 9 + (weapon ? 2 + pc.slot().ordinal() : col++);
                    if (slot > row * 9 + 7 || h.pieces.containsKey(slot)) {
                        plugin.getLogger().warning("兑换界面放不下 " + pc.id());
                        continue;
                    }
                    h.inv.setItem(slot, display(p, pc, ok));
                    h.pieces.put(slot, pc);
                }
                row++;
            }
            if (!weapon) {
                h.inv.setItem(36, icon(Material.ORANGE_STAINED_GLASS_PANE, "&6&l不可损坏镐", List.of("&7要杀戮尖塔材料，没有等级门槛")));
                int col = 1;
                for (GearCatalog.Piece pc : cat.pieces().values()) {
                    if (pc.slot() == GearCatalog.Slot.PICKAXE && col <= 7) {
                        GearCatalog.Tier t = cat.tier(pc.tier());
                        boolean ok = plugin.meets(p, t.minRank(), t.minFighting());
                        h.inv.setItem(36 + col, display(p, pc, ok));
                        h.pieces.put(36 + col, pc);
                        col++;
                    }
                }
            }
        } else {
            Map<String, Object> labels = cat.shenqiLabels();
            for (Map.Entry<String, Object> en : labels.entrySet()) {
                try {
                    int slot = Integer.parseInt(en.getKey());
                    String txt = String.valueOf(en.getValue());
                    String[] parts = txt.split("\\|", 2);
                    h.inv.setItem(slot, icon(Material.YELLOW_STAINED_GLASS_PANE, parts[0],
                            parts.length > 1 ? List.of(parts[1]) : List.of()));
                } catch (NumberFormatException ignored) {
                    // 写错就跳过
                }
            }
            int next = 9;
            for (GearCatalog.Piece pc : cat.pieces().values()) {
                if (combatPiece(cat, pc)) {
                    continue;
                }
                int slot = pc.menuSlot();
                if (slot < 9 || slot >= 45 || h.pieces.containsKey(slot)) {
                    while (next < 45 && (h.inv.getItem(next) != null || h.pieces.containsKey(next))) next++;
                    if (next >= 45) break;
                    slot = next;
                }
                GearCatalog.Tier t = cat.tier(pc.tier());
                boolean ok = plugin.meets(p, t.minRank(), t.minFighting());
                h.inv.setItem(slot, display(p, pc, ok));
                h.pieces.put(slot, pc);
            }
            h.inv.setItem(RECOVER_SLOT, icon(Material.RECOVERY_COMPASS, "&b&l找回神器",
                    List.of("&7神器丢了（箱子被炸、掉进虚空……）点这里", "&7花原价 &f" + GearItems.pct(cat.recoverRatio())
                            + " &7补发一件，旧的那件立刻作废", "&7每件 24 小时只能找回一次")));
            h.inv.setItem(INFO_SLOT + 13, icon(Material.BOOK, "&e&l神器说明", List.of(
                    "&7没有门槛；玄铁重盾要材料，其余只用金币买", "&7买后绑定给你：别人拿着没效果",
                    "&7不能丢弃、上架拍卖、卖给系统；每人每种一件", "&7主城、杀戮尖塔里不生效（百宝袋和最下面一行除外）")));
        }
        border(h.inv, pane(weapon ? "&c" : combat ? "&9" : "&e"));
        p.openInventory(h.inv);
    }

    /** 上面一排页签（武器 / 护甲 / 神器 / 技能），当前页发光。 */
    static void tabs(Inventory inv, int page) {
        tab(inv, TAB_WEAPON, Material.NETHERITE_SWORD, "&c", "武器", "&7猎魔、暗影、王者三档：剑、弓、矛、重锤、三叉戟", page == PAGE_WEAPON);
        tab(inv, TAB_ARMOR, Material.NETHERITE_CHESTPLATE, "&9", "护甲", "&7猎魔、暗影、王者三档护甲和不可损坏镐", page == PAGE_ARMOR);
        tab(inv, TAB_SHENQI, Material.NETHER_STAR, "&e", "神器", "&7神器和特殊物品", page == PAGE_SHENQI);
        tab(inv, TAB_SKILL, Material.EXPERIENCE_BOTTLE, "&2", "技能", "&7用杀戮尖塔战利品换技能经验券", page == PAGE_SKILL);
    }

    private static void tab(Inventory inv, int slot, Material m, String color, String name, String desc, boolean on) {
        ItemStack it = icon(m, on ? color + "&l▶ " + name + " ◀" : color + name,
                List.of(desc, on ? "&a▲ 正在查看" : "&e点击切换"));
        ItemMeta meta = it.getItemMeta();
        meta.setEnchantmentGlintOverride(on);
        it.setItemMeta(meta);
        inv.setItem(slot, it);
    }

    static Integer tabPage(int slot) {
        return switch (slot) {
            case TAB_WEAPON -> PAGE_WEAPON;
            case TAB_ARMOR -> PAGE_ARMOR;
            case TAB_SHENQI -> PAGE_SHENQI;
            case TAB_SKILL -> PAGE_SKILL;
            default -> null;
        };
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
                if (s == RECOVER_SLOT && h.tier == PAGE_SHENQI) {
                    later(() -> plugin.shenqiStore().openRecover(p));
                    return;
                }
                if (s == SALVAGE_SLOT && (h.tier == PAGE_WEAPON || h.tier == PAGE_ARMOR)) {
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
