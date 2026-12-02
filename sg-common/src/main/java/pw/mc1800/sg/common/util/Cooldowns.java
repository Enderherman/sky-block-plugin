package pw.mc1800.sg.common.util;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 简单的冷却表：key → 到期时间（毫秒）。 */
public final class Cooldowns<K> {

    private final Map<K, Long> until = new ConcurrentHashMap<>();

    /** 剩余毫秒，0 表示可用。 */
    public long remaining(K key) {
        Long t = until.get(key);
        if (t == null) {
            return 0;
        }
        long left = t - System.currentTimeMillis();
        if (left <= 0) {
            until.remove(key);
            return 0;
        }
        return left;
    }

    public void start(K key, long millis) {
        if (millis > 0) {
            until.put(key, System.currentTimeMillis() + millis);
        }
    }

    public void clear(K key) {
        until.remove(key);
    }

    /** 清理过期项，防止内存一直涨。 */
    public void purge() {
        long now = System.currentTimeMillis();
        until.values().removeIf(t -> t <= now);
    }
}
