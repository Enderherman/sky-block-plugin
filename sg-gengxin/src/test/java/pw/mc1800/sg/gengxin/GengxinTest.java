package pw.mc1800.sg.gengxin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.InvalidConfigurationException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GengxinTest {

    private static final String TWO = """
            items:
              - {name: 小事, text: 一句话}
              - {name: 大事, text: 两句话, cmd: dh baoshi, top: true}
            """;

    @Test
    void liveTimeAndOrder() throws Exception {
        Batch old = Batch.parse("a", TWO, 100);
        Batch fresh = Batch.parse("b", TWO.replace("小事", "新小事").replace("大事", "新大事"), 200);
        List<Batch> all = List.of(old, fresh);
        assertEquals(List.of("新大事", "大事", "新小事", "小事"), names(Batch.missed(all, 50, 300)));
        assertEquals(List.of("新大事", "新小事"), names(Batch.missed(all, 100, 300)));
        assertEquals(List.of(), names(Batch.missed(all, 200, 300)));
        assertEquals(List.of("大事", "小事"), names(Batch.missed(all, 50, 150)), "还没到时间的不弹");
        assertEquals("/dh baoshi", old.entries().get(1).cmd());
    }

    private static List<String> names(List<Entry> l) {
        return l.stream().map(Entry::name).toList();
    }

    @Test
    void timeIsBeijing() throws Exception {
        assertEquals("2026-12-25 16:18", Batch.time(Batch.parse("a", "time: '2026-12-25 16:18'\n" + TWO, 1).live()));
        assertEquals(1798186680000L, Batch.parse("a", "time: '2026-12-25 16:18'\n" + TWO, 1).live());
    }

    @Test
    void badFilesAreRejected() {
        assertThrows(InvalidConfigurationException.class, () -> Batch.parse("a", "time: 昨天\n" + TWO, 1));
        assertThrows(InvalidConfigurationException.class, () -> Batch.parse("a", "items: []", 1));
        assertThrows(InvalidConfigurationException.class, () -> Batch.parse("a", "items: [{name: 只有名字}]", 1));
    }

    @Test
    void wrapKeepsWordsAndPunctuation() {
        assertEquals(List.of("一二三四五六七八九十一二", "三"), Pages.wrap("一二三四五六七八九十一二三", false));
        assertEquals(List.of("一二 三四五六七八九十一", "二三"), Pages.wrap("一二 三四五六七八九十一二三", false), "空格不提前断");
        assertEquals(List.of("一二三四五六七八九十一", "二，三"), Pages.wrap("一二三四五六七八九十一二，三", false), "标点不在行首");
        assertEquals(List.of("一二三四五六七八九十一", "10F 首领"), Pages.wrap("一二三四五六七八九十一 10F 首领", false), "10F 不拆开");
    }

    @Test
    void pagesHoldEverythingAndNeverOverflow() throws Exception {
        String text = "很长的说明".repeat(60);
        Batch b = Batch.parse("a", "items: [{name: 短, text: 一句}, {name: 长, text: " + text + "}, {name: 末, text: 完}]", 1);
        List<Component> pages = Pages.of(List.of(b), 0, 10);
        StringBuilder all = new StringBuilder();
        for (Component c : pages.subList(1, pages.size())) {
            String s = PlainTextComponentSerializer.plainText().serialize(c);
            all.append(s.replace("\n", ""));
            assertTrue(s.stripTrailing().lines().count() <= Pages.LINES);
        }
        assertTrue(all.toString().endsWith(text + "末 新完"));
    }
}
