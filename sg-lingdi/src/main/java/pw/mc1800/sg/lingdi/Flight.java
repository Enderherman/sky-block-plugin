package pw.mc1800.sg.lingdi;

import com.bekvon.bukkit.residence.Residence;
import com.bekvon.bukkit.residence.containers.Flags;
import com.bekvon.bukkit.residence.protection.ClaimedResidence;
import com.bekvon.bukkit.residence.protection.ResidencePermissions;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * 领地世界飞行：/fly、/feixing 开关，只有站在自己有权限的领地里才能飞。
 *
 * <ul>
 *   <li>有权限 = 领地主人、被 /res padd 信任的人，或者领地给了这个人 fly 标记；领地设了 nofly 就谁都不能飞</li>
 *   <li>飞出领地马上停（给缓降，不会摔死），开关还记着，回到有权限的领地自动恢复</li>
 *   <li>别的办法（别的插件、别的世界带过来的）得到的飞行，在领地世界里也按同样的规则收走</li>
 *   <li>别的世界不管：/feixing 只是转成那边原来的 /fly</li>
 * </ul>
 */
final class Flight implements Listener {

    private static final String BYPASS = "sglingdi.fly.bypass";

    private final LingdiPlugin plugin;
    private final NamespacedKey key;
    /** 开关开着的人（写在玩家数据里，重进服也记得）。 */
    private final Set<UUID> on = new HashSet<>();
    /** 现在由本插件给了飞行的人。 */
    private final Set<UUID> given = new HashSet<>();

    Flight(LingdiPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "fly_on");
    }

    void start() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            load(p);
        }
        Bukkit.getScheduler().runTaskTimer(plugin, () -> Bukkit.getOnlinePlayers().forEach(this::check), 20L, 5L);
    }

    void stop() {
        for (UUID id : Set.copyOf(given)) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                take(p);
            }
        }
    }

    private boolean ourWorld(Player p) {
        List<String> worlds = plugin.getConfig().getStringList("fly.worlds");
        return worlds.contains(p.getWorld().getName());
    }

    /** 创造/旁观和管理员不归这里管。 */
    private static boolean exempt(Player p) {
        return p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR || p.hasPermission(BYPASS);
    }

    static boolean allowed(Player p, Location loc) {
        ClaimedResidence r = Residence.getInstance().getResidenceManager().getByLoc(Height.inWorld(loc));
        if (r == null) {
            return false;
        }
        ResidencePermissions perms = r.getPermissions();
        if (perms.playerHas(p, Flags.nofly, false)) {
            return false;
        }
        return r.isOwner(p.getUniqueId()) || r.isTrusted(p) || perms.playerHas(p, Flags.fly, false);
    }

    // ---------- 指令 ----------

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        String[] a = e.getMessage().substring(1).trim().split("\\s+");
        String c = a[0].toLowerCase(Locale.ROOT);
        if (c.startsWith("essentials:")) {
            c = c.substring(11);
        }
        boolean feixing = c.equals("feixing") || c.equals("飞行") || c.equals("sg-shop:feixing");
        boolean fly = c.equals("fly") || c.equals("efly");
        if (!feixing && !fly) {
            return;
        }
        Player p = e.getPlayer();
        if (!ourWorld(p) || exempt(p)) {
            if (feixing) {
                e.setMessage("/" + plugin.getConfig().getString("fly.other-command", "essentials:fly"));
            }
            return;
        }
        e.setCancelled(true);
        toggle(p);
    }

    void toggle(Player p) {
        if (!allowed(p, p.getLocation())) {
            say(p, on.contains(p.getUniqueId()) ? "left" : "denied");
            return;
        }
        if (on.contains(p.getUniqueId())) {
            set(p, false);
            take(p);
            say(p, "disabled");
            return;
        }
        set(p, true);
        give(p);
        say(p, "enabled");
    }

    private void set(Player p, boolean v) {
        if (v) {
            on.add(p.getUniqueId());
            p.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        } else {
            on.remove(p.getUniqueId());
            p.getPersistentDataContainer().remove(key);
        }
    }

    // ---------- 检查 ----------

    private void check(Player p) {
        UUID id = p.getUniqueId();
        if (!ourWorld(p)) {
            given.remove(id);
            return;
        }
        if (exempt(p) || p.isDead()) {
            return;
        }
        boolean may = on.contains(id) && allowed(p, p.getLocation());
        if (may) {
            if (!p.getAllowFlight()) {
                give(p);
                say(p, "resumed");
            } else {
                given.add(id);
            }
        } else if (p.getAllowFlight()) {
            boolean ours = given.contains(id);
            take(p);
            say(p, ours ? "left" : "denied");
        }
    }

    private void give(Player p) {
        given.add(p.getUniqueId());
        p.setAllowFlight(true);
    }

    private void take(Player p) {
        given.remove(p.getUniqueId());
        if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        boolean flying = p.isFlying();
        p.setFlying(false);
        p.setAllowFlight(false);
        if (flying) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING,
                    20 * plugin.getConfig().getInt("fly.slow-falling-seconds", 15), 0, true, false, true));
        }
    }

    private void load(Player p) {
        if (p.getPersistentDataContainer().has(key, PersistentDataType.BYTE)) {
            on.add(p.getUniqueId());
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        load(p);
        if (!ourWorld(p) || exempt(p)) {
            return;
        }
        if (on.contains(p.getUniqueId()) && allowed(p, p.getLocation())) {
            give(p);
            if (p.getLocation().getBlock().getRelative(0, -1, 0).isPassable()) {
                p.setFlying(true);   // 飞着下线的，上线接着飞，不会掉下来
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        on.remove(e.getPlayer().getUniqueId());
        given.remove(e.getPlayer().getUniqueId());
    }

    /** 换世界、重生、传送后马上重查一次，不等下一轮。 */
    private void soon(Player p) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline()) {
                check(p);
            }
        });
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        soon(e.getPlayer());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        soon(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        soon(e.getPlayer());
    }

    private void say(Player p, String msg) {
        String s = plugin.getConfig().getString("fly.messages." + msg, "");
        if (!s.isEmpty()) {
            p.sendMessage(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand().deserialize(s));
        }
    }
}
