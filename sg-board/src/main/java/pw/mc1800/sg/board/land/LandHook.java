package pw.mc1800.sg.board.land;

import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.entity.Player;

/** 「这是不是店主自己的地方」的判断。一个世界只归一个判断模块管。只在主线程调用。 */
public interface LandHook {

    /** 模块名，日志里用。 */
    String name();

    boolean handles(String world);

    /** 租 / 设点时：店主站在 here，能不能把传送点设在这里。 */
    Claim claim(Player owner, Location here);

    /**
     * 传送前：这块牌子现在的传送点还能不能用。
     * @param visitor 访客（店主自己传送时也会传进来）
     */
    TpCheck check(UUID owner, String world, Location stored, String resUuid, String resName, Player visitor);

    /** 租 / 设点的结果。ok 为 false 时 reason 是给玩家看的原因。 */
    record Claim(boolean ok, String reason, Location warp, String kind, String resUuid, String resName, String where) {
        public static Claim deny(String reason) {
            return new Claim(false, reason, null, null, null, null, null);
        }
    }

    /** 传送前检查的结果。 */
    record TpCheck(Result result, String reason, Location target, String resName) {
        public enum Result { OK, BAD, UNWELCOME }

        public static TpCheck ok(Location target) {
            return new TpCheck(Result.OK, null, target, null);
        }

        public static TpCheck bad(String reason) {
            return new TpCheck(Result.BAD, reason, null, null);
        }

        public static TpCheck unwelcome() {
            return new TpCheck(Result.UNWELCOME, "店主不欢迎你", null, null);
        }
    }
}
