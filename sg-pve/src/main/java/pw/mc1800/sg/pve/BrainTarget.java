package pw.mc1800.sg.pve;

import org.bukkit.entity.Mob;

import java.lang.reflect.Method;

/** 旋风人、猪灵、嘎枝这类怪的目标记在「大脑」里，Bukkit 的 setTarget(null) 清不掉，这里直接清那条记忆。 */
final class BrainTarget {
    private static Object attackTarget;
    private static boolean broken;

    private BrainTarget() {
    }

    static void clear(Mob m) {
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
                if (x.getName().equals("eraseMemory") && x.getParameterCount() == 1) {
                    x.invoke(brain, attackTarget);
                    return;
                }
            }
            throw new NoSuchMethodException("eraseMemory");
        } catch (ReflectiveOperationException e) {
            broken = true;
            org.bukkit.Bukkit.getLogger().warning("[SG-PvE] 清不掉怪物大脑里的目标，旋风人、猪灵等仍可能追房外的人：" + e);
        }
    }
}
