package pw.mc1800.sg.rank;

import org.bukkit.Statistic;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import pw.mc1800.sg.common.util.Cooldowns;

import java.net.InetSocketAddress;
import java.util.Objects;
import java.util.UUID;

/** 进服加载、退服清缓存、PVP 世界击杀。 */
final class RankListener implements Listener {

    private record Pair(UUID killer, UUID victim) {
    }

    private final RankPlugin plugin;
    private final Cooldowns<Pair> pairCooldown = new Cooldowns<>();

    RankListener(RankPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        plugin.service().loadPlayer(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        plugin.service().unloadPlayer(e.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent e) {
        Player victim = e.getEntity();
        RankSettings s = plugin.settings();
        if (!s.worlds().contains(victim.getWorld().getName())) {
            return; // 只有 PVP 世界算
        }
        Player killer = findKiller(e);
        if (killer == null || killer.equals(victim)) {
            return;
        }
        plugin.service().handleKill(killer, victim, blockedReason(killer, victim, s));
        pairCooldown.purge();
    }

    /** 直接击杀、箭/三叉戟/药水等投射物、宠物（算主人）都算玩家击杀。 */
    static Player findKiller(PlayerDeathEvent e) {
        Player victim = e.getEntity();
        if (victim.getKiller() != null) {
            return victim.getKiller();
        }
        Entity causing = e.getDamageSource().getCausingEntity();
        if (causing instanceof Player p) {
            return p;
        }
        if (causing instanceof Tameable t && t.getOwner() instanceof Player owner) {
            return owner;
        }
        return null;
    }

    private String blockedReason(Player killer, Player victim, RankSettings s) {
        if (s.blockSameIp() && sameIp(killer, victim)) {
            return "same_ip";
        }
        Pair pair = new Pair(killer.getUniqueId(), victim.getUniqueId());
        if (pairCooldown.remaining(pair) > 0) {
            return "cooldown";
        }
        // 新号保护：被杀者在本服累计在线时间不足（PLAY_ONE_MINUTE 单位是 tick）
        long playedMinutes = victim.getStatistic(Statistic.PLAY_ONE_MINUTE) / 20 / 60;
        if (s.newbieMinutes() > 0 && playedMinutes < s.newbieMinutes()) {
            return "newbie";
        }
        pairCooldown.start(pair, s.pairCooldownMillis());
        return null;
    }

    private static boolean sameIp(Player a, Player b) {
        InetSocketAddress x = a.getAddress();
        InetSocketAddress y = b.getAddress();
        return x != null && y != null && x.getAddress() != null
                && Objects.equals(x.getAddress(), y.getAddress());
    }
}
