package pw.mc1800.sg.visit;

import com.plotsquared.core.PlotAPI;
import com.plotsquared.core.database.DBFunc;
import com.plotsquared.core.events.TeleportCause;
import com.plotsquared.core.player.PlotPlayer;
import com.plotsquared.core.plot.Plot;
import com.plotsquared.core.plot.flag.implementations.DenyTeleportFlag;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/** 随机参观：从别人的公开地皮里随机挑一块，传到它的传送点。 */
public final class VisitPlugin extends JavaPlugin {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private final Map<UUID, Long> lastUse = new HashMap<>();
    private final Map<UUID, String> lastPlot = new HashMap<>();
    private PlotAPI api;

    private RoadFixListener roadFix;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        api = new PlotAPI();
        getServer().getPluginManager().registerEvents(new GolemListener(this), this);
        roadFix = new RoadFixListener(this);
        getServer().getPluginManager().registerEvents(roadFix, this);
        roadFix.load();
        getLogger().info("随机参观地皮已启用（刷铁塔放行世界：" + getConfig().getStringList("village-golem-worlds") + "）");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (cmd.getName().equalsIgnoreCase("sgvisit")) {
            if (args.length > 0 && args[0].equalsIgnoreCase("roadfix")) {
                sender.sendMessage("路面下草径清理：已处理 " + roadFix.fixedChunks + " 个区块，换了 "
                        + roadFix.fixedBlocks + " 格，排队 " + roadFix.queued() + " 个");
                return true;
            }
            reloadConfig();
            send(sender, "reloaded");
            return true;
        }
        Player target;
        if (sender instanceof Player p) {
            target = p;
        } else if (args.length > 0 && Bukkit.getPlayerExact(args[0]) != null) {
            target = Bukkit.getPlayerExact(args[0]);   // 控制台 / 菜单：guangdipi <玩家>
        } else {
            sender.sendMessage("用法：guangdipi <玩家>");
            return true;
        }
        visit(target);
        return true;
    }

    private void visit(Player p) {
        UUID me = p.getUniqueId();
        long now = System.currentTimeMillis();
        long cd = getConfig().getLong("cooldown-seconds", 5) * 1000L;
        Long last = lastUse.get(me);
        if (last != null && now - last < cd && !p.hasPermission("sgvisit.admin")) {
            long sec = (cd - (now - last) + 999) / 1000;
            send(p, "cooldown", Placeholder.unparsed("sec", String.valueOf(sec)));
            return;
        }

        List<Plot> pool = candidates(me);
        if (pool.isEmpty()) {
            send(p, "none");
            return;
        }
        // 尽量别连着两次去同一块
        String prev = lastPlot.get(me);
        if (pool.size() > 1 && prev != null) {
            pool.removeIf(pl -> key(pl).equals(prev));
        }
        Plot plot = pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
        lastUse.put(me, now);
        lastPlot.put(me, key(plot));

        String owner = ownerName(plot.getOwnerAbs());
        TagResolver r = TagResolver.resolver(
                Placeholder.unparsed("owner", owner),
                Placeholder.unparsed("id", plot.getId().toString()));
        send(p, "going", r);
        PlotPlayer<Player> pp = PlotPlayer.from(p);
        plot.teleportPlayer(pp, TeleportCause.COMMAND_VISIT, ok -> {
            if (!ok) {
                send(p, "failed");
                return;
            }
            Bukkit.getScheduler().runTask(this, () -> p.showTitle(Title.title(
                    MM.deserialize(getConfig().getString("messages.arrived-title", ""), r),
                    MM.deserialize(getConfig().getString("messages.arrived-subtitle", ""), r))));
        });
    }

    /** 公开 = 有主、不是我的、我没被加进去、没被拉黑、没 deny 所有人、没开 deny-teleport。 */
    private List<Plot> candidates(UUID me) {
        List<String> worlds = getConfig().getStringList("worlds");
        List<Plot> out = new ArrayList<>();
        for (Plot plot : api.getAllPlots()) {
            try {
                if (!plot.hasOwner() || !plot.isBasePlot()) continue;
                if (!worlds.isEmpty() && !worlds.contains(plot.getWorldName())) continue;
                if (plot.isOwner(me) || plot.isAdded(me)) continue;
                if (plot.isDenied(me) || plot.getDenied().contains(DBFunc.EVERYONE)) continue;
                DenyTeleportFlag.DeniedGroup g = plot.getFlag(DenyTeleportFlag.class);
                if (g != null && g != DenyTeleportFlag.DeniedGroup.NONE) continue;
                out.add(plot);
            } catch (Throwable t) {
                // 单块地皮数据有问题就跳过
            }
        }
        return out;
    }

    private static String key(Plot p) {
        return p.getWorldName() + ";" + p.getId();
    }

    private static String ownerName(UUID id) {
        if (id == null) return "?";
        String n = Bukkit.getOfflinePlayer(id).getName();
        return n == null ? "某位玩家" : n;
    }

    private void send(CommandSender s, String key, TagResolver... r) {
        String raw = getConfig().getString("messages.prefix", "") + getConfig().getString("messages." + key, key);
        Component c = MM.deserialize(raw, TagResolver.resolver(r));
        s.sendMessage(c);
    }
}
