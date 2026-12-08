package pw.mc1800.sg.mini;

/** 一个玩家在一张跑酷图上的进度和记录 */
public final class Progress {
    public final String course;
    /** 本轮是否在进行（到达第 1 关开始，通关或重置结束） */
    public boolean active;
    /** 本轮当前所在关 */
    public int level;
    /** 本轮解锁到的最高关 */
    public int maxLevel;
    /** 本轮累计耗时（只算在图里的时间） */
    public long runMs;
    /** 进入当前关时的 runMs */
    public long levelStartMs;
    /** 历史最高关（通关 = 关数 + 1） */
    public int bestLevel;
    /** 历史最高关第一次达到的时间（排行同关时先到者在前） */
    public long bestLevelAt;
    /** 最快通关耗时，0 = 没通关过 */
    public long bestMs;
    public int finishes;
    public boolean dirty;

    public Progress(String course) {
        this.course = course;
    }

    /** 练习时所在关（不存库，没在计时时用） */
    public int practiceLevel;

    public void startRun() {
        active = true;
        level = 1;
        maxLevel = 1;
        runMs = 0;
        levelStartMs = 0;
        dirty = true;
    }
}
