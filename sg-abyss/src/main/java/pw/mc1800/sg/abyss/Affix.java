package pw.mc1800.sg.abyss;

/** 精英词缀。 */
enum Affix {
    KUANGBAO("狂暴", "跑得快、打得疼"),
    TIEBI("铁壁", "受到的伤害 -35%"),
    XIXUE("吸血", "打到人会回血"),
    FENLIE("分裂", "死后跳出两只小怪"),
    LEITING("雷霆", "不断在你脚下落雷，看到红圈就躲"),
    HANBING("寒冰", "打到人会减速"),
    JUDU("剧毒", "打到人会中毒");

    final String title;
    final String desc;

    Affix(String title, String desc) {
        this.title = title;
        this.desc = desc;
    }
}
