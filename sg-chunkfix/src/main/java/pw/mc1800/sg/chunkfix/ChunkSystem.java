package pw.mc1800.sg.chunkfix;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.bukkit.World;

/**
 * 用反射读写 Paper（Moonrise）的区块系统。
 *
 * <p>正常情况下，一个区块只要还有「要生成到哪一步」的目标，就一定要么有正在跑的任务，要么在等邻居。
 * Paper 有个漏洞：邻居的任务被取消时，会把等它的区块从等待名单里去掉，却不重新安排，
 * 于是目标还在、任务没有、也不等谁，永远停在那里（多半停在 initialize_light）。
 */
final class ChunkSystem {
    private static final String PKG = "ca.spottedleaf.moonrise.patches.chunk_system.scheduling.";

    private final Method handle, scheduler, holders, holderAt, schedule, lock, unlock, runTask, level;
    private final Field manager, schedulingLock, ticketLock, x, z, goal, task, blockers, failed;
    private final int maxLevel, radius;

    ChunkSystem(World sample) throws ReflectiveOperationException {
        Class<?> holder = Class.forName(PKG + "NewChunkHolder");
        Class<?> sched = Class.forName(PKG + "ChunkTaskScheduler");
        Class<?> man = Class.forName(PKG + "ChunkHolderManager");
        Class<?> progress = Class.forName(PKG + "task.ChunkProgressionTask");
        handle = sample.getClass().getMethod("getHandle");
        scheduler = handle.getReturnType().getMethod("moonrise$getChunkTaskScheduler");
        manager = field(sched, "chunkHolderManager");
        schedulingLock = field(sched, "schedulingLockArea");
        ticketLock = field(man, "ticketLockArea");
        holders = man.getMethod("getChunkHolders");
        holderAt = man.getMethod("getChunkHolder", int.class, int.class);
        level = holder.getMethod("getTicketLevel");
        x = field(holder, "chunkX");
        z = field(holder, "chunkZ");
        goal = field(holder, "requestedGenStatus");
        task = field(holder, "generationTask");
        blockers = field(holder, "neighboursBlockingGenTask");
        failed = field(holder, "genTaskException");
        schedule = sched.getDeclaredMethod("schedule", int.class, int.class, goal.getType(), holder, List.class);
        schedule.setAccessible(true);
        Class<?> area = schedulingLock.getType();
        lock = area.getMethod("lock", int.class, int.class, int.class);
        unlock = area.getMethod("unlock", lock.getReturnType());
        runTask = progress.getMethod("schedule");
        maxLevel = field(man, "MAX_TICKET_LEVEL").getInt(null);
        radius = 2 * (int) sched.getMethod("getMaxAccessRadius").invoke(null); // 和 Paper 收尾任务时锁的范围一样
    }

    private static Field field(Class<?> c, String name) throws NoSuchFieldException {
        Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    /** 看起来卡死的区块。这里不加锁，可能误报，救之前会加锁再确认。 */
    List<Object> suspects(World world) throws ReflectiveOperationException {
        List<Object> out = new ArrayList<>();
        for (Object h : (Collection<?>) holders.invoke(manager.get(scheduler.invoke(handle.invoke(world))))) {
            if (goal.get(h) != null && stuck(h)) out.add(h);
        }
        return out;
    }

    private boolean stuck(Object h) throws ReflectiveOperationException {
        return goal.get(h) != null && task.get(h) == null && ((Collection<?>) blockers.get(h)).isEmpty()
                && failed.get(h) == null && (int) level.invoke(h) <= maxLevel;
    }

    /** 加锁确认后按原来的目标重新安排。返回 true 表示确实卡死并已重新排上。 */
    boolean rescue(World world, Object h) throws ReflectiveOperationException {
        Object sched = scheduler.invoke(handle.invoke(world));
        Object man = manager.get(sched);
        int cx = x.getInt(h), cz = z.getInt(h);
        List<Object> tasks = new ArrayList<>();
        Object tickets = ticketLock.get(man), scheduling = schedulingLock.get(sched);
        Object a = lock.invoke(tickets, cx, cz, radius);
        try {
            Object b = lock.invoke(scheduling, cx, cz, radius);
            try {
                if (holderAt.invoke(man, cx, cz) != h || !stuck(h)) return false;
                schedule.invoke(sched, cx, cz, goal.get(h), h, tasks);
            } finally {
                unlock.invoke(scheduling, b);
            }
        } finally {
            unlock.invoke(tickets, a);
        }
        for (Object t : tasks) runTask.invoke(t);
        return true;
    }

    int x(Object h) throws ReflectiveOperationException {
        return x.getInt(h);
    }

    int z(Object h) throws ReflectiveOperationException {
        return z.getInt(h);
    }
}
