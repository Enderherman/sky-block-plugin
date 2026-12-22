package pw.mc1800.sg.shop;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

/** 回收价目表（recycle.yml）。疲劳值和额度都按「基础物品个数」记。 */
final class Catalog {

    /** MythicMobs 物品在 PDC 里记的内部名（MythicMobs API 不可用时的后备）。 */
    static final NamespacedKey MYTHIC_TYPE = new NamespacedKey("mythicmobs", "type");

    /** MythicMobs 的 ItemManager 和 getMythicTypeFromItem（反射拿，SG-Shop 不依赖 MythicMobs）。 */
    private static Object mythicItems;
    private static java.lang.reflect.Method mythicTypeOf;
    private static boolean mythicTried;

    /** 物品的 MythicMobs 内部名；不是 MythicMobs 物品返回 null。只认 MythicMobs 写进物品的数据，不认名字（防铁砧改名冒充）。 */
    static String mythicId(ItemStack it, ItemMeta meta) {
        if (!mythicTried) {
            mythicTried = true;
            try {
                Class<?> mb = Class.forName("io.lumine.mythic.bukkit.MythicBukkit");
                Object inst = mb.getMethod("inst").invoke(null);
                mythicItems = inst.getClass().getMethod("getItemManager").invoke(inst);
                mythicTypeOf = mythicItems.getClass().getMethod("getMythicTypeFromItem", ItemStack.class);
            } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
                mythicItems = null;
                mythicTypeOf = null;
            }
        }
        if (mythicTypeOf != null) {
            try {
                Object r = mythicTypeOf.invoke(mythicItems, it);
                if (r != null && !r.toString().isBlank()) {
                    return r.toString();
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // 落到 PDC
            }
        }
        if (meta == null) {
            return null;
        }
        String id = meta.getPersistentDataContainer().get(MYTHIC_TYPE, PersistentDataType.STRING);
        return id == null || id.isBlank() ? null : id;
    }

    record Category(String id, String name, Material icon) {
    }

    /** 一种物品折算成多少个基础物品、单价倍率（熟肉 1.25）。 */
    record Entry(double count, double priceMult) {
    }

    record Mythic(String id, Material material, String name) {
    }

    static final class Group {
        final String id;
        final String name;
        final String category;
        final Material icon;
        final int unit;
        final double price;
        final double quotaUnits;
        final boolean decay;
        final boolean dynamic;
        final Map<Material, Entry> materials;
        final List<Mythic> mythic;

        Group(String id, String name, String category, Material icon, int unit, double price, double quotaUnits,
              boolean decay, boolean dynamic, Map<Material, Entry> materials, List<Mythic> mythic) {
            this.id = id;
            this.name = name;
            this.category = category;
            this.icon = icon;
            this.unit = unit;
            this.price = price;
            this.quotaUnits = quotaUnits;
            this.decay = decay;
            this.dynamic = dynamic;
            this.materials = materials;
            this.mythic = mythic;
        }

        /** 每个基础物品的单价。 */
        double pricePerItem() {
            return price / unit;
        }

        /** 满价额度（基础物品个数）；不递减时为 0。 */
        double quotaItems() {
            return decay ? quotaUnits * unit : 0;
        }

        String unitName() {
            return unit == 64 ? "组" : unit == 1 ? "个" : unit + "个";
        }
    }

    record Match(Group group, double count, double priceMult) {
    }

    private final Map<String, Category> categories = new LinkedHashMap<>();
    private final Map<String, Group> groups = new LinkedHashMap<>();
    private final Map<Material, Group> byMaterial = new EnumMap<>(Material.class);
    private final List<Group> mythicGroups = new ArrayList<>();

    static Catalog load(YamlConfiguration yml, Logger log) {
        Catalog c = new Catalog();
        ConfigurationSection cats = yml.getConfigurationSection("categories");
        if (cats != null) {
            for (String id : cats.getKeys(false)) {
                ConfigurationSection s = cats.getConfigurationSection(id);
                if (s == null) {
                    continue;
                }
                c.categories.put(id, new Category(id, s.getString("name", id), mat(s.getString("icon"), Material.CHEST, log)));
            }
        }
        ConfigurationSection gs = yml.getConfigurationSection("groups");
        if (gs == null) {
            log.warning("recycle.yml 没有 groups 段，回收价目表为空");
            return c;
        }
        for (String id : gs.getKeys(false)) {
            ConfigurationSection s = gs.getConfigurationSection(id);
            if (s == null) {
                continue;
            }
            Map<Material, Entry> mats = new EnumMap<>(Material.class);
            ConfigurationSection ms = s.getConfigurationSection("materials");
            if (ms != null) {
                for (String key : ms.getKeys(false)) {
                    Material m = Material.matchMaterial(key);
                    if (m == null) {
                        log.warning("recycle.yml " + id + "：不认识的物品 " + key + "，已跳过");
                        continue;
                    }
                    double count;
                    double mult = 1.0;
                    if (ms.isConfigurationSection(key)) {
                        count = ms.getDouble(key + ".count", 1);
                        mult = ms.getDouble(key + ".price-mult", 1);
                    } else {
                        count = ms.getDouble(key, 1);
                    }
                    mats.put(m, new Entry(count, mult));
                }
            }
            List<Mythic> myth = new ArrayList<>();
            for (Map<?, ?> m : s.getMapList("mythic")) {
                Object mid = m.get("id");
                Object mm = m.get("material");
                Object mn = m.get("name");
                myth.add(new Mythic(mid == null ? "" : mid.toString(),
                        mm == null ? null : Material.matchMaterial(mm.toString()),
                        mn == null ? "" : mn.toString()));
            }
            Material icon = mat(s.getString("icon"), mats.isEmpty()
                    ? (myth.isEmpty() || myth.getFirst().material() == null ? Material.PAPER : myth.getFirst().material())
                    : mats.keySet().iterator().next(), log);
            Group g = new Group(id, s.getString("name", id), s.getString("category", "other"), icon,
                    Math.max(1, s.getInt("unit", 1)), s.getDouble("price", 0), s.getDouble("quota", 0),
                    s.getBoolean("decay", true), s.getBoolean("dynamic", true), mats, List.copyOf(myth));
            if (g.price <= 0) {
                log.warning("recycle.yml " + id + "：price 必须大于 0，已跳过");
                continue;
            }
            c.groups.put(id, g);
            for (Material m : mats.keySet()) {
                Group old = c.byMaterial.put(m, g);
                if (old != null) {
                    log.warning("recycle.yml：" + m + " 同时出现在 " + old.id + " 和 " + id + "，按 " + id + " 算");
                }
            }
            if (!myth.isEmpty()) {
                c.mythicGroups.add(g);
            }
        }
        return c;
    }

    private static Material mat(String s, Material def, Logger log) {
        if (s == null) {
            return def;
        }
        Material m = Material.matchMaterial(s);
        if (m == null) {
            log.warning("recycle.yml：不认识的图标 " + s);
            return def;
        }
        return m;
    }

    Collection<Category> categories() {
        return categories.values();
    }

    Collection<Group> groups() {
        return groups.values();
    }

    Group group(String id) {
        return groups.get(id);
    }

    List<Group> groupsIn(String category) {
        List<Group> out = new ArrayList<>();
        for (Group g : groups.values()) {
            if (g.category.equals(category)) {
                out.add(g);
            }
        }
        return out;
    }

    /** 这个物品能不能回收、归哪组。改过名、带说明、附魔的普通物品一律不收。 */
    Match match(ItemStack it) {
        if (it == null || it.getType().isAir() || it.getAmount() <= 0) {
            return null;
        }
        ItemMeta meta = it.getItemMeta();
        String mythicId = mythicId(it, meta);
        if (mythicId != null) {
            for (Group g : mythicGroups) {
                for (Mythic m : g.mythic) {
                    if (!m.id().isEmpty() && m.id().equalsIgnoreCase(mythicId)) {
                        return new Match(g, 1, 1);
                    }
                }
            }
            return null;
        }
        if (meta != null && (meta.hasCustomName() || meta.hasItemName() || meta.hasLore() || meta.hasEnchants())) {
            return null;
        }
        // 有耐久的物品（鞘翅、三叉戟等）只收满耐久的
        if (meta instanceof org.bukkit.inventory.meta.Damageable d && d.hasDamage() && d.getDamage() > 0) {
            return null;
        }
        Group g = byMaterial.get(it.getType());
        if (g == null) {
            return null;
        }
        Entry e = g.materials.get(it.getType());
        return new Match(g, e.count(), e.priceMult());
    }

    /** 这个材质（原版、没改名）能不能回收：返回回收项，不收返回 null。给商店界面显示「系统回收价」用。 */
    Group groupOf(Material m) {
        return byMaterial.get(m);
    }

    static String fmt(double v) {
        if (Math.abs(v - Math.rint(v)) < 1e-9) {
            return String.valueOf((long) Math.rint(v));
        }
        return String.format(Locale.ROOT, "%.2f", v);
    }
}
