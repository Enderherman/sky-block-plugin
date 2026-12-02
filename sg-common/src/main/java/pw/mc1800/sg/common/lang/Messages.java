package pw.mc1800.sg.common.lang;

import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * 语言文件 messages_zh_CN.yml（MiniMessage 格式）。文件里缺的键用 jar 里自带的默认值补上。
 * 文本里可以用 {@code <prefix>} 引用 prefix 键，用 {@code <名字>} 引用调用时传入的占位符。
 */
public final class Messages {

    public static final String FILE_NAME = "messages_zh_CN.yml";

    private final JavaPlugin plugin;
    private final MiniMessage mm = MiniMessage.miniMessage();
    private YamlConfiguration config = new YamlConfiguration();
    private YamlConfiguration defaults = new YamlConfiguration();

    public Messages(JavaPlugin plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        File file = new File(plugin.getDataFolder(), FILE_NAME);
        if (!file.exists()) {
            plugin.saveResource(FILE_NAME, false);
        }
        config = YamlConfiguration.loadConfiguration(file);
        defaults = new YamlConfiguration();
        try (InputStream in = plugin.getResource(FILE_NAME)) {
            if (in != null) {
                defaults = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
            }
        } catch (Exception e) {
            plugin.getLogger().warning("读取默认语言文件失败：" + e);
        }
    }

    public String raw(String key) {
        String s = config.getString(key);
        if (s == null) {
            s = defaults.getString(key);
        }
        return s == null ? "<red>缺少语言键 " + key : s;
    }

    public Component get(String key, TagResolver... resolvers) {
        TagResolver prefix = Placeholder.parsed("prefix", raw("prefix"));
        return mm.deserialize(raw(key), TagResolver.resolver(TagResolver.resolver(resolvers), prefix));
    }

    public void send(Audience to, String key, TagResolver... resolvers) {
        to.sendMessage(get(key, resolvers));
    }

    public void actionBar(Audience to, String key, TagResolver... resolvers) {
        to.sendActionBar(get(key, resolvers));
    }

    public MiniMessage miniMessage() {
        return mm;
    }

    /** 不解析标签的纯文本占位符（玩家名、公会名等，防止玩家注入格式）。 */
    public static TagResolver text(String name, Object value) {
        return Placeholder.unparsed(name, String.valueOf(value));
    }

    /** 会解析 MiniMessage 标签的占位符（配置里写的前缀等）。 */
    public static TagResolver parsed(String name, String value) {
        return Placeholder.parsed(name, value);
    }

    public static TagResolver component(String name, Component value) {
        return Placeholder.component(name, value);
    }
}
