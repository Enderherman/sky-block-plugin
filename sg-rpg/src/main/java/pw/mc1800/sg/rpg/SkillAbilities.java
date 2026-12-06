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
 * 快速上钩：鱼上钩等待时间 -value%。
 * 需要在 AuraSkills 的 skills.yml 里把 sgrpg/xxx 加进对应技能的 abilities 列表。
 */
final class SkillAbilities implements Listener {

    static final String NS = "sgrpg";
    private final RpgPlugin plugin;
    private final NamespacedKey speedKey;
    private java.util.Set<String> disabledWorlds = java.util.Set.of();
    private CustomAbility pickSpeed, shovelSpeed, axeSpeed, quickHook;

    SkillAbilities(RpgPlugin plugin) {
        this.plugin = plugin;
        this.speedKey = new NamespacedKey(plugin, "skill_dig_speed");
    }

    void register() {
        org.bukkit.plugin.Plugin as = plugin.getServer().getPluginManager().getPlugin("AuraSkills");
        if (as != null) {
            java.io.File f = new java.io.File(as.getDataFolder(), "config.yml");
            disabledWorlds = new java.util.HashSet<>(org.bukkit.configuration.file.YamlConfiguration
                    .loadConfiguration(f).getStringList("disabled_worlds"));
        }
        NamespacedRegistry reg = AuraSkillsApi.get().useRegistry(NS, plugin.getDataFolder());
        pickSpeed = speed("pick_speed", "熟练挖掘", "持有镐时挖掘速度提升 {value}%", "+{value}% 镐挖掘速度 ", 4);
        shovelSpeed = speed("shovel_speed", "熟练挖掘·铲", "持有铲时挖掘速度提升 {value}%", "+{value}% 铲挖掘速度 ", 4);
        axeSpeed = speed("axe_speed", "熟练砍伐", "持有斧时挖掘速度提升 {value}%", "+{value}% 斧挖掘速度 ", 6);
        quickHook = CustomAbility.builder(NamespacedId.of(NS, "quick_hook"))
                .displayName("快速上钩")
                .description("钓鱼时鱼上钩的等待时间减少 {value}%")
                .info("-{value}% 上钩等待 ")
                .baseValue(5).valuePerLevel(2.5).unlock(5).levelUp(5).maxLevel(0).build();
        for (CustomAbility a : List.of(pickSpeed, shovelSpeed, axeSpeed, quickHook)) reg.registerAbility(a);
    }

    private static CustomAbility speed(String id, String name, String desc, String info, int unlock) {
        return CustomAbility.builder(NamespacedId.of(NS, id))
                .displayName(name).description(desc).info(info)
                .baseValue(5).valuePerLevel(2).unlock(unlock).levelUp(5).maxLevel(0).build();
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
        AttributeModifier old = inst.getModifier(speedKey);
        double amount = v / 100.0;
        if (old != null && Math.abs(old.getAmount() - amount) < 1e-6) return;
        if (old != null) inst.removeModifier(speedKey);
        if (amount > 0) inst.addTransientModifier(new AttributeModifier(speedKey, amount,
                AttributeModifier.Operation.ADD_SCALAR, EquipmentSlotGroup.ANY));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        AttributeInstance inst = e.getPlayer().getAttribute(Attribute.BLOCK_BREAK_SPEED);
        if (inst != null && inst.getModifier(speedKey) != null) inst.removeModifier(speedKey);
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
