package pw.mc1800.sg.rpg;

import io.lumine.mythic.bukkit.MythicBukkit;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 兑换装备的生成、识别，以及 MythicMobs 战利品的计数/扣除/发放。 */
final class GearItems {

    static final NamespacedKey PIECE = new NamespacedKey("sgrpg", "gear");
    static final NamespacedKey TIER = new NamespacedKey("sgrpg", "gear_tier");
    static final NamespacedKey OWNER = new NamespacedKey("sgrpg", "gear_owner");
    static final NamespacedKey OWNER_NAME = new NamespacedKey("sgrpg", "gear_owner_name");
    static final NamespacedKey ARROW_TIER = new NamespacedKey("sgrpg", "arrow_tier");

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();

    private GearItems() {
    }

    static Component c(String legacy) {
        return LEGACY.deserialize(legacy).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    static List<Component> lines(List<String> legacy) {
        List<Component> out = new ArrayList<>();
        for (String s : legacy) {
            out.add(c(s));
        }
        return out;
    }

    static String pct(double v) {
        double p = v * 100;
        return (p == Math.rint(p) ? String.valueOf((long) p) : String.format("%.1f", p)) + "%";
    }

    /** 装备说明（加成、套装效果、绑定）。 */
    static List<String> describe(GearCatalog cat, GearCatalog.Piece piece, String ownerName) {
        GearCatalog.Tier t = cat.tier(piece.tier());
        List<String> lore = new ArrayList<>();
        lore.add("&7档位：" + t.color() + t.name());
        if (piece.slot().armor()) {
            lore.add("&7受到刷怪区怪物伤害 &a-" + pct(t.reduction()));
            lore.add("&7套装（4 件甲都是" + t.name() + "或更高）：");
            lore.addAll(setEffects(cat, t.level()));
        } else {
            lore.add("&7对刷怪区怪物伤害 &c+" + pct(t.damageBonus()));
            if (piece.slot() == GearCatalog.Slot.SWORD && t.swordLifesteal() > 0) {
                lore.add("&7吸血 &c" + pct(t.swordLifesteal()) + " &7（打刷怪区怪物时按伤害回血）");
            }
        }
        lore.add("&7不可损坏");
        lore.add(ownerName == null ? "&e兑换后绑定，不能丢弃、上架" : "&e绑定：" + ownerName);
        lore.add("&cPvP 中无额外加成");
        return lore;
    }

    static List<String> setEffects(GearCatalog cat, int level) {
        List<String> out = new ArrayList<>();
        for (GearCatalog.Tier t : cat.tiers().values()) {
            if (t.level() > level) {
                break;
            }
            if (t.setHealth() > 0) {
                out.add("&8 - &f刷怪区里 +" + fmt(t.setHealth()) + " 点生命");
            }
            if (t.witherImmune()) {
                out.add("&8 - &f免疫凋零");
            }
            if (t.poisonMultiplier() < 1) {
                out.add("&8 - &f中毒伤害 ×" + fmt(t.poisonMultiplier()));
            }
            if (t.fireMultiplier() < 1) {
                out.add("&8 - &f着火时间 ×" + fmt(t.fireMultiplier()));
            }
            if (t.noKnockback()) {
                out.add("&8 - &f不会被怪击飞");
            }
            if (t.worldBossBonus() > 0) {
                out.add("&8 - &f对世界 BOSS 伤害再 +" + pct(t.worldBossBonus()));
            }
        }
        return out;
    }

    static String fmt(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
    }

    static String displayName(GearCatalog cat, GearCatalog.Piece piece) {
        return cat.tier(piece.tier()).color() + "&l" + piece.name();
    }

    /** 按当前 gear.yml 刷新自己装备的名字和说明（改了配置后老装备也跟着变）。 */
    static void refresh(GearCatalog cat, Player p) {
        org.bukkit.inventory.PlayerInventory inv = p.getInventory();
        ItemStack[] all = inv.getContents();
        for (int i = 0; i < all.length; i++) {
            ItemStack it = all[i];
            if (!isGear(it)) {
                continue;
            }
            GearCatalog.Piece piece = cat.pieces().get(pieceId(it));
            if (piece == null) {
                continue;
            }
            ItemMeta meta = it.getItemMeta();
            String on = meta.getPersistentDataContainer().get(OWNER_NAME, PersistentDataType.STRING);
            meta.displayName(c(displayName(cat, piece)));
            meta.lore(lines(describe(cat, piece, on == null ? "?" : on)));
            it.setItemMeta(meta);
            inv.setItem(i, it);
        }
    }

    static ItemStack create(GearCatalog cat, GearCatalog.Piece piece, Player owner) {
        ItemStack it = new ItemStack(piece.material());
        ItemMeta meta = it.getItemMeta();
        meta.displayName(c(displayName(cat, piece)));
        meta.lore(lines(describe(cat, piece, owner.getName())));
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE);
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(PIECE, PersistentDataType.STRING, piece.id());
        pdc.set(TIER, PersistentDataType.INTEGER, piece.tier());
        pdc.set(OWNER, PersistentDataType.STRING, owner.getUniqueId().toString());
        pdc.set(OWNER_NAME, PersistentDataType.STRING, owner.getName());
        it.setItemMeta(meta);
        return it;
    }

    static boolean isGear(ItemStack it) {
        return it != null && it.hasItemMeta() && it.getItemMeta().getPersistentDataContainer().has(PIECE);
    }

    static String pieceId(ItemStack it) {
        if (it == null || !it.hasItemMeta()) {
            return null;
        }
        return it.getItemMeta().getPersistentDataContainer().get(PIECE, PersistentDataType.STRING);
    }

    static int tier(ItemStack it) {
        if (it == null || !it.hasItemMeta()) {
            return 0;
        }
        Integer t = it.getItemMeta().getPersistentDataContainer().get(TIER, PersistentDataType.INTEGER);
        return t == null ? 0 : t;
    }

    static boolean ownedBy(ItemStack it, UUID id) {
        if (it == null || !it.hasItemMeta()) {
            return false;
        }
        String o = it.getItemMeta().getPersistentDataContainer().get(OWNER, PersistentDataType.STRING);
        return id.toString().equals(o);
    }

    /** 是自己的兑换装备才返回档位，否则 0（别人的装备不吃加成）。 */
    static int ownTier(ItemStack it, UUID id) {
        return isGear(it) && ownedBy(it, id) ? tier(it) : 0;
    }

    // ---------- MythicMobs 战利品 ----------

    static String mythicType(ItemStack it) {
        if (it == null || it.getType().isAir()) {
            return null;
        }
        try {
            return MythicBukkit.inst().getItemManager().getMythicTypeFromItem(it);
        } catch (RuntimeException e) {
            return null;
        }
    }

    static int count(Player p, String mythicId) {
        int n = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) {
            if (mythicId.equals(mythicType(it))) {
                n += it.getAmount();
            }
        }
        return n;
    }

    static void take(Player p, String mythicId, int amount) {
        ItemStack[] st = p.getInventory().getStorageContents();
        for (int i = 0; i < st.length && amount > 0; i++) {
            ItemStack it = st[i];
            if (!mythicId.equals(mythicType(it))) {
                continue;
            }
            int use = Math.min(amount, it.getAmount());
            amount -= use;
            if (use >= it.getAmount()) {
                st[i] = null;
            } else {
                it.setAmount(it.getAmount() - use);
            }
        }
        p.getInventory().setStorageContents(st);
    }

    /** 发 MythicMobs 物品；拿不到物品模板返回 false。背包满了掉在脚下。 */
    static boolean giveMythic(Player p, String mythicId, int amount) {
        ItemStack proto = MythicBukkit.inst().getItemManager().getItemStack(mythicId);
        if (proto == null) {
            return false;
        }
        int max = Math.max(1, proto.getMaxStackSize());
        while (amount > 0) {
            ItemStack s = proto.clone();
            s.setAmount(Math.min(max, amount));
            amount -= s.getAmount();
            give(p, s);
        }
        return true;
    }

    static boolean mythicExists(String mythicId) {
        try {
            return MythicBukkit.inst().getItemManager().getItemStack(mythicId) != null;
        } catch (RuntimeException e) {
            return false;
        }
    }

    static void give(Player p, ItemStack it) {
        for (ItemStack left : p.getInventory().addItem(it).values()) {
            p.getWorld().dropItemNaturally(p.getLocation(), left);
        }
    }

    static Map<String, Integer> salvage(GearCatalog cat, GearCatalog.Piece piece) {
        Map<String, Integer> out = new java.util.LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : piece.cost().entrySet()) {
            int n = (int) Math.floor(e.getValue() * cat.salvageRatio());
            if (n > 0) {
                out.put(e.getKey(), n);
            }
        }
        return out;
    }
}
