package pw.mc1800.sg.stall;

import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.LockInfo;
import java.lang.management.ManagementFactory;
import java.lang.management.MonitorInfo;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * 主线程超过 5 秒没动，就把所有线程的堆栈和锁写进 dumps/，日志里只写几行摘要（谁占着锁、机器忙不忙）。
 * Paper 自带的看门狗只印主线程，看不到是谁占着锁。
 */
public final class StallPlugin extends JavaPlugin {

    private static final long SEC = 1_000_000_000L;
    /** 卡住这么久记第一份；还卡着，到第二个数再记一份，好对比。一次卡顿最多这两份。 */
    private static final long[] AT = {5 * SEC, 12 * SEC};
    /** 两次卡顿的记录至少隔这么久，免得反复卡的时候一直写。 */
    private static final long GAP = 15 * SEC;
    private static final int KEEP = 20;
    private static final int MAX_CHARS = 1_000_000;
    private static final int DEPTH = 60;

    private volatile long beat;
    private volatile boolean running;
    private Thread main;
    private Thread watcher;

    @Override
    public void onEnable() {
        main = Thread.currentThread();
        running = true;
        // 第一次心跳在开服完成之后，开服那段不算卡
        getServer().getScheduler().runTaskTimer(this, () -> beat = System.nanoTime(), 1L, 1L);
        watcher = new Thread(this::watch, "SG-Stall");
        watcher.setDaemon(true);
        watcher.setPriority(Thread.MAX_PRIORITY);
        watcher.start();
    }

    @Override
    public void onDisable() {
        running = false;
        if (watcher != null) {
            watcher.interrupt();
        }
    }

    private void watch() {
        long lastDump = Long.MIN_VALUE / 2;
        long since = 0;      // 这次卡顿的起点（最后一次心跳），0 = 没在卡
        int done = 0;
        long slowest = 0;    // 这个检测线程自己被耽误的最长一次：很大就说明整台机器都忙不过来
        long before = System.nanoTime();
        long idle = before;
        while (running) {
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                return;
            }
            try {
                long now = System.nanoTime();
                long late = now - before - SEC / 2;
                before = now;
                long b = beat;
                if (b == 0 || Bukkit.getOnlinePlayers().isEmpty()) {   // 没人在线时 Paper 会暂停，不算卡
                    idle = now;
                    since = 0;
                    continue;
                }
                long from = Math.max(b, idle);
                if (since != 0 && from != since) {
                    if (done > 0) {
                        getLogger().warning(String.format("主线程恢复了，这次卡了约 %.1f 秒，检测线程自己最多被耽误 %.1f 秒",
                                (from - since) / (double) SEC, slowest / (double) SEC));
                    }
                    since = 0;
                }
                long stuck = now - from;
                if (stuck < SEC) {
                    continue;
                }
                if (since == 0) {
                    since = from;
                    done = 0;
                    slowest = 0;
                    machine();   // CPU 占用是「从上次问到现在」的平均，先问一次，记录时就是卡住这段的
                }
                slowest = Math.max(slowest, late);
                if (done < AT.length && stuck >= AT[done] && (done > 0 || now - lastDump >= GAP)) {
                    done++;
                    lastDump = now;
                    dump(stuck / (double) SEC, slowest / (double) SEC);
                }
            } catch (RuntimeException | IOException e) {
                getLogger().warning("卡顿记录没写成：" + e);
            }
        }
    }

    private void dump(double stuck, double slowest) throws IOException {
        ThreadMXBean mx = ManagementFactory.getThreadMXBean();
        long t = System.nanoTime();
        ThreadInfo[] all = mx.dumpAllThreads(true, true, DEPTH);
        long cost = (System.nanoTime() - t) / 1_000_000;

        Map<Long, ThreadInfo> byId = new HashMap<>();
        for (ThreadInfo i : all) {
            byId.put(i.getThreadId(), i);
        }
        // 主线程等的锁在谁手里，那个线程又在等谁，一路找下去
        List<ThreadInfo> chain = new ArrayList<>();
        ThreadInfo cur = byId.get(main.threadId());
        while (cur != null && !chain.contains(cur)) {
            chain.add(cur);
            cur = byId.get(cur.getLockOwnerId());
        }
        String machine = machine();

        StringBuilder s = new StringBuilder(1 << 17);
        s.append(LocalDateTime.now()).append(String.format("%n主线程已卡住 %.1f 秒，检测线程自己最多被耽误 %.1f 秒，抓取用了 %d 毫秒，共 %d 个线程%n",
                stuck, slowest, cost, all.length)).append(machine).append("\n\n===== 主线程和占锁的线程（依次往下找） =====\n");
        chain.forEach(i -> write(s, i));
        s.append("\n===== 其它线程 =====\n");
        // 正在跑或在等锁的排前面，文件写满时先丢闲着的
        Stream.of(all).filter(i -> !chain.contains(i)).sorted(Comparator.comparingInt(StallPlugin::rank)).forEach(i -> {
            if (s.length() < MAX_CHARS) {
                write(s, i);
            }
        });
        Path dir = getDataFolder().toPath().resolve("dumps");
        Files.createDirectories(dir);
        Path f = dir.resolve(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")) + ".txt");
        Files.writeString(f, s);
        clean(dir);

        getLogger().warning(String.format("主线程已卡住 %.1f 秒，全部线程写进了 %s。%s", stuck, f, machine));
        for (int i = 0; i < chain.size() && i < 4; i++) {
            ThreadInfo x = chain.get(i);
            getLogger().warning((i == 0 ? "主线程：" : "占着锁的：") + x.getThreadName() + " " + x.getThreadState()
                    + (x.getLockName() == null ? "" : "，在等 " + x.getLockName()) + "，" + top(x));
        }
    }

    private static int rank(ThreadInfo i) {
        return switch (i.getThreadState()) {
            case BLOCKED -> 0;
            case RUNNABLE -> 1;
            default -> i.getLockedMonitors().length + i.getLockedSynchronizers().length > 0 ? 2 : 3;
        };
    }

    /** 栈顶几行，跳过 JDK 自己的。 */
    private static String top(ThreadInfo i) {
        List<String> l = new ArrayList<>();
        for (StackTraceElement e : i.getStackTrace()) {
            if (!e.getClassName().startsWith("java.") && !e.getClassName().startsWith("jdk.") && l.size() < 4) {
                l.add(e.getClassName().substring(e.getClassName().lastIndexOf('.') + 1) + "." + e.getMethodName() + ":" + e.getLineNumber());
            }
        }
        return String.join(" < ", l);
    }

    private static void write(StringBuilder s, ThreadInfo i) {
        s.append("\n\"").append(i.getThreadName()).append("\" #").append(i.getThreadId()).append(' ').append(i.getThreadState());
        LockInfo w = i.getLockInfo();
        if (w != null) {
            s.append("，在等 ").append(w);
            if (i.getLockOwnerId() >= 0) {
                s.append("，它在 \"").append(i.getLockOwnerName()).append("\" #").append(i.getLockOwnerId()).append(" 手里");
            }
        }
        s.append('\n');
        StackTraceElement[] st = i.getStackTrace();
        for (int d = 0; d < st.length; d++) {
            s.append("    at ").append(st[d]).append('\n');
            for (MonitorInfo m : i.getLockedMonitors()) {
                if (m.getLockedStackDepth() == d) {
                    s.append("      - 占着 ").append(m).append('\n');
                }
            }
        }
        for (LockInfo l : i.getLockedSynchronizers()) {
            s.append("      - 占着 ").append(l).append('\n');
        }
    }

    /** 机器忙不忙：全机和本进程的 CPU、剩余内存、到现在为止的 GC 总时间。 */
    private static String machine() {
        StringBuilder s = new StringBuilder();
        if (ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os) {
            s.append(String.format("全机 CPU %.0f%%，本服 %.0f%%，剩余内存 %d MB", os.getCpuLoad() * 100, os.getProcessCpuLoad() * 100,
                    os.getFreeMemorySize() >> 20));
        }
        Runtime r = Runtime.getRuntime();
        s.append(String.format("，堆 %d/%d MB", (r.totalMemory() - r.freeMemory()) >> 20, r.maxMemory() >> 20));
        long gc = ManagementFactory.getGarbageCollectorMXBeans().stream().mapToLong(GarbageCollectorMXBean::getCollectionTime).sum();
        return s.append("，GC 累计 ").append(gc).append(" 毫秒").toString();
    }

    private static void clean(Path dir) throws IOException {
        List<Path> old;
        try (Stream<Path> l = Files.list(dir)) {
            old = l.filter(p -> p.getFileName().toString().matches("\\d{4}-\\d\\d-\\d\\d_\\d\\d-\\d\\d-\\d\\d\\.txt")).sorted().toList();
        }
        for (Path p : old.stream().limit(Math.max(0, old.size() - KEEP)).toList()) {
            Files.deleteIfExists(p);
        }
    }
}
