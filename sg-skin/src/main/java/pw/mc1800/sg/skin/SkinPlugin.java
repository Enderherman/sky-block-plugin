package pw.mc1800.sg.skin;

import com.google.inject.Inject;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.Dependency;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.skinsrestorer.api.SkinsRestorer;
import net.skinsrestorer.api.SkinsRestorerProvider;
import net.skinsrestorer.api.property.InputDataResult;
import net.skinsrestorer.api.property.SkinIdentifier;
import net.skinsrestorer.api.property.SkinVariant;
import org.slf4j.Logger;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

/**
 * 玩家登录后进子服时，读 LittleSkin 上同名角色的皮肤，经 SkinsRestorer（MineSkin）转成 Mojang 签名材质。
 * 原版客户端只加载 textures.minecraft.net 的材质，所以不能直接下发 littleskin.cn 的地址。
 */
@Plugin(id = "sgskin", name = "SG-Skin", version = "1.0.0", authors = {"圣光之城"},
        dependencies = @Dependency(id = "skinsrestorer"))
public final class SkinPlugin {

    /** 登录大厅：人在这里时可能还没输密码，不做任何同步。 */
    private static final String LOGIN_SERVER = "lobby";
    private static final Duration HTTP_TIMEOUT = Duration.ofSeconds(8);
    private static final long COMMAND_COOLDOWN_MS = 60_000;
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");

    private final ProxyServer proxy;
    private final Logger logger;
    private final Path stateFile;
    /** 玩家 UUID -> 上次由本插件换上的皮肤地址。 */
    private final Properties synced = new Properties();
    private final Set<UUID> checked = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> lastCommand = new ConcurrentHashMap<>();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(HTTP_TIMEOUT).build();
    /** 单线程：MineSkin 有频率限制，排队一个个来。 */
    private final ExecutorService worker = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().name("sg-skin").daemon().factory());

    @Inject
    public SkinPlugin(ProxyServer proxy, Logger logger, @DataDirectory Path dataDirectory) {
        this.proxy = proxy;
        this.logger = logger;
        this.stateFile = dataDirectory.resolve("synced.properties");
    }

    @Subscribe
    public void onInit(ProxyInitializeEvent event) {
        if (Files.exists(stateFile)) {
            try (var in = Files.newInputStream(stateFile)) {
                synced.load(in);
            } catch (IOException e) {
                logger.warn("读取 {} 失败", stateFile, e);
            }
        }
        var commands = proxy.getCommandManager();
        commands.register(commands.metaBuilder("pifu").aliases("littleskin").plugin(this).build(),
                (SimpleCommand) this::onCommand);
    }

    @Subscribe
    public void onShutdown(ProxyShutdownEvent event) {
        worker.shutdownNow();
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        checked.remove(event.getPlayer().getUniqueId());
        lastCommand.remove(event.getPlayer().getUniqueId());
    }

    @Subscribe
    public void onServer(ServerPostConnectEvent event) {
        Player player = event.getPlayer();
        if (loggedIn(player) && checked.add(player.getUniqueId())) {
            worker.execute(() -> sync(player, false));
        }
    }

    private void onCommand(SimpleCommand.Invocation invocation) {
        if (!(invocation.source() instanceof Player player)) {
            invocation.source().sendMessage(Component.text("这个指令要在游戏里用"));
            return;
        }
        if (!loggedIn(player)) {
            tell(player, "请先登录并进入一个分区，再同步皮肤。", NamedTextColor.YELLOW);
            return;
        }
        long now = System.currentTimeMillis();
        Long last = lastCommand.get(player.getUniqueId());
        if (last != null && now - last < COMMAND_COOLDOWN_MS) {
            tell(player, "刚同步过，请 " + (COMMAND_COOLDOWN_MS - (now - last)) / 1000 + " 秒后再试。", NamedTextColor.YELLOW);
            return;
        }
        lastCommand.put(player.getUniqueId(), now);
        tell(player, "正在读取 LittleSkin 上的同名角色「" + player.getUsername() + "」……", NamedTextColor.GRAY);
        worker.execute(() -> sync(player, true));
    }

    private static boolean loggedIn(Player player) {
        return player.getCurrentServer()
                .map(s -> !s.getServerInfo().getName().equals(LOGIN_SERVER))
                .orElse(false);
    }

    /** @param asked 玩家自己敲了 /pifu：覆盖他用 /skin 选的皮肤，并告诉他结果。 */
    private void sync(Player player, boolean asked) {
        try {
            if (!player.isActive() || !NAME.matcher(player.getUsername()).matches()) {
                return;
            }
            SkinsRestorer api = SkinsRestorerProvider.get();
            String key = player.getUniqueId().toString();
            String previous = synced.getProperty(key);
            Optional<SkinIdentifier> current = api.getPlayerStorage().getSkinIdOfPlayer(player.getUniqueId());
            if (!asked && !mayReplace(previous, current.map(SkinIdentifier::getIdentifier).orElse(null))) {
                return;
            }
            Optional<LittleSkinTexture> found = fetch(player.getUsername());
            if (found.isEmpty()) {
                if (asked) {
                    tell(player, "LittleSkin 上没有同名角色，或者角色还没选皮肤。", NamedTextColor.YELLOW);
                }
                return;
            }
            LittleSkinTexture texture = found.get();
            if (!asked && texture.url().equals(previous)) {
                return;
            }
            Optional<InputDataResult> skin = api.getSkinStorage().findOrCreateSkinData(
                    texture.url(), texture.slim() ? SkinVariant.SLIM : SkinVariant.CLASSIC);
            if (skin.isEmpty()) {
                throw new IOException("SkinsRestorer 没有返回皮肤");
            }
            api.getPlayerStorage().setSkinIdOfPlayer(player.getUniqueId(), skin.get().getIdentifier());
            synced.setProperty(key, skin.get().getIdentifier().getIdentifier());
            save();
            if (player.isActive()) {
                api.getSkinApplier(Player.class).applySkin(player, skin.get().getProperty());
                tell(player, "已换上你在 LittleSkin 的皮肤。想换别的用 /skin。", NamedTextColor.GREEN);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            logger.warn("同步 {} 的 LittleSkin 皮肤失败：{}", player.getUsername(), e.toString());
            if (asked) {
                tell(player, "这次没同步成功，过一会儿再试。", NamedTextColor.RED);
            }
        }
    }

    /** 只替换「没选过皮肤」或「还是我们上次换的那张」，不动玩家自己用 /skin 选的。 */
    static boolean mayReplace(String previous, String current) {
        return previous == null ? current == null : previous.equals(current);
    }

    private Optional<LittleSkinTexture> fetch(String name) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create("https://littleskin.cn/csl/" + name + ".json"))
                .timeout(HTTP_TIMEOUT)
                .header("User-Agent", "SG-Skin/1.0.0")
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() == 404) {
            return Optional.empty();
        }
        if (response.statusCode() != 200) {
            throw new IOException("LittleSkin 返回 " + response.statusCode());
        }
        return LittleSkinTexture.parse(response.body());
    }

    private void save() throws IOException {
        Files.createDirectories(stateFile.getParent());
        try (var out = Files.newOutputStream(stateFile)) {
            synced.store(out, null);
        }
    }

    private static void tell(Player player, String text, NamedTextColor color) {
        player.sendMessage(Component.text("[皮肤] ", NamedTextColor.AQUA).append(Component.text(text, color)));
    }
}
