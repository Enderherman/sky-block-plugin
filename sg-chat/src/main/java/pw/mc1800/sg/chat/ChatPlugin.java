package pw.mc1800.sg.chat;

import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.event.player.AsyncChatEvent;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * 把玩家聊天和私聊改成「系统消息」发出。
 *
 * <p>原版客户端收到带发送者身份的玩家聊天时，会先查发送者是否被屏蔽；没有屏蔽名单时会去微软服务器拉取。
 * 离线启动器拉不到、国内又慢，收消息的人会卡一下（失败后约 2 分钟内不再重试，所以只有隔一阵后的第一句卡）。
 * 系统消息不走这一步。聊天的样子仍由 SG-Hub 等插件的 renderer 决定，这里只换发送方式。
 */
public final class ChatPlugin extends JavaPlugin implements Listener {

    private static final LegacyComponentSerializer AMP = LegacyComponentSerializer.builder()
            .character('&').hexColors().useUnusualXRepeatedCharacterHexFormat().build();

    private boolean systemBroadcast;
    private boolean privateMessages;
    private String fmtSent;
    private String fmtReceived;
    private String fmtConsole;
    /** 玩家 -> 最近私聊对象，用于 /r。 */
    private final Map<UUID, UUID> lastPartner = new ConcurrentHashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        systemBroadcast = getConfig().getBoolean("chat.system-broadcast", true);
        privateMessages = getConfig().getBoolean("private-message.enabled", false);
        fmtSent = getConfig().getString("private-message.format-sent", "&7[&f我 &7-> &f{to}&7] &f{message}");
        fmtReceived = getConfig().getString("private-message.format-received", "&7[&f{from} &7-> &f我&7] &f{message}");
        fmtConsole = getConfig().getString("private-message.format-console", "[私聊] {from} -> {to}: {message}");

        getServer().getPluginManager().registerEvents(this, this);

        if (privateMessages) {
            // 用 Paper 的命令注册，会盖过原版同名的 /msg /tell /w（原版仍可用 /minecraft:msg）
            getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
                event.registrar().register("msg", "私聊（系统消息）", List.of("tell", "w", "whisper"), new MsgCommand());
                event.registrar().register("r", "回复最近的私聊", List.of("reply"), new ReplyCommand());
            });
        }
        getLogger().info("聊天改系统消息：" + (systemBroadcast ? "开" : "关") + "；接管私聊：" + (privateMessages ? "开" : "关"));
    }

    // ---------------------------------------------------------------- 聊天

    /**
     * HIGHEST：排在 SG-Hub（HIGH，设置 renderer）和 SG-Guild（LOWEST，公会聊天会取消事件）之后。
     * 已取消的事件不处理，尊重其它插件的拦截和对接收者的修改。
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        if (!systemBroadcast) {
            return;
        }
        Player source = e.getPlayer();
        Component displayName = source.displayName();
        Component message = e.message();
        ChatRenderer renderer = e.renderer();
        Set<Audience> viewers = e.viewers();
        List<Audience> targets = new ArrayList<>(viewers);

        for (Audience viewer : targets) {
            // Audience#sendMessage(Component) 发的是系统消息，不带发送者身份
            viewer.sendMessage(renderer.render(source, displayName, message, viewer));
        }
        // 清空接收者而不是取消事件：这样 CoreProtect 等 MONITOR 监听仍能记录这条聊天
        try {
            viewers.clear();
        } catch (UnsupportedOperationException ex) {
            e.setCancelled(true);
        }
    }

    // ---------------------------------------------------------------- 私聊

    private Component format(String template, String from, String to, String text) {
        String filled = template.replace("{from}", from).replace("{to}", to);
        int at = filled.indexOf("{message}");
        if (at < 0) {
            return AMP.deserialize(filled);
        }
        // 玩家打的内容原样显示，不解析颜色码
        return Component.empty()
                .append(AMP.deserialize(filled.substring(0, at)))
                .append(Component.text(text))
                .append(AMP.deserialize(filled.substring(at + "{message}".length())));
    }

    private void send(CommandSender from, Player to, String text) {
        String fromName = from instanceof Player p ? p.getName() : "控制台";
        from.sendMessage(format(fmtSent, fromName, to.getName(), text));
        to.sendMessage(format(fmtReceived, fromName, to.getName(), text));
        Bukkit.getConsoleSender().sendMessage(format(fmtConsole, fromName, to.getName(), text));
        if (from instanceof Player p) {
            lastPartner.put(p.getUniqueId(), to.getUniqueId());
            lastPartner.put(to.getUniqueId(), p.getUniqueId());
        }
    }

    private static Player exactPlayer(String name) {
        Player p = Bukkit.getPlayerExact(name);
        if (p != null) {
            return p;
        }
        for (Player o : Bukkit.getOnlinePlayers()) {
            if (o.getName().equalsIgnoreCase(name)) {
                return o;
            }
        }
        return null;
    }

    private static Collection<String> playerNames(String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getName().toLowerCase(Locale.ROOT).startsWith(lower)) {
                out.add(p.getName());
            }
        }
        return out;
    }

    private final class MsgCommand implements BasicCommand {
        @Override
        public void execute(CommandSourceStack stack, String[] args) {
            CommandSender sender = stack.getSender();
            if (args.length < 2) {
                sender.sendMessage(AMP.deserialize("&c用法：/msg <玩家> <内容>"));
                return;
            }
            Player to = exactPlayer(args[0]);
            if (to == null) {
                sender.sendMessage(AMP.deserialize("&c玩家 " + args[0] + " 不在线。"));
                return;
            }
            if (to.equals(sender)) {
                sender.sendMessage(AMP.deserialize("&c不能私聊自己。"));
                return;
            }
            send(sender, to, String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length)));
        }

        @Override
        public Collection<String> suggest(CommandSourceStack stack, String[] args) {
            return args.length <= 1 ? playerNames(args.length == 0 ? "" : args[0]) : List.of();
        }
    }

    private final class ReplyCommand implements BasicCommand {
        @Override
        public void execute(CommandSourceStack stack, String[] args) {
            CommandSender sender = stack.getSender();
            if (!(sender instanceof Player p)) {
                sender.sendMessage("只有玩家能用 /r。");
                return;
            }
            if (args.length < 1) {
                sender.sendMessage(AMP.deserialize("&c用法：/r <内容>"));
                return;
            }
            UUID id = lastPartner.get(p.getUniqueId());
            Player to = id == null ? null : Bukkit.getPlayer(id);
            if (to == null) {
                sender.sendMessage(AMP.deserialize("&c没有可以回复的人（对方可能已下线）。"));
                return;
            }
            send(sender, to, String.join(" ", args));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        lastPartner.remove(e.getPlayer().getUniqueId());
    }
}
