package pw.mc1800.sg.pve;

import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;

/** 旋风人、猪灵、嘎枝这类怪的目标记在「大脑」里，Bukkit 的 setTarget 管不到，这里直接改那条记忆。 */
final class BrainTarget {
    private static Object attackTarget;
    private static boolean broken;

    private BrainTarget() {
    }

    static void clear(Mob m) {
        change(m, null);
    }

    static void set(Mob m, Player p) {
        change(m, p);
    }

    private static void change(Mob m, Player p) {
        if (broken) {
            return;
        }
        try {
            Object handle = m.getClass().getMethod("getHandle").invoke(m);
            Object brain = handle.getClass().getMethod("getBrain").invoke(handle);
            if (attackTarget == null) {
                attackTarget = Class.forName("net.minecraft.world.entity.ai.memory.MemoryModuleType").getField("ATTACK_TARGET").get(null);
            }
            for (Method x : brain.getClass().getMethods()) {
                if (p == null && x.getName().equals("eraseMemory") && x.getParameterCount() == 1) {
                    x.invoke(brain, attackTarget);
                    return;
                }
                if (p != null && x.getName().equals("setMemory") && x.getParameterCount() == 2
                        && x.getParameterTypes()[1] == Object.class) {
                    x.invoke(brain, attackTarget, p.getClass().getMethod("getHandle").invoke(p));
                    return;
                }
            }
            throw new NoSuchMethodException("Brain 的 eraseMemory / setMemory");
        } catch (ReflectiveOperationException e) {
            broken = true;
            org.bukkit.Bukkit.getLogger().warning("[SG-PvE] 改不了怪物大脑里的目标，旋风人、猪灵等的锁敌会不准：" + e);
        }
    }
}
