package pw.mc1800.sg.rpg;

import dev.aurelium.auraskills.api.AuraSkillsApi;
import dev.aurelium.auraskills.api.ability.CustomAbility;
import dev.aurelium.auraskills.api.registry.NamespacedId;
import dev.aurelium.auraskills.api.registry.NamespacedRegistry;
import dev.aurelium.auraskills.api.user.SkillsUser;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlotGroup;

import java.util.List;

/**
 * 空岛实用的 AuraSkills 自定义被动（替换「拿工具打人更疼」那类）：
 * 熟练挖掘（镐）/ 熟练挖掘·铲（铲）/ 熟练砍伐（斧）：手持对应工具时挖掘速度 +value%；
 * 快速上钩：鱼上钩等待时间 -value%；深海寻宝：钓到刷怪战利品的概率 +value%；水性：水下憋气时间 +value%；
 * 爱惜镐子/铲子/斧头：value% 概率不掉耐久；矿脉狂热 / 伐木狂热：挖到矿石/原木时 value% 概率急迫；
 * 土行：持铲移动速度 +value%；连片收割：value% 概率把周围成熟的同种作物一起收了；
 * 怪物猎手（id 仍是 tower_hunter，改了玩家等级会丢）：对所有怪物伤害 +value%，不算玩家、动物和村民。
 * 需要在 AuraSkills 的 skills.yml 里把 sgrpg/xxx 加进对应技能的 abilities 列表。
 */
final class SkillAbilities implements Listener {

    static final String NS = "sgrpg";
    private final RpgPlugin plugin;
    private final NamespacedKey speedKey;
    private java.util.Set<String> disabledWorlds = java.util.Set.of();
    private CustomAbility pickSpeed, shovelSpeed, axeSpeed, quickHook;
    private CustomAbility towerCatch, breath, pickSave, shovelSave, axeSave, oreFever, timberFever, digSprint, farmRange, towerHunter;
    private final NamespacedKey breathKey;
    private final NamespacedKey sprintKey;
    private boolean harvesting;
    private boolean mythic;

    SkillAbilities(RpgPlugin plugin) {
        this.plugin = plugin;
        this.speedKey = new NamespacedKey(plugin, "skill_dig_speed");
        this.breathKey = new NamespacedKey(plugin, "skill_breath");
        this.sprintKey = new NamespacedKey(plugin, "skill_dig_sprint");
    }

    void register() {
        org.bukkit.plugin.Plugin as = plugin.getServer().getPluginManager().getPlugin("AuraSkills");
        if (as != null) {
            java.io.File f = new java.io.File(as.getDataFolder(), "config.yml");
            disabledWorlds = new java.util.HashSet<>(org.bukkit.configuration.file.YamlConfiguration
                    .loadConfiguration(f).getStringList("disabled_worlds"));
        }
        mythic = plugin.getServer().getPluginManager().getPlugin("MythicMobs") != null;
        NamespacedRegistry reg = AuraSkillsApi.get().useRegistry(NS, plugin.getDataFolder());
        pickSpeed = speed("pick_speed", "熟练挖掘", "持有镐时挖掘速度提升 {value}%", "+{value}% 镐挖掘速度 ", 4);
        shovelSpeed = speed("shovel_speed", "熟练挖掘·铲", "持有铲时挖掘速度提升 {value}%", "+{value}% 铲挖掘速度 ", 4);
        axeSpeed = speed("axe_speed", "熟练砍伐", "持有斧时挖掘速度提升 {value}%", "+{value}% 斧挖掘速度 ", 6);
        quickHook = CustomAbility.builder(NamespacedId.of(NS, "quick_hook"))
                .displayName("快速上钩")
                .description("钓鱼时鱼上钩的等待时间减少 {value}%")
                .info("-{value}% 上钩等待 ")
                .baseValue(5).valuePerLevel(2.5).unlock(5).levelUp(5).maxLevel(0).build();
        towerCatch = make("tower_catch", "深海寻宝", "钓到刷怪战利品的概率提高 {value}%", "+{value}% 钓到战利品概率 ", 10, 10, 3, 0);
        breath = make("breath", "水性", "水下憋气时间延长 {value}%", "+{value}% 水下憋气时间 ", 50, 25, 4, 0);
        pickSave = make("pick_save", "爱惜镐子", "用镐时有 {value}% 概率不掉耐久", "{value}% 镐不掉耐久 ", 5, 3, 2, 0);
        shovelSave = make("shovel_save", "爱惜铲子", "用铲时有 {value}% 概率不掉耐久", "{value}% 铲不掉耐久 ", 5, 3, 2, 0);
        axeSave = make("axe_save", "爱惜斧头", "用斧时有 {value}% 概率不掉耐久", "{value}% 斧不掉耐久 ", 5, 3, 2, 0);
        oreFever = make("ore_fever", "矿脉狂热", "用镐挖到矿石时有 {value}% 概率获得 8 秒急迫 II", "{value}% 挖矿石触发急迫 ", 10, 4, 5, 0);
        timberFever = make("timber_fever", "伐木狂热", "用斧砍原木时有 {value}% 概率获得 8 秒急迫 II", "{value}% 砍原木触发急迫 ", 5, 2, 5, 0);
        digSprint = make("dig_sprint", "土行", "手里拿铲时移动速度提升 {value}%", "+{value}% 持铲移动速度 ", 4, 1, 5, 0);
        farmRange = make("farm_range", "连片收割", "收成熟作物时有 {value}% 概率把周围 3×3 的同种成熟作物一起收了", "{value}% 连片收割 ", 10, 5, 4, 19);
        towerHunter = make("tower_hunter", "怪物猎手", "对怪物的伤害提升 {value}%", "+{value}% 怪物伤害", 3, 1.5, 5, 0);
        for (CustomAbility a : List.of(pickSpeed, shovelSpeed, axeSpeed, quickHook, towerCatch, breath, pickSave, shovelSave,
                axeSave, oreFever, timberFever, digSprint, farmRange, towerHunter)) reg.registerAbility(a);
    }

    private static CustomAbility speed(String id, String name, String desc, String info, int unlock) {
        return CustomAbility.builder(NamespacedId.of(NS, id))
                .displayName(name).description(desc).info(info)
                .baseValue(5).valuePerLevel(2).unlock(unlock).levelUp(5).maxLevel(0).build();
    }

    private static CustomAbility make(String id, String name, String desc, String info, double base, double per, int unlock, int max) {
        return CustomAbility.builder(NamespacedId.of(NS, id)).displayName(name).description(desc).info(info)
                .baseValue(base).valuePerLevel(per).unlock(unlock).levelUp(5).maxLevel(max).build();
    }

    /** 深海寻宝：钓到刷怪战利品概率的倍数。 */
    double fishLootMultiplier(Player p) {
        return 1 + value(p, towerCatch) / 100.0;
    }

    private boolean roll(Player p, CustomAbility a) {
        double v = value(p, a);
        return v > 0 && java.util.concurrent.ThreadLocalRandom.current().nextDouble() * 100 < v;
    }

    private double value(Player p, CustomAbility a) {
        if (a == null || !a.isEnabled()) return 0;
        if (disabledWorlds.contains(p.getWorld().getName())) return 0;
        SkillsUser u = AuraSkillsApi.get().getUser(p.getUniqueId());
        if (u == null || !u.isLoaded()) return 0;
        int lv = u.getAbilityLevel(a);
        return lv <= 0 ? 0 : a.getValue(lv);
    }

    /** 每秒刷新：按手持工具给挖掘速度属性加/去修饰。 */
    void tick() {
        for (Player p : plugin.getServer().getOnlinePlayers()) apply(p);
    }

    private void apply(Player p) {
        AttributeInstance inst = p.getAttribute(Attribute.BLOCK_BREAK_SPEED);
        if (inst == null) return;
        Material m = p.getInventory().getItemInMainHand().getType();
        String n = m.name();
        double v = 0;
        if (n.endsWith("_PICKAXE")) v = value(p, pickSpeed);
        else if (n.endsWith("_SHOVEL")) v = value(p, shovelSpeed);
        else if (n.endsWith("_AXE")) v = value(p, axeSpeed);
        set(inst, speedKey, v / 100.0, AttributeModifier.Operation.ADD_SCALAR);
        set(p.getAttribute(Attribute.OXYGEN_BONUS), breathKey, value(p, breath) / 100.0, AttributeModifier.Operation.ADD_NUMBER);
        set(p.getAttribute(Attribute.MOVEMENT_SPEED), sprintKey, n.endsWith("_SHOVEL") ? value(p, digSprint) / 100.0 : 0,
                AttributeModifier.Operation.ADD_SCALAR);
    }

    private static void set(AttributeInstance inst, NamespacedKey key, double amount, AttributeModifier.Operation op) {
        if (inst == null) return;
        AttributeModifier old = inst.getModifier(key);
        if (old == null ? amount <= 0 : Math.abs(old.getAmount() - amount) < 1e-6) return;
        if (old != null) inst.removeModifier(key);
        if (amount > 0) inst.addTransientModifier(new AttributeModifier(key, amount, op, EquipmentSlotGroup.ANY));
    }

    private static String heldName(Player p) {
        return p.getInventory().getItemInMainHand().getType().name();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDurability(org.bukkit.event.player.PlayerItemDamageEvent e) {
        String n = e.getItem().getType().name();
        CustomAbility a = n.endsWith("_PICKAXE") ? pickSave : n.endsWith("_SHOVEL") ? shovelSave : n.endsWith("_AXE") ? axeSave : null;
        if (a != null && roll(e.getPlayer(), a)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(org.bukkit.event.block.BlockBreakEvent e) {
        Player p = e.getPlayer();
        org.bukkit.block.Block b = e.getBlock();
        String held = heldName(p);
        String type = b.getType().name();
        if (held.endsWith("_PICKAXE") && (type.endsWith("_ORE") || type.equals("ANCIENT_DEBRIS"))) {
            if (roll(p, oreFever)) haste(p);
        } else if (held.endsWith("_AXE") && org.bukkit.Tag.LOGS.isTagged(b.getType())) {
            if (roll(p, timberFever)) haste(p);
        } else if (!harvesting && !p.isSneaking() && ripe(b) && roll(p, farmRange)) {
            Material crop = b.getType();
            plugin.getServer().getScheduler().runTask(plugin, () -> harvestAround(p, b, crop));
        }
    }

    private static void haste(Player p) {
        p.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.HASTE, 160, 1, false, false, true));
    }

    private static boolean ripe(org.bukkit.block.Block b) {
        return org.bukkit.Tag.CROPS.isTagged(b.getType()) && b.getBlockData() instanceof org.bukkit.block.data.Ageable g
                && g.getAge() >= g.getMaximumAge();
    }

    /** 用玩家身份破坏（走领地/地皮保护、掉落和技能经验都和亲手挖一样）。 */
    private void harvestAround(Player p, org.bukkit.block.Block center, Material crop) {
        if (!p.isOnline() || !p.getWorld().equals(center.getWorld())) return;
        harvesting = true;
        try {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    org.bukkit.block.Block b = center.getRelative(dx, 0, dz);
                    if ((dx != 0 || dz != 0) && b.getType() == crop && ripe(b)) p.breakBlock(b);
                }
            }
        } finally {
            harvesting = false;
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(org.bukkit.event.entity.EntityDamageByEntityEvent e) {
        Player p = e.getDamager() instanceof Player d ? d
                : e.getDamager() instanceof org.bukkit.entity.Projectile pr && pr.getShooter() instanceof Player s ? s : null;
        if (p == null || e.getEntity() instanceof Player || !monster(e.getEntity())) return;
        double v = value(p, towerHunter);
        if (v > 0) e.setDamage(e.getDamage() * (1 + v / 100.0));
    }

    private boolean monster(org.bukkit.entity.Entity e) {
        return e instanceof org.bukkit.entity.Enemy
                || mythic && io.lumine.mythic.bukkit.MythicBukkit.inst().getMobManager().isMythicMob(e);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        AttributeInstance inst = e.getPlayer().getAttribute(Attribute.BLOCK_BREAK_SPEED);
        if (inst != null && inst.getModifier(speedKey) != null) inst.removeModifier(speedKey);
        set(e.getPlayer().getAttribute(Attribute.OXYGEN_BONUS), breathKey, 0, AttributeModifier.Operation.ADD_NUMBER);
        set(e.getPlayer().getAttribute(Attribute.MOVEMENT_SPEED), sprintKey, 0, AttributeModifier.Operation.ADD_SCALAR);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent e) {
        if (e.getState() != PlayerFishEvent.State.FISHING) return;
        double v = value(e.getPlayer(), quickHook);
        if (v <= 0) return;
        double f = Math.max(0.1, 1 - v / 100.0);
        FishHook hook = e.getHook();
        int min = Math.max(1, (int) Math.round(hook.getMinWaitTime() * f));
        int max = Math.max(min, (int) Math.round(hook.getMaxWaitTime() * f));
        hook.setWaitTime(min, max);
    }
}
