package pw.mc1800.sg.taoyuan;

import dev.jsinco.brewery.api.brew.BrewManager;
import dev.jsinco.brewery.api.util.CancelState;
import dev.jsinco.brewery.bukkit.api.TheBrewingProjectApi;
import dev.jsinco.brewery.bukkit.api.event.BrewConsumeEvent;
import dev.jsinco.brewery.bukkit.api.event.PermissibleBreweryEvent;
import dev.jsinco.brewery.bukkit.api.event.structure.BarrelCreateEvent;
import dev.jsinco.brewery.bukkit.api.event.structure.BreweryCreateEvent;
import dev.jsinco.brewery.bukkit.api.event.structure.CauldronAccessEvent;
import dev.jsinco.brewery.bukkit.api.event.structure.CauldronCreateEvent;
import dev.jsinco.brewery.bukkit.api.event.structure.BarrelAccessEvent;
import dev.jsinco.brewery.bukkit.api.event.structure.DistilleryAccessEvent;
import dev.jsinco.brewery.bukkit.api.event.structure.DistilleryCreateEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;

/**
 * 接 TheBrewingProject：煮、蒸、陈酿都是它做的，这里只管三件事：
 * 酒坊没开张时不让开始酿；别人领地和地皮里的锅、桶、蒸馏器不让碰（它自己不认识 Residence 和 PlotSquared）；喝下去给我们的加成。
 */
final class TbpHook implements Listener {

    private final TaoyuanPlugin plugin;
    private final Land land;

    TbpHook(TaoyuanPlugin plugin) {
        this.plugin = plugin;
        this.land = new Land(plugin);
    }

    private static BrewManager<ItemStack> brews() {
        TheBrewingProjectApi api = Bukkit.getServicesManager().load(TheBrewingProjectApi.class);
        return api == null ? null : api.getBrewManager();
    }

    /** 这瓶是哪种酒，不是酿好的酒返回 null。 */
    static String brew(ItemStack it) {
        BrewManager<ItemStack> m = brews();
        return m == null ? null : m.brewName(it).orElse(null);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrink(BrewConsumeEvent e) {
        String id = brew(e.getItem());
        Drink d = id == null ? null : plugin.drinks().get(id);
        if (d != null) {
            plugin.buffs().drink(e.getPlayer(), d, brews().brewScore(e.getItem()).orElse(0.0));
        }
    }

    // ---------- 没开张不能酿 ----------

    @EventHandler(priority = EventPriority.LOW)
    public void onCauldron(CauldronCreateEvent e) {
        create(e, false);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onBarrel(BarrelCreateEvent e) {
        create(e, true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onDistillery(DistilleryCreateEvent e) {
        create(e, true);
    }

    private void create(BreweryCreateEvent e, boolean tell) {
        if (!plugin.project().opened("jiufang")) {
            // 方块照样能放，只是不当成酿酒的东西；锅是平常也会点的，不提示
            e.setCancelState(tell ? new CancelState.PermissionDenied(Text.c("&6[酒坊] &7酒坊还没开张，等食肆开张一周后就能酿酒了。")) : new CancelState.Cancelled());
        } else if (e.getPlayer() != null) {
            guard(e, e.getPlayer(), e.getLocation());
        }
    }

    // ---------- 领地和地皮 ----------

    @EventHandler(priority = EventPriority.LOW)
    public void onUseCauldron(CauldronAccessEvent e) {
        guard(e, e.getPlayer(), e.getLocation());
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onUseBarrel(BarrelAccessEvent e) {
        guard(e, e.getPlayer(), e.getLocation());
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onUseDistillery(DistilleryAccessEvent e) {
        guard(e, e.getPlayer(), e.getLocation());
    }

    private void guard(PermissibleBreweryEvent e, Player p, Location l) {
        if (!land.canUse(p, l)) {
            e.setCancelState(new CancelState.PermissionDenied(Text.c("&6[酒坊] &c这是别人家的，不能动。")));
        }
    }
}
