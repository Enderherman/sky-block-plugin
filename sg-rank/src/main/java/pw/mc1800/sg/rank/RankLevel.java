package pw.mc1800.sg.rank;

/** 一级军衔。exp 是累计经验门槛，prefix 是 MiniMessage。 */
public record RankLevel(int id, String name, int exp, String prefix) {
}
