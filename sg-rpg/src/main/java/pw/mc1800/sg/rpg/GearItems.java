package pw.mc1800.sg.rpg;

import io.lumine.mythic.bukkit.MythicBukkit;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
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
        return describe(cat, piece, ownerName, null);
    }

    /** pdc 是装备身上的标记，用来写镶了哪些宝石；没有实物时传 null。 */
    static List<String> describe(GearCatalog cat, GearCatalog.Piece piece, String ownerName, PersistentDataContainer pdc) {
        GearCatalog.Tier t = cat.tier(piece.tier());
        List<String> lore = new ArrayList<>();
        if (piece.slot() == GearCatalog.Slot.TRINKET) {
            for (String d : piece.description()) {
                lore.add(d);
            }
            if (piece.attackDamage() > 0) {
                lore.add("&7攻击伤害 &c" + fmt(piece.attackDamage()));
            }
            if (piece.blinkDistance() > 0) {
                lore.add("&7右键朝准星方向闪现，最远 &f" + fmt(piece.blinkDistance()) + " &7格");
            }
            if (piece.rightClickHeal() > 0) {
                lore.add("&7右键回复 &c" + fmt(piece.rightClickHeal()) + " &7点生命（" + fmt(piece.rightClickHeal() / 2) + " 颗心）");
            }
            if (piece.cooldownSeconds() > 0) {
                lore.add("&7冷却 &f" + piece.cooldownSeconds() + " &7秒");
            }
            lore.add("&7不可损坏");
            lore.add(ownerName == null ? "&e买下后绑定，不能丢弃、上架" : "&e绑定：" + ownerName);
            return lore;
        }
        lore.add("&7档位：" + t.color() + t.name());
        if (piece.slot() == GearCatalog.Slot.PICKAXE) {
            for (Map.Entry<String, Integer> en : piece.enchants().entrySet()) {
                lore.add("&7自带 &b" + enchantName(en.getKey()) + " " + roman(en.getValue()));
            }
            for (Map.Entry<String, Integer> ef : piece.heldEffects().entrySet()) {
                lore.add("&7手持时 &b" + effectName(ef.getKey()) + " " + roman(ef.getValue()));
            }
        } else if (piece.slot().armor()) {
            lore.add("&7受到怪物伤害 &a-" + pct(t.reduction()));
            lore.add("&7套装（4 件甲都是" + t.name() + "或更高）：");
            lore.addAll(setEffects(cat, t.level()));
        } else {
            int burst = (int) piece.num("burst-shots", 0);
            lore.add((burst > 1 ? "&7每支箭对怪物伤害 &c+" : "&7对怪物伤害 &c+") + pct(cat.damageBonus(piece)));
            if (burst > 1) {
                lore.add("&e上一次弦，连射 " + burst + " 支箭 &7（只用 1 支箭）");
            }
            if (t.worldBossScale() < 1) {
                lore.add("&7对世界 BOSS 只按上一档的加成算");
            }
            for (Map.Entry<String, Integer> en : piece.enchants().entrySet()) {
                lore.add("&7自带 &b" + enchantName(en.getKey()) + " " + roman(en.getValue()));
            }
            lore.addAll(piece.description());
            if (piece.num("leap-velocity", 0) > 0) {
                lore.add("&e右键：腾空跳起，落地不摔伤 &7（冷却 " + fmt(piece.num("leap-cooldown", 8)) + " 秒）");
            }
            if (piece.num("max-hit", 0) > 0) {
                lore.add("&7对怪物单下最多 &f" + fmt(piece.num("max-hit", 0)));
            }
            if (piece.num("thunder-damage", 0) > 0) {
                lore.add("&e扔中怪物落雷：&7" + fmt(piece.num("thunder-radius", 4)) + " 格内的怪受 &c"
                        + fmt(piece.num("thunder-damage", 0)) + " &7伤害（冷却 " + fmt(piece.num("thunder-cooldown", 4)) + " 秒）");
            }
            if (piece.num("fury-seconds", 0) > 0) {
                lore.add("&e右键「狂斩」：&f" + fmt(piece.num("fury-seconds", 0)) + " &e秒内攻击没有间隔 &7（冷却 "
                        + fmt(piece.num("fury-cooldown", 120)) + " 秒）");
                lore.add("&7副手拿盾时，潜行 + 右键开启");
            }
            if (piece.num("leap-velocity", 0) > 0 || piece.num("thunder-damage", 0) > 0 || piece.num("fury-seconds", 0) > 0) {
                lore.add("&8特效在主城和 PVP 区不生效");
            }
            if (piece.slot() == GearCatalog.Slot.SWORD && t.swordLifesteal() > 0) {
                lore.add("&7吸血 &c" + pct(t.swordLifesteal()) + " &7（打怪时按伤害回血）");
            }
        }
        lore.addAll(org.bukkit.plugin.java.JavaPlugin.getPlugin(RpgPlugin.class).gems().describe(piece, pdc));
        lore.add("&7不可损坏");
        lore.add(ownerName == null ? "&e兑换后绑定，不能丢弃、上架" : "&e绑定：" + ownerName);
        if (piece.slot() != GearCatalog.Slot.PICKAXE) {
            lore.add("&cPvP 中无额外加成");
        }
        return lore;
    }

    static String roman(int n) {
        String[] r = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
        return n >= 0 && n < r.length ? r[n] : String.valueOf(n);
    }

    static String enchantName(String key) {
        return switch (key.toLowerCase(java.util.Locale.ROOT)) {
            case "efficiency" -> "效率";
            case "fortune" -> "时运";
            case "silk_touch" -> "精准采集";
            case "unbreaking" -> "耐久";
            case "lunge" -> "突进";
            case "density" -> "致密";
            case "wind_burst" -> "风爆";
            case "loyalty" -> "忠诚";
            case "quick_charge" -> "快速装填";
            case "piercing" -> "穿透";
            default -> key;
        };
    }

    static String effectName(String key) {
        return switch (key.toLowerCase(java.util.Locale.ROOT)) {
            case "haste" -> "急迫";
            case "speed" -> "速度";
            case "night_vision" -> "夜视";
            default -> key;
        };
    }

    static org.bukkit.enchantments.Enchantment enchant(String key) {
        return io.papermc.paper.registry.RegistryAccess.registryAccess().getRegistry(io.papermc.paper.registry.RegistryKey.ENCHANTMENT).get(NamespacedKey.minecraft(key.toLowerCase(java.util.Locale.ROOT)));
    }

    static org.bukkit.potion.PotionEffectType effect(String key) {
        return org.bukkit.Registry.EFFECT.get(NamespacedKey.minecraft(key.toLowerCase(java.util.Locale.ROOT)));
    }

    /** 各档武器用原版的键，客户端才会直接显示总攻击力、总攻速，而不是「+9」「-2.7」。 */
    private static NamespacedKey attributeKey(GearCatalog.Piece piece, String own, String vanilla) {
        return piece.slot().weapon() ? NamespacedKey.minecraft(vanilla) : new NamespacedKey("sgrpg", own);
    }

    /** 攻击力/攻速：按「面板数值」写（玩家基础攻击 1、基础攻速 4，所以加的是差值）。 */
    static void applyAttributes(ItemMeta meta, GearCatalog.Piece piece) {
        double holdSpeed = piece.num("hold-speed", 0);
        if (holdSpeed != 0) {   // 拿在手上（主手或副手）移速变化，-0.2 = -20%
            meta.removeAttributeModifier(org.bukkit.attribute.Attribute.MOVEMENT_SPEED);
            meta.addAttributeModifier(org.bukkit.attribute.Attribute.MOVEMENT_SPEED, new org.bukkit.attribute.AttributeModifier(
                    new NamespacedKey("sgrpg", "gear_hold_speed"), holdSpeed,
                    org.bukkit.attribute.AttributeModifier.Operation.MULTIPLY_SCALAR_1, org.bukkit.inventory.EquipmentSlotGroup.HAND));
        }
        if (piece.attackDamage() <= 0 && piece.attackSpeed() <= 0) {
            return;
        }
        if (piece.attackDamage() > 0) {
            meta.removeAttributeModifier(org.bukkit.attribute.Attribute.ATTACK_DAMAGE);
            meta.addAttributeModifier(org.bukkit.attribute.Attribute.ATTACK_DAMAGE, new org.bukkit.attribute.AttributeModifier(
                    attributeKey(piece, "gear_damage", "base_attack_damage"), piece.attackDamage() - 1,
                    org.bukkit.attribute.AttributeModifier.Operation.ADD_NUMBER, org.bukkit.inventory.EquipmentSlotGroup.MAINHAND));
        }
        if (piece.attackSpeed() > 0) {
            meta.removeAttributeModifier(org.bukkit.attribute.Attribute.ATTACK_SPEED);
            meta.addAttributeModifier(org.bukkit.attribute.Attribute.ATTACK_SPEED, new org.bukkit.attribute.AttributeModifier(
                    attributeKey(piece, "gear_speed", "base_attack_speed"), piece.attackSpeed() - 4,
                    org.bukkit.attribute.AttributeModifier.Operation.ADD_NUMBER, org.bukkit.inventory.EquipmentSlotGroup.MAINHAND));
        }
    }

    /** 护甲换外观（档位的 armor-look，如 chainmail）：只改图标和穿在身上的样子，物品本身和护甲值、韧性、抗击退都不变。 */
    static void applyLook(ItemMeta meta, GearCatalog cat, GearCatalog.Piece piece) {
        String look = cat.tier(piece.tier()).armorLook();
        if (look == null || !piece.slot().armor()) {
            return;
        }
        meta.setItemModel(NamespacedKey.minecraft(look + "_" + piece.slot().name().toLowerCase(java.util.Locale.ROOT)));
        var worn = meta.getEquippable();
        worn.setSlot(switch (piece.slot()) {
            case HELMET -> EquipmentSlot.HEAD;
            case CHESTPLATE -> EquipmentSlot.CHEST;
            case LEGGINGS -> EquipmentSlot.LEGS;
            default -> EquipmentSlot.FEET;
        });
        worn.setModel(NamespacedKey.minecraft(look));
        worn.setEquipSound(org.bukkit.Sound.ITEM_ARMOR_EQUIP_CHAIN);
        meta.setEquippable(worn);
    }

    /** 升级时把 SG-Choujiang 套的武器外观带到新装备上（模型、流光和它的标记）。 */
    static void copySkin(ItemMeta from, ItemMeta to) {
        NamespacedKey skin = new NamespacedKey("sgchoujiang", "skin");
        String id = from.getPersistentDataContainer().get(skin, PersistentDataType.STRING);
        if (id == null || !from.hasItemModel()) {
            return;
        }
        PersistentDataContainer pdc = to.getPersistentDataContainer();
        pdc.set(skin, PersistentDataType.STRING, id);
        if (to.hasEnchantmentGlintOverride()) {
            pdc.set(new NamespacedKey("sgchoujiang", "skin_glint"), PersistentDataType.BOOLEAN, to.getEnchantmentGlintOverride());
        }
        to.setItemModel(from.getItemModel());
        to.setEnchantmentGlintOverride(true);
    }

    /** 给装备加上配置里的自带附魔（已有更高等级的保留高的）。 */
    static void applyEnchants(ItemMeta meta, GearCatalog.Piece piece) {
        for (Map.Entry<String, Integer> en : piece.enchants().entrySet()) {
            org.bukkit.enchantments.Enchantment e = enchant(en.getKey());
            if (e != null && meta.getEnchantLevel(e) < en.getValue()) {
                meta.addEnchant(e, en.getValue(), true);
            }
        }
    }

    static List<String> setEffects(GearCatalog cat, int level) {
        List<String> out = new ArrayList<>();
        double health = 0;   // 高档的生命盖掉低档的，只写最高那个
        double global = 0;
        for (GearCatalog.Tier t : cat.tiers().values()) {
            if (t.level() <= level) {
                health = Math.max(health, t.setHealth());
                global = Math.max(global, t.setHealthGlobal());
            }
        }
        if (global > 0) {
            out.add("&8 - &f生命 +" + fmt(global) + " 点，所有世界都有");
        }
        if (health > global) {
            out.add("&8 - &f刷怪区里 +" + fmt(health) + " 点生命");
        }
        for (GearCatalog.Tier t : cat.tiers().values()) {
            if (t.level() > level) {
                break;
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
            if (t.guardCooldown() > 0) {
                out.add("&8 - &e圣佑&f：致命一击保住 1 颗心，" + fmt(t.guardSeconds()) + " 秒内不受伤");
                out.add("&8   &7每 " + t.guardCooldown() / 60 + " 分钟一次，深渊之塔里也有，PVP 里没有");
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
            List<String> lore = new ArrayList<>(describe(cat, piece, on == null ? "?" : on, meta.getPersistentDataContainer()));
            Long serial = meta.getPersistentDataContainer().get(ShenqiStore.SERIAL, PersistentDataType.LONG);
            if (serial != null) {
                lore.add("&8神器编号 #" + serial);
            }
            meta.lore(lines(lore));
            applyLook(meta, cat, piece);
            it.setItemMeta(meta);
            inv.setItem(i, it);
        }
    }

    static ItemStack create(GearCatalog cat, GearCatalog.Piece piece, Player owner) {
        ItemStack it = new ItemStack(piece.material());
        ItemMeta meta = it.getItemMeta();
        meta.displayName(c(displayName(cat, piece)));
        meta.lore(lines(describe(cat, piece, owner.getName(), meta.getPersistentDataContainer())));
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE);
        applyEnchants(meta, piece);
        applyAttributes(meta, piece);
        Shenqi.applyAttributes(meta, piece);
        applyLook(meta, cat, piece);
        if (piece.ability() != null) {
            meta.setEnchantmentGlintOverride(true);
        }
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

    /** 这一格是不是这种材料：MythicMobs 物品按内部名；原版物品要求不是兑换装备、不是 MythicMobs 物品。 */
    static boolean matches(ItemStack it, String key) {
        if (it == null || it.getType().isAir()) {
            return false;
        }
        if (GearCatalog.vanilla(key)) {
            return it.getType() == GearCatalog.vanillaMaterial(key) && !isGear(it) && mythicType(it) == null;
        }
        return key.equals(mythicType(it));
    }

    static int count(Player p, String mythicId) {
        int n = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) {
            if (matches(it, mythicId)) {
                n += it.getAmount();
            }
        }
        return n;
    }

    static void take(Player p, String mythicId, int amount) {
        ItemStack[] st = p.getInventory().getStorageContents();
        for (int i = 0; i < st.length && amount > 0; i++) {
            ItemStack it = st[i];
            if (!matches(it, mythicId)) {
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
            if (GearCatalog.vanilla(e.getKey())) {
                continue;   // 原版物品（如钻石镐）不返
            }
            int n = (int) Math.floor(e.getValue() * cat.salvageRatio());
            if (n > 0) {
                out.put(e.getKey(), n);
            }
        }
        return out;
    }
}
