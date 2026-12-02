package pw.mc1800.sg.guild;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import pw.mc1800.sg.common.lang.Messages;
import pw.mc1800.sg.guild.model.Guild;
import pw.mc1800.sg.guild.model.Land;
import pw.mc1800.sg.guild.model.Member;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 进退服、公会聊天模式、友伤、公会世界 PVP、掉虚空、进出公会地提示。 */
final class GuildListener implements Listener {

    private final GuildPlugin plugin;
    private final Map<UUID, Integer> lastLand = new ConcurrentHashMap<>();

    GuildListener(GuildPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Member m = plugin.manager().member(p.getUniqueId());
        if (m != null && !m.name().equals(p.getName())) {
            m.name(p.getName());
            plugin.manager().saveMember(m);
        }
        Guild g = m == null ? null : plugin.manager().guild(m.guildId());
        if (g != null && g.notice() != null && !g.notice().isEmpty()) {
            plugin.messages().send(p, "info.notice", Messages.text("notice", g.notice()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        plugin.service().forget(e.getPlayer().getUniqueId());
        lastLand.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        Player p = e.getPlayer();
        if (!plugin.service().inChatMode(p.getUniqueId())) {
            return;
        }
        e.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(e.message());
        plugin.service().chat(p, text);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPvp(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim)) {
            return;
        }
        Player attacker = attacker(e.getDamager());
        if (attacker == null || attacker.equals(victim)) {
            return;
        }
        if (!plugin.settings().worldPvp() && victim.getWorld().getName().equals(plugin.settings().worldName())) {
            e.setCancelled(true);
            return;
        }
        Member a = plugin.manager().member(attacker.getUniqueId());
        Member v = plugin.manager().member(victim.getUniqueId());
        if (a != null && v != null && a.guildId() == v.guildId()) {
            Guild g = plugin.manager().guild(a.guildId());
            if (g != null && !g.friendlyFire()) {
                e.setCancelled(true);
            }
        }
    }

    private static Player attacker(Entity damager) {
        if (damager instanceof Player p) {
            return p;
        }
        if (damager instanceof Projectile pr && pr.getShooter() instanceof Player p) {
            return p;
        }
        if (damager instanceof Tameable t && t.getOwner() instanceof Player p) {
            return p;
        }
        return null;
    }

    /** 公会世界掉进虚空：传回自己公会岛，外人传回主城，不扣东西。 */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onVoid(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p) || e.getCause() != EntityDamageEvent.DamageCause.VOID) {
            return;
        }
        GuildSettings s = plugin.settings();
        if (!p.getWorld().getName().equals(s.worldName())) {
            return;
        }
        e.setCancelled(true);
        p.setFallDistance(0);
        Member m = plugin.manager().member(p.getUniqueId());
        Land land = m == null ? null : plugin.manager().land(m.guildId());
        Location to;
        if (land != null && !land.frozen()) {
            to = plugin.service().homeOf(land, p.getWorld());
        } else {
            World fb = Bukkit.getWorld(s.fallbackWorld());
            to = (fb == null ? Bukkit.getWorlds().getFirst() : fb).getSpawnLocation();
        }
        p.teleportAsync(to);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Location to = e.getTo();
        if (e.getFrom().getBlockX() == to.getBlockX() && e.getFrom().getBlockZ() == to.getBlockZ()
                && e.getFrom().getWorld() == to.getWorld()) {
            return;
        }
        Player p = e.getPlayer();
        Land land = plugin.manager().landAt(to);
        int id = land == null ? -1 : land.guildId();
        Integer old = lastLand.put(p.getUniqueId(), id);
        if (old == null || old == id) {
            return;
        }
        if (land == null) {
            if (to.getWorld().getName().equals(plugin.settings().worldName())) {
                plugin.messages().actionBar(p, "land.leave");
            }
            return;
        }
        Guild g = plugin.manager().guild(land.guildId());
        plugin.messages().actionBar(p, g == null ? "land.enter-frozen" : "land.enter",
                Messages.text("name", g == null ? "" : g.name()));
    }
}
