package pw.mc1800.sg.pve;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 搬塔：开服着的时候别的插件会用内存覆盖文件，世界文件也占用着，所以提前把新文件放进 plugins/SG-PvE/move，
 * 重启时在 onLoad（插件都没启用、世界都没加载）一次换完。
 *
 * <p>move/list.txt 每行：做法、旧校验值、新校验值、目标（相对服务器目录），用 Tab 隔开；新文件是 move/files/目标。
 * 做法：SET 换文件（旧校验值必须对上，* 表示不看），NEW 新文件（目标必须不存在），OPT 旧校验值对得上才换，DEL 删掉。
 * 先全部检查，有一处不对就什么都不动；写到一半出错就全部还原。原文件留在 move/backup。做完清单改名，不会再做第二次。
 */
final class PendingMove {
    private record Step(String how, String old, String sha, Path target, Path source, String name) {
    }

    private PendingMove() {
    }

    static void run(Path root, Path dir, Logger log) {
        Path list = dir.resolve("list.txt");
        if (!Files.isRegularFile(list)) {
            return;
        }
        Path bak = dir.resolve("backup");
        List<Step> steps = new ArrayList<>();
        try {
            for (String line : Files.readAllLines(list, StandardCharsets.UTF_8)) {
                if (line.isBlank()) {
                    continue;
                }
                String[] a = line.split("\t");
                Path target = root.resolve(a[3]).normalize();
                if (!target.startsWith(root)) {
                    throw new IOException("目标在服务器目录外：" + a[3]);
                }
                Step s = new Step(a[0], a[1], a[2], target, dir.resolve("files").resolve(a[3]), a[3]);
                boolean there = Files.exists(target);
                if (!s.how.equals("DEL") && !sha(s.source).equals(s.sha)) {
                    throw new IOException("新文件不完整：" + s.name);
                }
                if (s.how.equals("NEW") && there) {
                    throw new IOException("本来不该有：" + s.name);
                }
                if (s.how.equals("SET") && (!there || !s.old.equals("*") && !sha(target).equals(s.old))) {
                    throw new IOException("和准备时不一样了：" + s.name);
                }
                if (s.how.equals("OPT") && (!there || !sha(target).equals(s.old))) {
                    log.warning("[搬塔] 跳过（和准备时不一样了，要手动改）：" + s.name);
                    continue;
                }
                steps.add(s);
            }
            if (Files.exists(bak)) {
                throw new IOException("备份目录已经有了，上次没收尾");
            }
        } catch (Exception ex) {
            log.log(Level.SEVERE, "[搬塔] 没有搬，什么都没动：" + ex.getMessage());
            return;
        }
        List<Step> done = new ArrayList<>();
        try {
            for (Step s : steps) {
                if (Files.exists(s.target)) {
                    Path b = bak.resolve(s.name);
                    Files.createDirectories(b.getParent());
                    Files.copy(s.target, b);
                }
            }
            for (Step s : steps) {
                done.add(s);
                if (s.how.equals("DEL")) {
                    Files.deleteIfExists(s.target);
                    continue;
                }
                Files.createDirectories(s.target.getParent());
                Files.copy(s.source, s.target, StandardCopyOption.REPLACE_EXISTING);
                if (!sha(s.target).equals(s.sha)) {
                    throw new IOException("写完对不上：" + s.name);
                }
                if (s.name.endsWith("SG-PvE/config.yml")) {
                    String t = Files.readString(s.target, StandardCharsets.UTF_8);
                    Files.writeString(s.target, t.replace("moved-at: 0", "moved-at: " + System.currentTimeMillis() / 1000), StandardCharsets.UTF_8);
                }
            }
            Files.move(list, dir.resolve("list.done.txt"), StandardCopyOption.REPLACE_EXISTING);
            log.info("[搬塔] 搬好了，换了 " + done.size() + " 个文件，原文件在 " + bak);
        } catch (Exception ex) {
            log.log(Level.SEVERE, "[搬塔] 出错，正在还原", ex);
            for (Step s : done) {
                try {
                    Path b = bak.resolve(s.name);
                    if (Files.exists(b)) {
                        Files.copy(b, s.target, StandardCopyOption.REPLACE_EXISTING);
                    } else {
                        Files.deleteIfExists(s.target);
                    }
                } catch (IOException e2) {
                    log.log(Level.SEVERE, "[搬塔] 还原失败，要手动从备份拷回：" + s.name, e2);
                }
            }
        }
    }

    private static String sha(Path p) throws IOException {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(p)));
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }
}
