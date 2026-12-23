package pw.mc1800.sg.log;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/** 用线上日志的原句核对默认配置。 */
class RulesTest {
    private static final String MAIN = "Server thread";
    private final YamlConfiguration y = YamlConfiguration.loadConfiguration(new InputStreamReader(
            RulesTest.class.getResourceAsStream("/config.yml"), StandardCharsets.UTF_8));
    private final List<String> maskList = y.getStringList("mask-commands");
    private final Rules r = new Rules(y.getMapList("rules"), Map.of(), Map.of("zhucheng", "主城"), maskList);

    private String show(String logger, String msg) {
        return r.console(msg, logger, MAIN, false, false);
    }

    @Test
    void 刷屏静默() {
        for (String s : List.of(
                "Named entity Husk['尸壳'/1826239, uuid='x', x=3.44] died: 尸壳 was slain by trntape",
                "[军衔] 已把 Azure_Rainy 的军衔经验改为 29688（中将）",
                "\u001B[33m[军衔]\u001B[0m 已把 A 的军衔经验改为 1（中将）",
                "[扫地娘] 还有 8 分钟就要来打扫啦～地上的宝贝快捡起来哦！",
                "System chat: Custom bossbar [扫地娘 10 秒后开扫～] has changed value to 10",
                "Created custom bossbar [扫地娘 10 秒后开扫～]",
                "System chat: Removed custom bossbar [扫地娘 1 秒后开扫～]",
                "Nothing changed. Those players are already on the bossbar with nobody to add or remove",
                "System chat: Nothing changed. The bossbar is already visible",
                "System chat: No bossbar exists with the ID 'xclearlag:saodi'",
                "Thread RCON Client /127.0.0.1 shutting down",
                "System chat: Teleported Azure_Rainy to 0.500000, 232.000000, 300.500000",
                "[+]  Ethan 来到了生存一区", "System chat: [-] Ethan 离开了生存一区",
                "[刷怪塔事件] 狂潮 开始了！塔里所有刷怪点刷新快一倍（5 分钟）")) {
            assertNull(show("", s), s);
        }
        assertNull(show("SkinsRestorer", "Auto updater was manually disabled. x See why at:\nhttps://x"));
        assertNull(show("MythicMobs", "Loaded 5 dialog definition(s)"));
        assertEquals("[深渊] Ethan 结束（LEAVE）：第 1 层起", show("SG-Abyss", "Ethan 结束（LEAVE）：第 1 层起"));
        assertNull(show("BentoBox", "Downloading data from GitHub..."));
        assertNull(r.console("Ethan moved wrongly!", "", MAIN, true, false));
    }

    @Test
    void 玩家行为加标签() {
        assertEquals("[指令] trntape 执行 /back", show("", "trntape issued server command: /back"));
        assertEquals("[指令] a 执行 /say $1 \\x", show("", "a issued server command: /say $1 \\x"));
        assertEquals("[进出] Ethan 进服，在 lingdi -105,63,-243", show("",
                "Ethan[/127.0.0.1:5] logged in with entity id 1574218 at ([minecraft:lingdi]-105.14572482288727, 63.0, -243.28969673296072)"));
        assertEquals("[进出] Ethan 进服，在 主城 0,65,-64", show("",
                "Ethan[/<IP>] logged in with entity id 1 at ([minecraft:zhucheng]0.5, 65.0, -64.5)"));
        assertEquals("[进出] Ethan 退出", show("", "Ethan lost connection: Disconnected"));
        assertEquals("[成就] trntape 达成 [Eye Spy]", show("", "System chat: trntape has made the advancement [Eye Spy]"));
        assertEquals("[交易] Ethan 发布求购 q20：REDSTONE ×128 单价 5.0，扣 690.0",
                show("SG-Qiugou", "Ethan 发布求购 q20：REDSTONE ×128 单价 5.0，扣 690.0"));
    }

    @Test
    void 聊天不会被规则误伤() {
        assertEquals("[聊天] [扫地娘] x", r.console("[扫地娘] x", "", "Async Chat Thread - #14", false, false));
    }

    @Test
    void 报错和其他内容原样() {
        String boss = "[世界BOSS] 堕落圣骑士 没能被击败，已经离开了……";
        assertSame(boss, show("", boss));
        String err = "Named entity x died: y";
        assertSame(err, r.console(err, "", MAIN, false, true));
        assertSame(err, r.console(err, "", MAIN, true, false));
        String fast = "trntape moved too quickly! 1,2,3";
        assertSame(fast, r.console(fast, "", MAIN, true, false));
    }

    @Test
    void 密码打码() {
        assertEquals("a issued server command: /login ******", r.mask("a issued server command: /login abc"));
        assertEquals("a issued server command: /authme:L ******", r.mask("a issued server command: /authme:L abc"));
        assertEquals("a issued server command: /authme password ******",
                r.mask("a issued server command: /authme password b abc"));
        for (String s : List.of("a issued server command: /lands abc", "a issued server command: /r 你好",
                "a issued server command: /login")) {
            assertSame(s, r.mask(s));
        }
        List<String> lobby = new java.util.ArrayList<>(maskList);
        lobby.add("r");
        assertEquals("a issued server command: /r ******",
                new Rules(List.of(), Map.of(), Map.of(), lobby).mask("a issued server command: /r p p"));
    }
}
