package pw.mc1800.sg.taoyuan;

/** 吃的或喝的，能在身上留一段加成。 */
interface Meal {

    String id();

    String name();

    Buffs.Kind kind();
}
