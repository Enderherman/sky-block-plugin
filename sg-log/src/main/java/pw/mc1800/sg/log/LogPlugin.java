package pw.mc1800.sg.log;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.Filter;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.filter.AbstractFilter;
import org.apache.logging.log4j.core.filter.AbstractFilterable;
import org.apache.logging.log4j.core.impl.Log4jLogEvent;
import org.apache.logging.log4j.message.SimpleMessage;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * 在 Paper 自带的日志输出口上挂过滤器：控制台按规则静默或改写，日志文件只打码密码。
 * 不改启动参数、不换 log4j2.xml，插件卸下就恢复原样。
 */
public final class LogPlugin extends JavaPlugin {

    private static final long DEATH_TTL = 10_000;

    private volatile Rules rules;
    private volatile boolean showAll;
    private final AtomicLong dropped = new AtomicLong();
    private final Map<AbstractFilterable, Filter> installed = new HashMap<>();
    /** 自己已经记过的死亡：原版那句英文就不再显示。正文 → 过期时间 */
    private final Map<String, Long> ownDeaths = new ConcurrentHashMap<>();
    private Activity activity;

    @Override
    public void onLoad() {
        saveDefaultConfig();
        try {
            rules = read();
        } catch (Exception e) {
            getLogger().severe("config.yml 有错，日志保持原样：" + e.getMessage());
            return;
        }
        install();
    }

    @Override
    public void onEnable() {
        if (rules == null) {
            return;
        }
        activity = new Activity(this);
        activity.start();
        getLogger().info("已启用：控制台只看玩家行为，logs 文件保留全部。临时看全部输 sglog all");
    }

    @Override
    public void onDisable() {
        if (activity != null) {
            activity.flushAll();
        }
        installed.forEach(AbstractFilterable::removeFilter);
        installed.clear();
    }

    Rules rules() {
        return rules;
    }

    void ownDeath(String plain) {
        long now = System.currentTimeMillis();
        ownDeaths.values().removeIf(t -> t < now);
        ownDeaths.put(plain, now + DEATH_TTL);
    }

    private Rules read() throws java.io.IOException, InvalidConfigurationException {
        // 不用 reloadConfig：它读坏文件时只打日志、退回默认值，这里要让错误露出来
        YamlConfiguration y = new YamlConfiguration();
        y.load(new File(getDataFolder(), "config.yml"));
        List<String> mask = new ArrayList<>(y.getStringList("mask-commands"));
        mask.addAll(y.getStringList("mask-commands-extra"));
        return new Rules(y.getMapList("rules"), strings(y.getConfigurationSection("colors")),
                strings(y.getConfigurationSection("world-names")), mask);
    }

    private static Map<String, String> strings(ConfigurationSection s) {
        Map<String, String> out = new HashMap<>();
        if (s != null) {
            s.getKeys(false).forEach(k -> out.put(k, s.getString(k, "")));
        }
        return out;
    }

    private void install() {
        LoggerContext ctx = (LoggerContext) LogManager.getContext(false);
        for (Appender a : ctx.getConfiguration().getAppenders().values()) {
            boolean console = a.getName().equals("TerminalConsole") || a.getName().equals("ServerGuiConsole");
            if (!(console || a.getName().equals("File")) || !(a instanceof AbstractFilterable f)) {
                continue;
            }
            Filter filter = new Rewriter(a, console);
            filter.start();
            f.addFilter(filter);
            installed.put(f, filter);
        }
        if (installed.size() < 2) {
            getLogger().warning("没认出服务端的日志输出口，只挂上了 " + installed.size() + " 个，过滤可能不完整");
        }
    }

    /** 要改写的行：拦下原来的，把改过的直接交给同一个输出口（不再经过过滤器）。顺序不变。 */
    private final class Rewriter extends AbstractFilter {
        private final Appender target;
        private final boolean console;

        Rewriter(Appender target, boolean console) {
            this.target = target;
            this.console = console;
        }

        @Override
        public Result filter(LogEvent e) {
            Rules r = rules;
            String raw = e.getMessage() == null ? null : e.getMessage().getFormattedMessage();
            if (r == null || raw == null) {
                return Result.NEUTRAL;
            }
            String logger = e.getLoggerName();
            String out;
            try {
                out = r.mask(raw);
                if (console && !showAll) {
                    boolean severe = e.getLevel().isMoreSpecificThan(Level.ERROR) || e.getThrown() != null;
                    if (!severe && !Rules.SELF.equals(logger) && ownDeaths.remove(Rules.plain(out)) != null) {
                        out = null;
                    } else {
                        out = r.console(out, logger, e.getThreadName(), e.getLevel() == Level.WARN, severe);
                    }
                }
            } catch (RuntimeException ex) {
                return Result.NEUTRAL; // 规则写坏了也不能丢日志
            }
            if (out == null) {
                dropped.incrementAndGet();
                return Result.DENY;
            }
            if (out.equals(raw)) {
                return Result.NEUTRAL;
            }
            Log4jLogEvent.Builder b = new Log4jLogEvent.Builder(e).setMessage(new SimpleMessage(out));
            if (console && !showAll) {
                b.setLoggerName(""); // 已经有中文标签，不再重复插件名前缀
            }
            target.append(b.build());
            return Result.DENY;
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        switch (args.length == 0 ? "" : args[0].toLowerCase(java.util.Locale.ROOT)) {
            case "all" -> {
                showAll = true;
                sender.sendMessage("控制台现在显示全部日志，看完输 sglog quiet");
            }
            case "quiet" -> {
                showAll = false;
                sender.sendMessage("控制台恢复为只看玩家行为");
            }
            case "reload" -> {
                try {
                    rules = read();
                    if (activity != null) {
                        activity.reload();
                    }
                    sender.sendMessage("SG-Log 配置已重载");
                } catch (Exception e) {
                    sender.sendMessage("config.yml 有错，继续用原来的配置：" + e.getMessage());
                }
            }
            case "status" -> sender.sendMessage((showAll ? "显示全部" : "只看玩家行为") + "，开服以来静默了 "
                    + dropped.get() + " 行（都在 logs/latest.log 里）");
            default -> {
                return false;
            }
        }
        return true;
    }
}
