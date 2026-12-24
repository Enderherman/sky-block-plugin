package pw.mc1800.sg.yaml;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.logging.Logger;

/**
 * yml 存档的读写。Bukkit 自带的 loadConfiguration 遇到坏文件会当成空的，下一次保存就把整份存档冲掉了；
 * 这里读不出来时先把原文件另存一份，写的时候先写临时文件再换上去，断电也不会剩半个文件。
 */
public final class SafeYaml {

    private SafeYaml() {
    }

    /** 文件不存在返回空配置；内容坏了就备份成「原名.broken-时间」再返回空配置；连备份都做不了就抛异常，不让后面的保存盖掉它。 */
    public static YamlConfiguration load(File file, Logger log) {
        YamlConfiguration y = new YamlConfiguration();
        if (!file.exists()) {
            return y;
        }
        try {
            y.load(file);
            return y;
        } catch (IOException | InvalidConfigurationException e) {
            File bad = new File(file.getParentFile(), file.getName() + ".broken-" + System.currentTimeMillis());
            try {
                Files.copy(file.toPath(), bad.toPath());
            } catch (IOException io) {
                throw new IllegalStateException(file.getName() + " 读不出来，也备份不了，先不动它：" + io, e);
            }
            log.severe(file.getName() + " 读不出来，这次按空的处理，原文件已另存为 " + bad.getName() + "：" + e.getMessage());
            return new YamlConfiguration();
        }
    }

    public static void save(YamlConfiguration y, File file) throws IOException {
        Path to = file.getAbsoluteFile().toPath();
        Files.createDirectories(to.getParent());
        Path tmp = to.resolveSibling(file.getName() + ".tmp");
        Files.writeString(tmp, y.saveToString());
        try {
            Files.move(tmp, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
