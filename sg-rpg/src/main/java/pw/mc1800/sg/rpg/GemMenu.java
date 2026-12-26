package pw.mc1800.sg.rpg;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 宝石台 /dh baoshi：上面选装备镶嵌、拆卸，下面合成；还有自选宝石袋的选择界面。 */
final class GemMenu implements Listener {

    private enum Mode { MAIN, SOCKET, CHOOSE }

    private static final int[] GEAR_SLOTS = {11, 12, 13, 14, 15};
    private static final int BACK = 45;
    private static final int INFO = 49;
    private static final int CLOSE = 53;

    private static final class Holder implements InventoryHolder {
        Inventory inv;
        final Mode mode;
        final Map<Integer, Runnable> left = new HashMap<>();
        final Map<Integer, Runnable> shift = new HashMap<>();
        /** 拆卸要点两次：第一次点的是哪个孔。 */
        int confirm = -1;

        Holder(Mode mode) {
            this.mode = mode;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private final RpgPlugin plugin;

    GemMenu(RpgPlugin plugin) {
        this.plugin = plugin;
    }

    private Gems gems() {
        return plugin.gems();
    }

    // ---------- 主界面 ----------

    void open(Player p) {
        if (!gems().enabled()) {
            plugin.send(p, "<red>这个区还没开宝石");
            return;
        }
        GearItems.refresh(plugin.gear(), p);
        Holder h = new Holder(Mode.MAIN);
        h.inv = Bukkit.createInventory(h, 54, GearItems.c("&8宝石台"));
        h.inv.setItem(4, ExchangeMenu.icon(Material.ANVIL, "&6&l镶嵌", List.of("&7点下面的装备，进去镶宝石或拆宝石",
                "&7武器要&f拿在主手&7，护甲要&f穿在身上", "&7王者 1 个孔，圣光 2 个孔")));
        String[] names = {"主手武器", "头盔", "胸甲", "护腿", "战靴"};
        for (int i = 0; i < GEAR_SLOTS.length; i++) {
            int at = invSlot(p, i);
            ItemStack it = p.getInventory().getItem(at);
            GearCatalog.Piece piece = usable(p, it, i == 0);
            if (piece == null) {
                h.inv.setItem(GEAR_SLOTS[i], ExchangeMenu.icon(Material.GRAY_DYE, "&7" + names[i] + "：没有能镶的",
                        List.of("&7只有自己的王者、圣光" + (i == 0 ? "武器" : "护甲") + "能镶")));
                continue;
            }
            ItemStack show = it.clone();
            ItemMeta m = show.getItemMeta();
            List<net.kyori.adventure.text.Component> lore = m.lore() == null ? new ArrayList<>() : new ArrayList<>(m.lore());
            lore.add(GearItems.c(""));
            lore.add(GearItems.c("&e点击镶嵌、拆卸"));
            m.lore(lore);
            show.setItemMeta(m);
            h.inv.setItem(GEAR_SLOTS[i], show);
            h.left.put(GEAR_SLOTS[i], () -> openSocket(p, at, piece.id(), -1));
        }
        for (int lv = 2; lv <= Gems.MAX_LEVEL; lv++) {
            Gems.Upgrade u = gems().upgrade(lv);
            if (u == null) {
                continue;
            }
            int row = lv + 1;
            h.inv.setItem(row * 9, ExchangeMenu.icon(Material.SMITHING_TABLE, "&6&l合成" + Gems.levelName(lv),
                    List.of("&7" + u.gems() + " 颗" + Gems.levelName(lv - 1) + "合成 1 颗，&f必定成功")));
            int col = 1;
            for (Gems.Type t : gems().types().values()) {
                if (col > 7) {
                    break;
                }
                int slot = row * 9 + col++;
                int to = lv;
                h.inv.setItem(slot, upgradeIcon(p, t, lv, u));
                h.left.put(slot, () -> {
                    if (merge(p, t, to, true)) {
                        done(p, t, to, 1);
                    }
                    open(p);
                });
                h.shift.put(slot, () -> {
                    int n = 0;
                    while (merge(p, t, to, n == 0)) {
                        n++;
                    }
                    if (n > 0) {
                        done(p, t, to, n);
                    }
                    open(p);
                });
            }
        }
        h.inv.setItem(BACK, ExchangeMenu.icon(Material.ARROW, "&f返回兑换", List.of()));
        h.left.put(BACK, () -> plugin.exchange().open(p, ExchangeMenu.PAGE_TOOL));
        h.inv.setItem(INFO, ExchangeMenu.icon(Material.BOOK, "&6&l宝石从哪来", List.of(
                "&7资源世界的精英、遗迹宝箱、空投、陨石", "&7每天做完全部委托、每晚钓鱼大赛", "&7杀戮尖塔不出宝石，出合成要的材料",
                "", "&7宝石不绑定，可以上架拍卖",
                "&7镶上去的宝石，装备升级时跟着走，分解时退回来",
                "&7主城、深渊之塔里不生效，打世界 BOSS、打玩家不加伤害")));
        close(p, h);
        ExchangeMenu.border(h.inv, Material.ORANGE_STAINED_GLASS_PANE);
        p.openInventory(h.inv);
    }

    private void close(Player p, Holder h) {
        h.inv.setItem(CLOSE, ExchangeMenu.icon(Material.BARRIER, "&c关闭", List.of()));
        h.left.put(CLOSE, p::closeInventory);
    }

    /** 第 0 个是主手，后面依次是头、胸、腿、脚。 */
    private static int invSlot(Player p, int i) {
        return i == 0 ? p.getInventory().getHeldItemSlot() : 40 - i;
    }

    /** 是自己的、有孔的武器（或护甲）就返回它，否则 null。 */
    private GearCatalog.Piece usable(Player p, ItemStack it, boolean weapon) {
        if (GearItems.ownTier(it, p.getUniqueId()) <= 0) {
            return null;
        }
        GearCatalog.Piece piece = plugin.gear().pieces().get(GearItems.pieceId(it));
        return piece != null && gems().holes(piece) > 0 && (weapon ? piece.slot().weapon() : piece.slot().armor()) ? piece : null;
    }

    // ---------- 合成 ----------

    private ItemStack upgradeIcon(Player p, Gems.Type t, int to, Gems.Upgrade u) {
        Gems.Gem from = new Gems.Gem(t, to - 1);
        Gems.Gem made = new Gems.Gem(t, to);
        List<String> lore = new ArrayList<>(List.of("&f" + t.effect(to), "&7镶在：&f" + t.where(), ""));
        boolean ok = line(lore, from.title(), gems().count(p, from), u.gems());
        for (Map.Entry<String, Integer> c : u.cost().entrySet()) {
            ok &= line(lore, plugin.gear().materialName(c.getKey()), GearItems.count(p, c.getKey()), c.getValue());
        }
        Economy eco = plugin.economy();
        boolean rich = eco != null && eco.has(p, u.gold());
        lore.add((rich ? "&a✔ " : "&c✘ ") + "&6金币 &7×" + ExchangeMenu.money(u.gold()));
        lore.add("");
        lore.add(ok && rich ? "&e左键合成 1 颗，Shift+左键能合多少合多少" : "&c东西不够");
        ItemStack it = gems().item(made, 1);
        it.editMeta(m -> m.lore(GearItems.lines(lore)));
        return it;
    }

    private static boolean line(List<String> lore, String name, int have, int need) {
        lore.add((have >= need ? "&a✔ " : "&c✘ ") + name + " &7×" + need + " &8(有 " + have + ")");
        return have >= need;
    }

    private boolean pay(Player p, double gold, boolean tell) {
        if (gold <= 0) {
            return true;
        }
        Economy eco = plugin.economy();
        if (eco != null && eco.has(p, gold) && eco.withdrawPlayer(p, gold).transactionSuccess()) {
            return true;
        }
        if (tell) {
            plugin.send(p, "<red>金币不够，需要 " + ExchangeMenu.money(gold));
        }
        return false;
    }

    private boolean merge(Player p, Gems.Type t, int to, boolean tell) {
        Gems.Upgrade u = gems().upgrade(to);
        Gems.Gem from = new Gems.Gem(t, to - 1);
        boolean ok = u != null && gems().count(p, from) >= u.gems();
        if (ok) {
            for (Map.Entry<String, Integer> c : u.cost().entrySet()) {
                ok &= GearItems.count(p, c.getKey()) >= c.getValue();
            }
        }
        if (!ok) {
            if (tell) {
                plugin.send(p, "<red>东西不够，看按钮上打叉的那几行");
            }
            return false;
        }
        if (!pay(p, u.gold(), tell)) {
            return false;
        }
        gems().take(p, from, u.gems());
        for (Map.Entry<String, Integer> c : u.cost().entrySet()) {
            GearItems.take(p, c.getKey(), c.getValue());
        }
        GearItems.give(p, gems().item(new Gems.Gem(t, to), 1));
        return true;
    }

    private void done(Player p, Gems.Type t, int to, int n) {
        Gems.Gem g = new Gems.Gem(t, to);
        p.sendMessage(GearItems.c("&6[宝石] &f合成了 " + g.title() + " &f×" + n));
        p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_USE, 0.7f, 1.4f);
        plugin.getLogger().info(p.getName() + " 合成宝石 " + g.code() + " x" + n);
    }

    // ---------- 镶嵌、拆卸 ----------

    /** 这一格还是不是刚才那件装备。 */
    private ItemStack same(Player p, int at, String pieceId) {
        ItemStack it = p.getInventory().getItem(at);
        if (GearItems.ownTier(it, p.getUniqueId()) > 0 && pieceId.equals(GearItems.pieceId(it))) {
            return it;
        }
        plugin.send(p, "<red>装备换过了，重新打开宝石台");
        return null;
    }

    private void openSocket(Player p, int at, String pieceId, int confirm) {
        ItemStack it = same(p, at, pieceId);
        GearCatalog.Piece piece = plugin.gear().pieces().get(pieceId);
        if (it == null || piece == null) {
            p.closeInventory();
            return;
        }
        Holder h = new Holder(Mode.SOCKET);
        h.confirm = confirm;
        h.inv = Bukkit.createInventory(h, 54, GearItems.c("&8镶嵌 · " + piece.name()));
        h.inv.setItem(4, it.clone());
        List<Gems.Gem> in = gems().sockets(it);
        int holes = Math.max(gems().holes(piece), in.size());
        for (int i = 0; i < holes; i++) {
            int slot = holes == 1 ? 13 : 12 + i * 2;
            int hole = i;
            if (i >= in.size()) {
                h.inv.setItem(slot, ExchangeMenu.icon(Material.LIGHT_GRAY_STAINED_GLASS_PANE, "&f空的宝石孔", List.of("&7点下面的宝石镶进来")));
                continue;
            }
            ItemStack g = gems().item(in.get(i), 1);
            boolean asked = confirm == i;
            g.editMeta(m -> m.lore(GearItems.lines(List.of("&f" + in.get(hole).type().effect(in.get(hole).level()), "",
                    asked ? "&c&l再点一次，花 " + ExchangeMenu.money(gems().removeGold()) + " 金币拆下来"
                            : "&e点击拆下来：" + ExchangeMenu.money(gems().removeGold()) + " 金币，宝石还给你"))));
            h.inv.setItem(slot, g);
            h.left.put(slot, () -> {
                if (h.confirm != hole) {
                    openSocket(p, at, pieceId, hole);
                } else {
                    remove(p, at, pieceId, hole, in.get(hole));
                    openSocket(p, at, pieceId, -1);
                }
            });
        }
        int slot = 27;
        for (Gems.Type t : gems().types().values()) {
            if (!t.fits(piece)) {
                continue;
            }
            for (int lv = Gems.MAX_LEVEL; lv >= 1; lv--) {
                Gems.Gem g = new Gems.Gem(t, lv);
                int n = gems().count(p, g);
                if (n == 0 || slot >= 45) {
                    continue;
                }
                ItemStack show = gems().item(g, Math.min(64, n));
                show.editMeta(m -> m.lore(GearItems.lines(List.of("&f" + t.effect(g.level()),
                        "&7全身最多：&f" + Gems.Type.effect(t.kind(), t.cap()), "&7背包里有 &f" + n + " &7颗", "", "&e点击镶上去，免费"))));
                h.inv.setItem(slot, show);
                h.left.put(slot++, () -> {
                    insert(p, at, pieceId, g);
                    openSocket(p, at, pieceId, -1);
                });
            }
        }
        if (slot == 27) {
            h.inv.setItem(31, ExchangeMenu.icon(Material.PAPER, "&7背包里没有能镶在这件上的宝石", List.of("&7武器镶赤焰石、猎首石，其余镶护甲")));
        }
        h.inv.setItem(BACK, ExchangeMenu.icon(Material.ARROW, "&f返回宝石台", List.of()));
        h.left.put(BACK, () -> open(p));
        close(p, h);
        ExchangeMenu.border(h.inv, Material.ORANGE_STAINED_GLASS_PANE);
        p.openInventory(h.inv);
    }

    private void write(Player p, int at, ItemStack it, List<Gems.Gem> gems) {
        ItemMeta m = it.getItemMeta();
        Gems.setSockets(m.getPersistentDataContainer(), gems);
        it.setItemMeta(m);
        p.getInventory().setItem(at, it);
        GearItems.refresh(plugin.gear(), p);
    }

    private void insert(Player p, int at, String pieceId, Gems.Gem g) {
        ItemStack it = same(p, at, pieceId);
        GearCatalog.Piece piece = plugin.gear().pieces().get(pieceId);
        if (it == null || !g.type().fits(piece)) {
            return;
        }
        List<Gems.Gem> in = new ArrayList<>(gems().sockets(it));
        if (gems().unreadable(it) || in.size() >= gems().holes(piece)) {
            plugin.send(p, "<red>没有空的宝石孔了，先拆一颗");
            return;
        }
        if (!gems().take(p, g, 1)) {
            return;
        }
        in.add(g);
        write(p, at, it, in);
        p.sendMessage(GearItems.c("&6[宝石] &f" + g.title() + " &f镶在了 " + GearItems.displayName(plugin.gear(), piece)));
        p.playSound(p.getLocation(), Sound.BLOCK_SMITHING_TABLE_USE, 1f, 1.2f);
        plugin.getLogger().info(p.getName() + " 镶嵌 " + g.code() + " 到 " + pieceId);
    }

    private void remove(Player p, int at, String pieceId, int hole, Gems.Gem g) {
        ItemStack it = same(p, at, pieceId);
        if (it == null) {
            return;
        }
        List<Gems.Gem> in = new ArrayList<>(gems().sockets(it));
        if (gems().unreadable(it) || hole >= in.size() || !in.get(hole).equals(g) || !pay(p, gems().removeGold(), true)) {
            return;
        }
        in.remove(hole);
        write(p, at, it, in);
        GearItems.give(p, gems().item(g, 1));
        p.sendMessage(GearItems.c("&6[宝石] &f拆下了 " + g.title()));
        p.playSound(p.getLocation(), Sound.BLOCK_GRINDSTONE_USE, 0.8f, 1.2f);
        plugin.getLogger().info(p.getName() + " 拆下 " + g.code() + " 从 " + pieceId);
    }

    // ---------- 自选宝石袋 ----------

    void openChoose(Player p) {
        Holder h = new Holder(Mode.CHOOSE);
        h.inv = Bukkit.createInventory(h, 27, GearItems.c("&8自选宝石 · 选一颗一级的"));
        int slot = 10;
        for (Gems.Type t : gems().types().values()) {
            if (slot > 16) {
                break;
            }
            Gems.Gem g = new Gems.Gem(t, 1);
            ItemStack show = gems().item(g, 1);
            show.editMeta(m -> m.lore(GearItems.lines(List.of("&f" + t.effect(1), "&7镶在：&f" + t.where(), "", "&e点击选它"))));
            h.inv.setItem(slot, show);
            h.left.put(slot++, () -> {
                ItemStack hand = p.getInventory().getItemInMainHand();
                if (!gems().isChoose(hand)) {
                    plugin.send(p, "<red>自选宝石袋要拿在主手");
                    p.closeInventory();
                    return;
                }
                int left = hand.getAmount() - 1;
                p.getInventory().setItemInMainHand(left == 0 ? null : hand.asQuantity(left));
                GearItems.give(p, gems().item(g, 1));
                p.sendMessage(GearItems.c("&6[宝石] &f选了 " + g.title()));
                p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.2f);
                plugin.getLogger().info(p.getName() + " 自选宝石 " + g.code());
                if (left == 0) {
                    p.closeInventory();
                } else {
                    openChoose(p);
                }
            });
        }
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
        Runnable r = switch (e.getClick()) {
            case LEFT, RIGHT -> h.left.get(s);
            case SHIFT_LEFT, SHIFT_RIGHT -> h.shift.getOrDefault(s, h.left.get(s));
            default -> null;   // 双击、数字键这些不算，免得一次点成两次
        };
        if (r != null) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (p.isOnline() && p.getOpenInventory().getTopInventory().getHolder() == h) {   // 连点时界面已经换了就不再执行
                    r.run();
                }
            });
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) {
            e.setCancelled(true);
        }
    }
}
