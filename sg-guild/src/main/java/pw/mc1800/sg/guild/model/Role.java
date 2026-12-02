package pw.mc1800.sg.guild.model;

/** 公会职位。数字存进数据库，不能改顺序。 */
public enum Role {
    MEMBER(0), ELITE(1), VICE(2), LEADER(3);

    private final int code;

    Role(int code) {
        this.code = code;
    }

    public int code() {
        return code;
    }

    public boolean atLeast(Role other) {
        return code >= other.code;
    }

    public static Role of(int code) {
        for (Role r : values()) {
            if (r.code == code) {
                return r;
            }
        }
        return MEMBER;
    }

    /** 指令里用的名字：成员/精英/副会长/会长，或英文。 */
    public static Role parse(String s) {
        return switch (s.toLowerCase(java.util.Locale.ROOT)) {
            case "成员", "member" -> MEMBER;
            case "精英", "elite" -> ELITE;
            case "副会长", "vice" -> VICE;
            case "会长", "leader" -> LEADER;
            default -> null;
        };
    }
}
