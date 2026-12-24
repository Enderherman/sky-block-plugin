package pw.mc1800.sg.yaml;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SafeYamlTest {

    private static final Logger LOG = Logger.getLogger("test");

    @TempDir
    Path dir;

    @Test
    void savesAndReadsBack() throws Exception {
        File f = dir.resolve("sub/data.yml").toFile();
        assertTrue(SafeYaml.load(f, LOG).getKeys(false).isEmpty());
        YamlConfiguration y = new YamlConfiguration();
        y.set("名字", "圣光");
        SafeYaml.save(y, f);
        y.set("次数", 2);
        SafeYaml.save(y, f);
        YamlConfiguration r = SafeYaml.load(f, LOG);
        assertEquals("圣光", r.getString("名字"));
        assertEquals(2, r.getInt("次数"));
        assertEquals(1, f.getParentFile().list().length);
    }

    @Test
    void keepsBrokenFile() throws Exception {
        Path f = dir.resolve("data.yml");
        String bad = "players:\n  a: 1\n b: [2\n";
        Files.writeString(f, bad);
        assertTrue(SafeYaml.load(f.toFile(), LOG).getKeys(false).isEmpty());
        SafeYaml.save(new YamlConfiguration(), f.toFile());
        String[] left = dir.toFile().list((d, n) -> n.startsWith("data.yml.broken-"));
        assertEquals(1, left.length);
        assertEquals(bad, Files.readString(dir.resolve(left[0])));
        assertFalse(Files.exists(dir.resolve("data.yml.tmp")));
    }
}
