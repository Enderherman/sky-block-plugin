package pw.mc1800.sg.log;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** 一份读好的配置：打码、静默、加标签。不可变，换配置时整个替换，日志线程随时可读。 */
final class Rules {

    static final String SELF = "SG-Log";
    private static final Pattern COLOR = Pattern.compile("\u001B\\[[;\\d]*m|§[0-9a-fk-orxA-FK-ORX]");
    private static final Pattern OWN = Pattern.compile("\\[([^\\]]+)\\] .*", Pattern.DOTALL);
    private static final Pattern WORLD = Pattern.compile("\\{world:([^}]*)}");
    private static final String SYSTEM_CHAT = "System chat: ";

    record Rule(Pattern match, Pattern thread, Pattern logger, boolean warn, boolean drop, String tag, String text) {
    }

    private final List<Rule> rules;
    private final Map<String, String> colors;
    private final Map<String, String> worlds;
    private final Pattern mask;

    Rules(List<Map<?, ?>> raw, Map<String, String> colors, Map<String, String> worlds, List<String> maskCommands) {
        this.colors = new HashMap<>(colors);
        this.worlds = new HashMap<>(worlds);
        List<Rule> list = new ArrayList<>();
        for (Map<?, ?> m : raw) {
            boolean drop = Boolean.TRUE.equals(m.get("drop"));
            if (m.get("match") == null || (!drop && m.get("text") == null)) {
                throw new IllegalArgumentException("规则缺 match，或者既没有 drop 也没有 text：" + m);
            }
            list.add(new Rule(compile(m.get("match")), compile(m.get("thread")), compile(m.get("logger")),
                    Boolean.TRUE.equals(m.get("warn")), drop, str(m.get("tag")), str(m.get("text"))));
        }
        this.rules = List.copyOf(list);
        // 长的在前，避免 "authme cp" 被别的词先截住
        String alt = maskCommands.stream().map(String::trim).filter(s -> !s.isEmpty())
                .sorted((a, b) -> b.length() - a.length())
                .map(s -> java.util.Arrays.stream(s.split("\\s+")).map(Pattern::quote).collect(Collectors.joining("\\s+")))
                .collect(Collectors.joining("|"));
        this.mask = alt.isEmpty() ? null : Pattern.compile(
                "(issued server command: /\\s*(?:[\\w-]+:)?(?:" + alt + "))\\s+\\S.*",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.DOTALL);
    }

    private static Pattern compile(Object o) {
        return o == null ? null : Pattern.compile(o.toString(), Pattern.DOTALL);
    }

    private static String str(Object o) {
        return o == null ? null : o.toString();
    }

    /** 密码打码；没有要打码的返回原串（同一个对象）。 */
    String mask(String msg) {
        if (mask == null || !msg.contains("issued server command: ")) {
            return msg;
        }
        Matcher m = mask.matcher(msg);
        return m.find() ? msg.substring(0, m.end(1)) + " ******" : msg;
    }

    static String plain(String msg) {
        String s = COLOR.matcher(msg).replaceAll("");
        return s.startsWith(SYSTEM_CHAT) ? s.substring(SYSTEM_CHAT.length()) : s;
    }

    String world(String name) {
        return worlds.getOrDefault(name, name);
    }

    /**
     * 控制台要显示什么。返回 null = 不显示；返回传入的 msg 同一个对象 = 原样；其他 = 改写后的正文。
     * severe：ERROR 以上或带堆栈；warn：WARN。
     */
    String console(String msg, String logger, String thread, boolean warn, boolean severe) {
        if (severe) {
            return msg;
        }
        if (thread != null && thread.startsWith("Async Chat Thread")) {
            return warn ? msg : tagged("聊天", msg.startsWith(SYSTEM_CHAT) ? msg.substring(SYSTEM_CHAT.length()) : msg);
        }
        String text = plain(msg);
        if (SELF.equals(logger)) {
            Matcher own = OWN.matcher(text);
            return own.matches() && colors.containsKey(own.group(1))
                    ? tagged(own.group(1), text.substring(own.end(1) + 2)) : msg;
        }
        for (Rule r : rules) {
            if (warn && !r.warn
                    || r.logger != null && (logger == null || !r.logger.matcher(logger).matches())
                    || r.thread != null && (thread == null || !r.thread.matcher(thread).matches())) {
                continue;
            }
            Matcher m = r.match.matcher(text);
            if (!m.matches()) {
                continue;
            }
            if (r.drop) {
                return null;
            }
            // $n 用实际内容替换；内容里的 $ 和 \ 不会再被解释
            StringBuilder sb = new StringBuilder();
            m.reset();
            m.find();
            m.appendReplacement(sb, r.text);
            String out = WORLD.matcher(sb).replaceAll(w -> Matcher.quoteReplacement(world(w.group(1))));
            return r.tag == null ? out : tagged(r.tag, out);
        }
        return msg;
    }

    private String tagged(String tag, String text) {
        String c = colors.getOrDefault(tag, "");
        return c.isEmpty() ? "[" + tag + "] " + text : "\u001B[" + c + "m[" + tag + "] " + text + "\u001B[0m";
    }
}
