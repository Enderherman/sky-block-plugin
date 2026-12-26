package pw.mc1800.sg.rpg;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.logging.Logger;

/** gear.yml 读出来的兑换装备目录（不可变）。 */
record GearCatalog(Set<String> pveWorlds, Set<String> effectWorlds, boolean effectMythicOnly, double salvageRatio, double maxReduction, int broadcastTier, String broadcast,
                   Map<String, String> materials, Map<Integer, Tier> tiers, Map<String, Piece> pieces,
                   Set<String> auctionCommands, Set<String> auctionSubcommands,
                   List<String> shenqiDisabledWorlds, int shenqiTier,
                   double recoverRatio, int recoverCooldownHours,
                   Set<String> weaponAbilityWorlds, List<String> refreshMaterials) {

    enum Slot {
        SWORD, AXE, BOW, CROSSBOW, SPEAR, MACE, TRIDENT, HELMET, CHESTPLATE, LEGGINGS, BOOTS, PICKAXE, TRINKET;

        /** 吃「对怪物伤害」加成的武器。 */
        boolean weapon() {
            return this == SWORD || this == AXE || this == BOW || this == CROSSBOW || this == SPEAR || this == MACE || this == TRIDENT;
        }

        /** 拿在手里近战算加成的（弓和弩只有射出的箭算）。 */
        boolean melee() {
            return weapon() && this != BOW && this != CROSSBOW;
        }

        boolean armor() {
            return this == HELMET || this == CHESTPLATE || this == LEGGINGS || this == BOOTS;
        }
    }

    record Tier(int level, String name, String color, Material icon, int minRank, int minFighting, String requireText,
                double damageBonus, double swordLifesteal, double reduction, double setHealth, double setHealthGlobal, boolean witherImmune,
                double poisonMultiplier, double fireMultiplier, boolean noKnockback, double worldBossBonus,
                double worldBossScale, int guardCooldown, double guardSeconds, String armorLook) {
    }

    /** cost 的键：MythicMobs 物品内部名，或 minecraft:xxx 表示原版物品（如 minecraft:diamond_pickaxe）。 */
    record Piece(String id, int tier, Slot slot, Material material, String name, String upgradeFrom,
                 Map<String, Integer> cost, double gold, Map<String, Integer> enchants, Map<String, Integer> heldEffects,
                 double rightClickHeal, int cooldownSeconds, List<String> description,
                 double attackDamage, double attackSpeed, double blinkDistance,
                 boolean chestSell, String menuPage, int menuSlot, String ability, Map<String, Object> params) {

        /** 神器参数（gear.yml pieces.<id>.params）。 */
        double num(String k, double def) {
            Object o = params.get(k);
            return o instanceof Number n ? n.doubleValue() : def;
        }

        boolean flag(String k, boolean def) {
            Object o = params.get(k);
            return o instanceof Boolean b ? b : def;
        }

        List<String> list(String k) {
            Object o = params.get(k);
            List<String> out = new ArrayList<>();
            if (o instanceof List<?> l) {
                for (Object x : l) {
                    out.add(String.valueOf(x));
                }
            }
            return out;
        }

        Map<String, String> map(String k) {
            Map<String, String> out = new LinkedHashMap<>();
            Object o = params.get(k);
            if (o instanceof ConfigurationSection cs) {
                for (String key : cs.getKeys(false)) {
                    out.put(key, cs.getString(key));
                }
            } else if (o instanceof Map<?, ?> m) {
                for (Map.Entry<?, ?> e : m.entrySet()) {
                    out.put(String.valueOf(e.getKey()), String.valueOf(e.getValue()));
                }
            }
            return out;
        }
    }

    static boolean vanilla(String key) {
        return key.toLowerCase(Locale.ROOT).startsWith("minecraft:");
    }

    static Material vanillaMaterial(String key) {
        return Material.matchMaterial(key.substring("minecraft:".length()));
    }

    private static Map<String, Integer> intMap(ConfigurationSection cs) {
        Map<String, Integer> m = new LinkedHashMap<>();
        if (cs != null) {
            for (String k : cs.getKeys(false)) {
                m.put(k, cs.getInt(k));
            }
        }
        return java.util.Collections.unmodifiableMap(m);
    }

    static GearCatalog load(YamlConfiguration y, Logger log) {
        Map<String, String> mats = new LinkedHashMap<>();
        ConfigurationSection ms = y.getConfigurationSection("materials");
        if (ms != null) {
            for (String k : ms.getKeys(false)) {
                mats.put(k, ms.getString(k, k));
            }
        }
        Map<Integer, Tier> tiers = new TreeMap<>();
        ConfigurationSection ts = y.getConfigurationSection("tiers");
        if (ts != null) {
            for (String k : ts.getKeys(false)) {
                ConfigurationSection t = ts.getConfigurationSection(k);
                int lv;
                try {
                    lv = Integer.parseInt(k);
                } catch (NumberFormatException e) {
                    log.warning("gear.yml tiers." + k + " 不是数字，已跳过");
                    continue;
                }
                if (t == null) {
                    continue;
                }
                Material icon = Material.matchMaterial(t.getString("icon", "IRON_SWORD"));
                tiers.put(lv, new Tier(lv, t.getString("name", "T" + lv), t.getString("color", "&f"),
                        icon == null ? Material.IRON_SWORD : icon,
                        t.getInt("require.rank", 0), t.getInt("require.fighting", 0), t.getString("require-text", ""),
                        t.getDouble("damage-bonus", 0),
                        t.getDouble("sword-lifesteal", 0),
                        t.getDouble("reduction", 0), t.getDouble("set-health", 0), t.getDouble("set-health-global", 0),
                        t.getBoolean("wither-immune", false), t.getDouble("poison-multiplier", 1),
                        t.getDouble("fire-multiplier", 1), t.getBoolean("no-knockback", false),
                        t.getDouble("world-boss-bonus", 0), t.getDouble("world-boss-scale", 1),
                        t.getInt("guard-cooldown", 0), t.getDouble("guard-seconds", 2),
                        t.getString("armor-look", null)));
            }
        }
        Map<String, Piece> pieces = new LinkedHashMap<>();
        ConfigurationSection ps = y.getConfigurationSection("pieces");
        if (ps != null) {
            for (String id : ps.getKeys(false)) {
                ConfigurationSection p = ps.getConfigurationSection(id);
                if (p == null) {
                    continue;
                }
                try {
                    Material m = Material.matchMaterial(p.getString("material", ""));
                    if (m == null) {
                        throw new IllegalArgumentException("material 不认识");
                    }
                    int tier = p.getInt("tier");
                    if (!tiers.containsKey(tier)) {
                        throw new IllegalArgumentException("tier " + tier + " 没定义");
                    }
                    Map<String, Integer> cost = new LinkedHashMap<>();
                    ConfigurationSection cs = p.getConfigurationSection("cost");
                    if (cs != null) {
                        for (String mk : cs.getKeys(false)) {
                            if (vanilla(mk) && vanillaMaterial(mk) == null) {
                                throw new IllegalArgumentException("原版物品不认识：" + mk);
                            }
                            if (!mats.containsKey(mk) && !vanilla(mk)) {
                                log.warning("gear.yml pieces." + id + " 用了没在 materials 里的材料 " + mk);
                            }
                            cost.put(mk, cs.getInt(mk));
                        }
                    }
                    pieces.put(id, new Piece(id, tier, Slot.valueOf(p.getString("slot", "SWORD").toUpperCase(Locale.ROOT)),
                            m, p.getString("name", id), p.getString("upgrade-from", null), java.util.Collections.unmodifiableMap(cost),
                            p.getDouble("gold", 0), intMap(p.getConfigurationSection("enchants")),
                            intMap(p.getConfigurationSection("held-effects")),
                            p.getDouble("right-click-heal", 0), p.getInt("cooldown-seconds", 0),
                            List.copyOf(p.getStringList("description")),
                            p.getDouble("attack-damage", 0), p.getDouble("attack-speed", 0),
                            p.getDouble("right-click-blink", 0),
                            p.getBoolean("left-click-sell-chest", false), p.getString("menu-page", null), p.getInt("menu-slot", -1),
                            p.getString("ability", null),
                            p.getConfigurationSection("params") == null ? Map.of()
                                    : java.util.Collections.unmodifiableMap(p.getConfigurationSection("params").getValues(false))));
                } catch (RuntimeException e) {
                    log.warning("gear.yml pieces." + id + " 写错了（" + e.getMessage() + "），已跳过");
                }
            }
        }
        for (Piece p : pieces.values()) {
            if (p.upgradeFrom() != null && !pieces.containsKey(p.upgradeFrom())) {
                log.warning("gear.yml pieces." + p.id() + " 的 upgrade-from " + p.upgradeFrom() + " 不存在");
            }
        }
        List<String> abilityWorlds = y.getStringList("weapon-ability-worlds");
        if (!y.contains("weapon-ability-worlds")) {
            abilityWorlds = ABILITY_WORLDS;
            log.warning("gear.yml 没写 weapon-ability-worlds，重锤腾空和三叉戟落雷先按默认世界 " + abilityWorlds);
        }
        return new GearCatalog(Set.copyOf(lower(y.getStringList("pve-worlds"), false)),
                Set.copyOf(lower(y.getStringList("effect-worlds"), false)), y.getBoolean("effect-mythic-only", false),
                y.getDouble("salvage-ratio", 0.85),
                y.getDouble("max-reduction", 0.8), y.getInt("broadcast-tier", 3), y.getString("broadcast", ""),
                mats, tiers, pieces,
                Set.copyOf(lower(y.getStringList("auction-commands"), true)),
                Set.copyOf(lower(y.getStringList("auction-subcommands"), true)),
                List.copyOf(y.getStringList("shenqi-disabled-worlds")), y.getInt("shenqi-tier", 5),
                y.getDouble("shenqi-recover-ratio", 0.10), y.getInt("shenqi-recover-cooldown-hours", 24),
                Set.copyOf(abilityWorlds), List.copyOf(y.getStringList("refresh-materials")));
    }

    /** gear.yml 没写 weapon-ability-worlds 时用。 */
    private static final List<String> ABILITY_WORLDS = List.of("shuaguai", "shenyuan",
            "ziyuan", "ziyuan_nether", "ziyuan_the_end", "lingdi", "lingdi_nether", "lingdi_the_end", "jianzhu", "gonghui");

    private static List<String> lower(List<String> in, boolean lower) {
        List<String> out = new ArrayList<>();
        for (String s : in) {
            out.add(lower ? s.toLowerCase(Locale.ROOT) : s);
        }
        return out;
    }

    Tier tier(int level) {
        return tiers.get(level);
    }

    /** 这件武器对怪物的伤害加成：params.damage-bonus 优先，没写就按档位。 */
    double damageBonus(Piece p) {
        Tier t = tiers.get(p.tier());
        return p.num("damage-bonus", t == null ? 0 : t.damageBonus());
    }

    List<Piece> piecesOf(int tier) {
        List<Piece> l = new ArrayList<>();
        for (Piece p : pieces.values()) {
            if (p.tier() == tier) {
                l.add(p);
            }
        }
        return l;
    }

    String materialName(String id) {
        if (materials.containsKey(id)) {
            return materials.get(id);
        }
        return vanilla(id) ? "&f" + id.substring("minecraft:".length()) : id;
    }
}
