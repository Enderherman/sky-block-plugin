package pw.mc1800.sg.taoyuan;

import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.block.data.Ageable;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/** 农夫厨房：优质作物、做菜、食谱、每日订单。 */
final class Kitchen implements Listener {

    /** 收下来的东西和作物方块不是同一个材质，写一张对照表。 */
    private static final Map<Material, Material> CROPS = Map.of(
            Material.WHEAT, Material.WHEAT, Material.CARROTS, Material.CARROT, Material.POTATOES, Material.POTATO,
            Material.BEETROOTS, Material.BEETROOT, Material.COCOA, Material.COCOA_BEANS);

    private final TaoyuanPlugin plugin;
    private final YamlConfiguration state;
    private Location wild;

    Kitchen(TaoyuanPlugin plugin, YamlConfiguration state) {
        this.plugin = plugin;
        this.state = state;
    }

    /** 厨房要等食肆盖好。 */
    boolean open() {
        String need = plugin.getConfig().getString("kitchen.need-phase", "");
        return plugin.getConfig().getBoolean("kitchen.enabled", true) && (need.isEmpty() || plugin.project().finished(need));
    }

    // ---------- 收庄稼 ----------

    /** 只有玩家亲手（或连片收割技能）收的才走这个事件，水流和活塞收的不会。 */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHarvest(BlockDropItemEvent e) {
        Material crop = CROPS.get(e.getBlockState().getType());
        if (crop == null || !open() || e.getPlayer().getGameMode() == GameMode.CREATIVE
                || !(e.getBlockState().getBlockData() instanceof Ageable a) || a.getAge() < a.getMaximumAge()) {
            return;
        }
        Player p = e.getPlayer();
        plugin.season().harvested(p);
        ThreadLocalRandom r = ThreadLocalRandom.current();
        more(e, plugin.bath().harvest(p));
        if (plugin.buffs().active(p, Buffs.Kind.FARM) && r.nextDouble() < plugin.getConfig().getDouble("kitchen.double-chance", 0.5)) {
            more(e, 1);
        }
        if (r.nextDouble() < plugin.getConfig().getDouble("kitchen.good-chance", 0.15)) {
            e.getBlock().getWorld().dropItemNaturally(e.getBlock().getLocation(), plugin.items().goodCrop(crop, 1));
        }
    }

    /** 按机会再掉一份一样的。 */
    private static void more(BlockDropItemEvent e, double chance) {
        if (chance > 0 && ThreadLocalRandom.current().nextDouble() < chance) {
            for (Item it : List.copyOf(e.getItems())) {
                e.getBlock().getWorld().dropItemNaturally(e.getBlock().getLocation(), it.getItemStack().clone());
            }
        }
    }

    /** 野生的原木：先在破坏时记下是不是自己放的，等掉东西时再算温泉的加成。 */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChop(BlockBreakEvent e) {
        wild = Tag.LOGS.isTagged(e.getBlock().getType()) && plugin.aura() && plugin.bath().harvest(e.getPlayer()) > 0 && !AuraHook.placed(e.getBlock())
                ? e.getBlock().getLocation() : null;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLog(BlockDropItemEvent e) {
        if (wild != null && wild.equals(e.getBlock().getLocation()) && e.getPlayer().getGameMode() != GameMode.CREATIVE) {
            wild = null;
            more(e, plugin.bath().harvest(e.getPlayer()));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onHungry(FoodLevelChangeEvent e) {
        if (e.getEntity() instanceof Player p && e.getFoodLevel() < p.getFoodLevel() && plugin.buffs().active(p, Buffs.Kind.FULL)
                && ThreadLocalRandom.current().nextBoolean()) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlant(BlockPlaceEvent e) {
        if (plugin.items().good(e.getItemInHand())) {
            e.setCancelled(true);
            e.getPlayer().sendMessage(Text.c("&6[食肆] &7优质作物是做菜用的，种下去就变普通的了。"));
        }
    }

    /** 优质作物和做好的菜不能拿去普通合成，免得手滑浪费。 */
    @EventHandler
    public void onCraft(PrepareItemCraftEvent e) {
        for (ItemStack it : e.getInventory().getMatrix()) {
            String id = plugin.items().id(it);
            if (id != null && (id.startsWith("good:") || id.startsWith("dish:"))) {
                e.getInventory().setResult(null);
                return;
            }
        }
    }

    // ---------- 吃 ----------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEat(PlayerItemConsumeEvent e) {
        Dish d = plugin.items().dishOf(e.getItem());
        if (d != null) {
            plugin.buffs().eat(e.getPlayer(), d);
        }
    }

    // ---------- 食谱 ----------

    private NamespacedKey learned(Dish d) {
        return new NamespacedKey(plugin, "recipe_" + d.id());
    }

    boolean knows(Player p, Dish d) {
        return d.scroll() == null || p.getPersistentDataContainer().has(learned(d));
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onScroll(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || !e.getAction().isRightClick() || e.getItem() == null || e.useItemInHand() == Event.Result.DENY) {
            return;
        }
        String id = plugin.items().id(e.getItem());
        if (id == null || !id.startsWith("mm:")) {
            return;
        }
        for (Dish d : plugin.dishes().values()) {
            if (id.equals("mm:" + d.scroll())) {
                e.setCancelled(true);
                Player p = e.getPlayer();
                if (knows(p, d)) {
                    p.sendMessage(Text.c("&6[食肆] &7你已经会做 " + d.name() + " &7了，这张可以卖给别人。"));
                    return;
                }
                e.getItem().subtract();
                p.getPersistentDataContainer().set(learned(d), PersistentDataType.BYTE, (byte) 1);
                p.sendMessage(Text.c("&6[食肆] &f学会了 " + d.name() + "&f！去桃源食肆就能做。"));
                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.4f);
                return;
            }
        }
    }

    // ---------- 做菜 ----------

    void cook(Player p, Dish d, int times) {
        if (!open()) {
            return;
        }
        if (!knows(p, d)) {
            p.sendMessage(Text.c("&6[食肆] &c还没学会这道菜。&7食谱从杀戮尖塔的首领和资源世界的遗迹里掉，也可以跟别人买。"));
            deny(p);
            return;
        }
        int can = d.cost().entrySet().stream().mapToInt(c -> plugin.items().count(p, c.getKey()) / c.getValue()).min().orElse(0);
        int n = Math.min(times, can);
        if (n <= 0 || !plugin.items().takeAll(p, d.cost(), n)) {
            p.sendMessage(Text.c("&6[食肆] &c材料不够，看看菜单上红色的那几样。"));
            deny(p);
            return;
        }
        plugin.items().give(p, plugin.items().dish(d, n));
        p.sendMessage(Text.c("&6[食肆] &f做好了 " + d.name() + " &e×" + n));
        p.playSound(p.getLocation(), Sound.BLOCK_SMOKER_SMOKE, 1f, 1f);
    }

    private static void deny(Player p) {
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.8f);
    }

    ItemStack icon(Player p, Dish d) {
        List<Component> lore = new ArrayList<>();
        lore.add(Text.c("&f" + plugin.effect(d.kind()) + "&7，管 " + Text.minutes(d.seconds())));
        lore.add(Text.c(""));
        boolean enough = true;
        for (var c : d.cost().entrySet()) {
            int have = plugin.items().count(p, c.getKey());
            boolean ok = have >= c.getValue();
            enough &= ok;
            lore.add(Text.c(ok ? "&a✔ " : "&c✘ ").append(plugin.items().label(c.getKey()).colorIfAbsent(net.kyori.adventure.text.format.NamedTextColor.WHITE))
                    .append(Text.c(" &7" + have + "/" + c.getValue())));
        }
        lore.add(Text.c(""));
        if (!knows(p, d)) {
            lore.add(Text.c("&c还没学会，要先用食谱"));
            lore.add(Text.c("&7食谱从尖塔首领和野外遗迹掉"));
        } else {
            lore.add(Text.c(enough ? "&a点击做 1 份，按住 Shift 点做到 16 份" : "&7材料齐了就能做"));
        }
        return Text.icon(d.look(), Text.c(d.name()), lore, enough && knows(p, d));
    }

    // ---------- 订单 ----------

    private LocalDate today() {
        return LocalDate.now(Season.ZONE);
    }

    List<Orders.Order> orders() {
        List<Drink> drinks = plugin.brewing() && plugin.project().opened("jiufang") ? List.copyOf(plugin.drinks().values()) : List.of();
        List<Orders.Order> all = Orders.of(today(), List.copyOf(plugin.dishes().values()), drinks, plugin.getConfig().getInt("kitchen.orders-per-day", 5));
        Orders.Order theme = plugin.season().order(today(), drinks);
        if (theme != null) {
            all.add(theme);
        }
        return all;
    }

    private long pay(Orders.Order o) {
        return Math.round(o.value() * (o.theme() ? 1.5 : 1) * plugin.getConfig().getDouble("kitchen.order-multiplier", 3));
    }

    private String at(Player p) {
        return "orders." + p.getUniqueId() + ".";
    }

    private List<Integer> done(Player p) {
        return today().toString().equals(state.getString(at(p) + "day")) ? state.getIntegerList(at(p) + "done") : List.of();
    }

    int weekCount(Player p) {
        return Orders.week(today()).equals(state.getString(at(p) + "week")) ? state.getInt(at(p) + "count") : 0;
    }

    void deliver(Player p, int index) {
        List<Orders.Order> all = orders();
        if (!open() || index >= all.size() || done(p).contains(index)) {
            return;
        }
        Orders.Order o = all.get(index);
        if (!plugin.items().takeAll(p, o.need(), 1)) {
            p.sendMessage(Text.c("&6[食肆] &c背包里的东西不够这张订单要的。"));
            deny(p);
            return;
        }
        List<Integer> d = new ArrayList<>(done(p));
        d.add(index);
        int week = weekCount(p) + 1;
        state.set(at(p) + "day", today().toString());
        state.set(at(p) + "done", d);
        state.set(at(p) + "week", Orders.week(today()));
        state.set(at(p) + "count", week);
        plugin.saveNow();
        plugin.deposit(p, pay(o));
        p.sendMessage(Text.c("&6[食肆] &f订单交了，收到 &6" + Text.num(pay(o)) + " 金币&f。"));
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_YES, 1f, 1f);
        if (o.theme()) {
            plugin.season().delivered(p);
        }
        int goal = plugin.getConfig().getInt("kitchen.week-goal", 20);
        if (week == goal) {
            plugin.reward(p.getUniqueId(), plugin.getConfig().getString("kitchen.week-command", ""));
            p.sendMessage(Text.c("&6[食肆] &f这周交满 " + goal + " 张订单，送你一个 &d自选宝石袋&f！"));
        }
    }

    ItemStack orderIcon(Player p, int index, Orders.Order o) {
        boolean ok = done(p).contains(index);
        boolean enough = true;
        List<Component> lore = new ArrayList<>();
        for (var n : o.need().entrySet()) {
            int have = plugin.items().count(p, n.getKey());
            enough &= have >= n.getValue();
            lore.add(Text.c("&f要 ").append(plugin.items().label(n.getKey())).append(Text.c(" &e×" + n.getValue() + " &7背包里有 " + have)));
        }
        lore.add(Text.c("&f给 &6" + Text.num(pay(o)) + " 金币"));
        lore.add(Text.c(""));
        lore.add(Text.c(ok ? "&a✔ 今天这张已经交了" : enough ? "&a点击交货" : "&7凑齐了再来"));
        return Text.icon(ok ? Material.LIME_DYE : o.theme() ? Material.FIREWORK_ROCKET : Material.PAPER, Text.c(o.theme() ? "&d主题订单 &7钱多一半" : "&e今日订单 " + (index + 1)), lore, !ok && enough);
    }
}
