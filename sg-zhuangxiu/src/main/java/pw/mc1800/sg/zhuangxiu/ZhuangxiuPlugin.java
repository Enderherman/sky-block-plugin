package pw.mc1800.sg.zhuangxiu;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ZhuangxiuPlugin extends JavaPlugin implements Listener {

    private final Map<UUID, int[]> copied = new HashMap<>();
    private Economy economy;
    private Land land;
    private List<Heads.Shelf> shelves = List.of();
    private Villager npc;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        if (!new File(getDataFolder(), "heads.yml").exists()) {
            saveResource("heads.yml", false);
        }
        var rsp = getServer().getServicesManager().getRegistration(Economy.class);
        economy = rsp == null ? null : rsp.getProvider();
        if (economy == null) {
            getLogger().warning("没有经济插件，杂货铺不开门");
        }
        land = new Land(this);
        read();
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getScheduler().runTaskTimer(this, this::keepNpc, 40, 100);
    }

    @Override
    public void onDisable() {
        for (Player p : getServer().getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder(false) instanceof Menu) {
                p.closeInventory();
            }
        }
        if (npc != null) {
            npc.remove();
        }
    }

    private void read() {
        reloadConfig();
        shelves = Heads.load(YamlConfiguration.loadConfiguration(new File(getDataFolder(), "heads.yml")).getConfigurationSection("categories"), getLogger());
        getLogger().info("杂货铺 " + shelves.size() + " 个货架，头颅 " + shelves.stream().mapToInt(s -> s.heads().size()).sum() + " 种");
        if (npc != null) {
            npc.remove();
            npc = null;
        }
    }

    Economy economy() {
        return economy;
    }

    Map<UUID, int[]> copied() {
        return copied;
    }

    /** 点击事件里不能直接关界面，晚一刻再做。 */
    void later(Runnable r) {
        getServer().getScheduler().runTask(this, r);
    }

    boolean canEdit(Player p, Location l) {
        return p.hasPermission("sg.zhuangxiu.admin")
                || !getConfig().getStringList("locked-worlds").contains(l.getWorld().getName()) && land.canUse(p, l);
    }

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] args) {
        if (c.getName().equals("sgzhuangxiu")) {
            if (args.length == 1 && args[0].equals("reload")) {
                read();
                s.sendMessage(Text.c("&a已重读"));
                return true;
            }
            s.sendMessage(Text.c("&f/sgzhuangxiu reload 重读配置和货架"));
            return true;
        }
        if (!(s instanceof Player p)) {
            s.sendMessage("只能玩家用");
        } else if (economy == null || shelves.isEmpty()) {
            p.sendMessage(Text.c("&c杂货铺今天没开门"));
        } else {
            new ShopMenu(this, shelves).open(p);
        }
        return true;
    }

    private static boolean emptySneak(Player p) {
        return p.isSneaking() && p.getInventory().getItemInMainHand().isEmpty();
    }

    /** 抱生物（ClickMobs）也是蹲下空手右键，会先把盔甲架抱走，所以抢在它前面拦下。 */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onCarry(PlayerInteractEntityEvent e) {
        if (e.getRightClicked() instanceof ArmorStand && emptySneak(e.getPlayer())) {
            e.setCancelled(true);
        }
    }

    /** 蹲下空手右键盔甲架。别的保护插件拦下的不管；看不见又动不了的装饰架（marker）点不到。 */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onStand(PlayerInteractAtEntityEvent e) {
        Player p = e.getPlayer();
        if (!(e.getRightClicked() instanceof ArmorStand stand) || !emptySneak(p)) {
            return;
        }
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (canEdit(p, stand.getLocation())) {
            new StandMenu(this, stand).open(p);
        } else {
            p.sendMessage(Text.c("&c这里不是你的地方，不能动"));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onNpc(PlayerInteractEntityEvent e) {
        if (e.getRightClicked().equals(npc)) {
            e.setCancelled(true);
            if (e.getHand() == EquipmentSlot.HAND) {
                e.getPlayer().performCommand("zahuo");
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onHurt(EntityDamageEvent e) {
        if (e.getEntity().equals(npc)) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getView().getTopInventory().getHolder(false) instanceof Menu m) {
            e.setCancelled(true);
            if (e.getClickedInventory() == m.getInventory() && (e.isLeftClick() || e.isRightClick())) {
                m.click(e.getSlot(), e.getClick());
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder(false) instanceof Menu) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        copied.remove(e.getPlayer().getUniqueId());
    }

    /** 老板不存盘，区块卸掉就没了，回来再放一个，不会越积越多。 */
    private void keepNpc() {
        String[] a = getConfig().getString("npc", "").trim().split("\\s+");
        World w = a.length == 5 ? getServer().getWorld(a[0]) : null;
        if (w == null || economy == null || npc != null && npc.isValid()) {
            return;
        }
        Location l = new Location(w, Double.parseDouble(a[1]), Double.parseDouble(a[2]), Double.parseDouble(a[3]), Float.parseFloat(a[4]), 0);
        if (!l.isChunkLoaded()) {
            return;
        }
        npc = w.spawn(l, Villager.class, v -> {
            v.setPersistent(false);
            v.setAI(false);
            v.setInvulnerable(true);
            v.setSilent(true);
            v.setCollidable(false);
            v.setAdult();
            v.setProfession(Villager.Profession.LIBRARIAN);
            v.setVillagerLevel(5);
            v.customName(Text.c(getConfig().getString("npc-name", "杂货铺")));
            v.setCustomNameVisible(true);
        });
    }
}
