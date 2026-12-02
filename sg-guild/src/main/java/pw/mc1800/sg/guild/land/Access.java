package pw.mc1800.sg.guild.land;

/** 公会地里要检查的操作类型。 */
public enum Access {
    /** 放/破坏方块、用桶、放实体、点火等 */
    BUILD,
    /** 打开箱子、熔炉等容器 */
    CONTAINER,
    /** 门、活板门、栅栏门、按钮、拉杆、压力板 */
    DOOR,
    /** 展示框、盔甲架、动物、载具等实体 */
    ENTITY
}
