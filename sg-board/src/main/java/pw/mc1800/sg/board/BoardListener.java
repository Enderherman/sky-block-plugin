package pw.mc1800.sg.board;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.EquipmentSlot;

/** 点告示亭的牌子、进服提醒、区块加载重画。 */
final class BoardListener implements Listener {

    private final BoardPlugin plugin;

    BoardListener(BoardPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        if (b == null || e.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Integer no = plugin.signs().slotAt(b);
        if (no == null) {
            return;
        }
        Player p = e.getPlayer();
        if (e.getAction() == Action.LEFT_CLICK_BLOCK && p.isOp() && p.isSneaking()) {
            return; // OP 潜行左键可以拆牌子
        }
        e.setCancelled(true);
        Slot s = plugin.slot(no);
        if (e.getAction() == Action.LEFT_CLICK_BLOCK) {
            details(plugin, p, s);
            return;
        }
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        if (s.isEmpty()) {
            plugin.msg(p, "<yellow>" + BoardPlugin.two(no) + " 号空着：到你的店门口输入 <white>/ggl zu</white> 就能租下（"
                    + Signs.fmt(plugin.settings().price()) + " 金币 / " + plugin.settings().days() + " 天）");
            p.sendMessage(Component.text("  [就租 " + BoardPlugin.two(no) + " 号]", NamedTextColor.GREEN)
                    .clickEvent(ClickEvent.runCommand("/ggl yuding " + no)));
            return;
        }
        if (p.getUniqueId().equals(s.owner) && p.isSneaking()) {
            EditDialog.open(plugin, p, s);
            return;
        }
        plugin.teleports().start(p, no);
    }

    /** 左键牌子 / 菜单右键：聊天栏显示详情 + [传送过去]。 */
    static void details(BoardPlugin plugin, Player p, Slot s) {
        String no = BoardPlugin.two(s.no());
        if (s.isEmpty()) {
            plugin.msg(p, "<gray>" + no + " 号空着，到你的店门口输入 /ggl zu 就能租");
            return;
        }
        plugin.msg(p, "<gold>" + no + " 号 · 店主 <white>", s.ownerName());
        String where;
        if (Slot.KIND_RES.equals(s.warpKind())) {
            where = "领地世界 · 领地 " + s.resName();
        } else {
            Location l = s.storedWarp();
            where = (s.warpWorld() == null ? "?" : worldName(s.warpWorld()))
                    + (l == null ? "" : " (" + l.getBlockX() + ", " + l.getBlockY() + ", " + l.getBlockZ() + ")");
        }
        p.sendMessage(plugin.mm("<gray>  到期：<white>" + plugin.date(s.expiresAt()) + "</white>  本期来过：<white>"
                + s.visits() + "</white> 人"));
        p.sendMessage(Component.text("  传送点：" + where + (s.warpBad() != null ? "（失效：" + s.warpBad() + "）" : ""),
                NamedTextColor.GRAY));
        if (s.isActive() && !s.closed() && s.warpBad() == null) {
            p.sendMessage(Component.text("  [传送过去]", NamedTextColor.AQUA)
                    .clickEvent(ClickEvent.runCommand("/ggl tp " + s.no())));
        }
    }

    static String worldName(String w) {
        return switch (w) {
            case "jianzhu" -> "建筑世界";
            case "gonghui" -> "公会世界";
            case "lingdi" -> "领地世界";
            case "lingdi_nether" -> "领地下界";
            case "lingdi_the_end" -> "领地末地";
            case "zhucheng" -> "主城";
            default -> w;
        };
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Integer no = plugin.signs().slotAt(e.getBlock());
        if (no == null) {
            return;
        }
        if (!e.getPlayer().isOp()) {
            e.setCancelled(true);
            return;
        }
        // OP 拆掉以后过一会儿自动补回
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> plugin.signs().render(no), 20L * 60);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSignChange(SignChangeEvent e) {
        if (plugin.signs().slotAt(e.getBlock()) != null) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        plugin.onJoin(e.getPlayer());
    }

    @EventHandler
    public void onChunk(ChunkLoadEvent e) {
        plugin.signs().onChunkLoad(e.getChunk());
    }
}
