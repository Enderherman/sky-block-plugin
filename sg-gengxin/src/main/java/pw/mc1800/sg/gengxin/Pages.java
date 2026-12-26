package pw.mc1800.sg.gengxin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;

/** 把更新排成书页。书一页 14 行、每行 114 像素，这里自己算行数，免得一页写太多被截掉。 */
final class Pages {

    static final int LINES = 14;
    private static final int WIDTH = 114;
    private static final int DATES = 9;

    private final List<Component> pages = new ArrayList<>();
    private Component page = Component.empty();
    private int used;

    private Pages() {
    }

    /** since 之后上线的标「新」。 */
    static List<Component> of(List<Batch> all, long since, long now) {
        TreeMap<LocalDate, List<Batch>> days = new TreeMap<>(Comparator.reverseOrder());
        all.stream().filter(b -> b.live() <= now).sorted(Comparator.comparingLong(Batch::live).reversed())
                .forEach(b -> days.computeIfAbsent(b.date(), d -> new ArrayList<>()).add(b));
        Pages p = new Pages();
        Component index = Component.text("圣光之城 更新日志\n\n", NamedTextColor.DARK_RED, TextDecoration.BOLD);
        Component list = Component.empty();
        int n = 0;
        for (var day : days.entrySet()) {
            if (p.pages.size() > 90) {
                break; // 一本书最多 100 页，太老的不放
            }
            p.flush();
            if (n++ < DATES) {
                int count = day.getValue().stream().mapToInt(b -> b.entries().size()).sum();
                boolean fresh = day.getValue().stream().anyMatch(b -> b.live() > since);
                list = list.append(Component.text(label(day.getKey()) + "  " + count + " 项", NamedTextColor.DARK_BLUE)
                                .decorate(TextDecoration.UNDERLINED)
                                .clickEvent(ClickEvent.changePage(p.pages.size() + 2))
                                .hoverEvent(HoverEvent.showText(Component.text("点这里翻过去"))))
                        .append(fresh ? Component.text(" 新", NamedTextColor.RED) : Component.empty())
                        .append(Component.newline());
            }
            p.add(Component.text("▍" + label(day.getKey()), NamedTextColor.DARK_RED, TextDecoration.BOLD), 1);
            for (Batch b : day.getValue()) {
                b.entries().forEach(e -> p.entry(e, b.live() > since));
            }
        }
        p.flush();
        Component foot = days.isEmpty() ? Component.text("还没有内容。")
                : Component.text("\n点日期翻过去，带下划线的名字点了就打开。", NamedTextColor.DARK_GRAY);
        List<Component> out = new ArrayList<>();
        out.add(Component.empty().append(index).append(list).append(foot));
        out.addAll(p.pages);
        return out;
    }

    private static String label(LocalDate d) {
        return d.getYear() + "." + d.getMonthValue() + "." + d.getDayOfMonth();
    }

    private void entry(Entry e, boolean fresh) {
        List<String> head = wrap(e.name() + (fresh ? " 新" : ""), true);
        List<String> body = wrap(e.text(), false);
        // 一条尽量完整放在一页；一整页都放不下的长文才拆开
        if (used > 0 && used + 1 + head.size() + Math.min(body.size(), LINES - 2) > LINES) {
            flush();
        }
        if (used > 0) {
            add(Component.empty(), 1);
        }
        Component name = Component.text(e.name(), NamedTextColor.DARK_BLUE, TextDecoration.BOLD);
        if (!e.cmd().isEmpty()) {
            name = name.decorate(TextDecoration.UNDERLINED).clickEvent(ClickEvent.runCommand(e.cmd()))
                    .hoverEvent(HoverEvent.showText(Component.text("点这里打开 " + e.cmd())));
        }
        add(Component.empty().append(name).append(fresh ? Component.text(" 新", NamedTextColor.RED) : Component.empty()), head.size());
        for (String line : body) {
            if (used >= LINES) {
                flush();
            }
            add(Component.text(line), 1);
        }
    }

    private void add(Component c, int lines) {
        page = page.append(c).append(Component.newline());
        used += lines;
    }

    private void flush() {
        if (used > 0) {
            pages.add(page);
        }
        page = Component.empty();
        used = 0;
    }

    /**
     * 自己断行。客户端见到空格就优先在空格断，中英文混排会断得很碎。
     * 这里只在放不下时断：不拆开连着的字母数字，也不让标点落在行首。
     */
    static List<String> wrap(String s, boolean bold) {
        List<String> out = new ArrayList<>();
        int start = 0;
        while (start < s.length()) {
            int w = 0;
            int end = start;
            while (end < s.length() && (w += (s.charAt(end) < 0x80 ? 6 : 9) + (bold ? 1 : 0)) <= WIDTH) {
                end++;
            }
            int cut = end;
            while (cut > start && cut < s.length() && !canBreak(s.charAt(cut - 1), s.charAt(cut))) {
                cut--;
            }
            if (cut == start) {
                cut = end; // 整行都断不开，只好硬断
            }
            out.add(s.substring(start, cut).strip());
            start = cut;
            while (start < s.length() && s.charAt(start) == ' ') {
                start++;
            }
        }
        return out;
    }

    private static boolean canBreak(char before, char after) {
        boolean word = before > ' ' && before < 0x80 && after > ' ' && after < 0x80;
        return !word && "，。、：；！？」』）》”".indexOf(after) < 0 && "「『（《“".indexOf(before) < 0;
    }
}
