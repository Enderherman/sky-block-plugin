package pw.mc1800.sg.gengxin;

import net.kyori.adventure.inventory.Book;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import pw.mc1800.sg.yaml.SafeYaml;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class GengxinPlugin extends JavaPlugin implements Listener {

    private static final long DAY = 86_400_000L;

    /** 玩家身上记的「看到哪了」：这个时间之后上线的更新都还没给他看过。 */
    private final NamespacedKey readKey = new NamespacedKey(this, "read");
    /** 这次进服前看到哪了，书里标「新」用；不能用 readKey，弹完它就往后挪了。 */
    private final Map<UUID, Long> before = new HashMap<>();
    private List<Batch> batches = List.of();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        saveResource("updates/README.txt", true);
        load();
        getServer().getPluginManager().registerEvents(this, this);
    }

    private void load() {
        long now = System.currentTimeMillis();
        File stateFile = new File(getDataFolder(), "state.yml");
        YamlConfiguration state = SafeYaml.load(stateFile, getLogger());
        File[] files = new File(getDataFolder(), "updates").listFiles((d, n) -> n.endsWith(".yml"));
        List<Batch> list = new ArrayList<>();
        boolean changed = false;
        for (File f : files == null ? new File[0] : files) {
            String id = f.getName().substring(0, f.getName().length() - 4);
            String key = "first-seen." + id.replace('.', '_');
            long first = state.getLong(key, now);
            try {
                list.add(Batch.parse(id, Files.readString(f.toPath()), first));
            } catch (IOException | InvalidConfigurationException e) {
                getLogger().warning("updates/" + f.getName() + " 读不了，先跳过：" + e.getMessage());
                continue; // 不记时间，改好以后才算上线
            }
            if (!state.contains(key)) {
                state.set(key, now);
                changed = true;
                getLogger().info("新的一批更新：" + id);
            }
        }
        if (changed) {
            try {
                SafeYaml.save(state, stateFile);
            } catch (IOException e) {
                getLogger().severe("state.yml 存不了，下次重启这批会再弹一次：" + e);
            }
        }
        batches = List.copyOf(list);
        getLogger().info("更新日志 " + batches.size() + " 批，共 " + batches.stream().mapToInt(b -> b.entries().size()).sum() + " 条");
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        long now = System.currentTimeMillis();
        long last = p.hasPlayedBefore() ? p.getLastPlayed() : now; // 在线时 getLastPlayed 仍是上次下线的时间
        Long read = p.getPersistentDataContainer().get(readKey, PersistentDataType.LONG);
        if (read == null) {
            read = last;
            mark(p, read); // 先记下，没等到弹就退出的人下次还能看到
        }
        long since = read;
        before.put(p.getUniqueId(), since);
        if (Batch.missed(batches, since, now).isEmpty()) {
            return;
        }
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (p.isOnline()) {
                show(p, since, now - last);
                mark(p, System.currentTimeMillis());
            }
        }, Math.max(1, getConfig().getLong("join-delay-seconds", 13)) * 20);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        before.remove(e.getPlayer().getUniqueId());
    }

    private void mark(Player p, long time) {
        p.getPersistentDataContainer().set(readKey, PersistentDataType.LONG, time);
    }

    private void show(Player p, long since, long away) {
        List<Entry> missed = Batch.missed(batches, since, System.currentTimeMillis());
        if (missed.isEmpty()) {
            return;
        }
        String when = away >= DAY ? "你离开的 " + away / DAY + " 天里更新了 " : "你不在的时候更新了 ";
        Component msg = Component.text("[更新] ", NamedTextColor.GOLD)
                .append(Component.text("欢迎回来！" + when + missed.size() + " 项：", NamedTextColor.WHITE));
        for (Entry e : missed.subList(0, Math.min(missed.size(), Math.max(1, getConfig().getInt("max-lines", 3))))) {
            Component line = Component.text("\n · ", NamedTextColor.GRAY).append(Component.text(e.name(), NamedTextColor.AQUA));
            if (!e.tail().isEmpty()) {
                line = line.append(Component.text("：" + e.tail(), NamedTextColor.WHITE));
            }
            Component hover = Component.text(e.text());
            if (!e.cmd().isEmpty()) {
                hover = hover.append(Component.text("\n点这里打开 " + e.cmd(), NamedTextColor.YELLOW));
                line = line.clickEvent(ClickEvent.runCommand(e.cmd()));
            }
            msg = msg.append(line.hoverEvent(HoverEvent.showText(hover)));
        }
        p.sendMessage(msg.append(Component.text("\n [点这里看全部]", NamedTextColor.YELLOW, TextDecoration.UNDERLINED)
                .clickEvent(ClickEvent.runCommand("/gengxin"))
                .hoverEvent(HoverEvent.showText(Component.text("以后想看随时输入 /gengxin")))));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (cmd.getName().equals("gengxin")) {
            if (!(sender instanceof Player p)) {
                sender.sendMessage("这个指令要在游戏里用，后台看 sggengxin list");
                return true;
            }
            long now = System.currentTimeMillis();
            long since = before.getOrDefault(p.getUniqueId(), now);
            // 从菜单点进来时，等菜单先关掉再开书
            Bukkit.getScheduler().runTaskLater(this, () -> {
                if (p.isOnline()) {
                    p.openBook(Book.book(Component.text("更新日志"), Component.text("圣光之城"), Pages.of(batches, since, now)));
                }
            }, 2);
            return true;
        }
        switch (args.length == 0 ? "" : args[0]) {
            case "list" -> batches.stream().sorted((a, b) -> Long.compare(b.live(), a.live())).forEach(b ->
                    sender.sendMessage(Batch.time(b.live()) + "  " + b.id() + "  " + b.entries().size() + " 条："
                            + String.join("、", b.entries().stream().map(Entry::name).toList())));
            case "reload" -> {
                reloadConfig();
                load();
                sender.sendMessage("已重读，共 " + batches.size() + " 批。写错的文件看后台日志。");
            }
            case "preview" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage("preview 要在游戏里用");
                    return true;
                }
                long days;
                try {
                    days = args.length > 1 ? Math.max(0, Long.parseLong(args[1])) : 7;
                } catch (NumberFormatException e) {
                    return false;
                }
                show(p, System.currentTimeMillis() - days * DAY, days * DAY);
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        return cmd.getName().equals("sggengxin") && args.length == 1
                ? Arrays.asList("list", "reload", "preview").stream().filter(s -> s.startsWith(args[0])).toList() : List.of();
    }
}
