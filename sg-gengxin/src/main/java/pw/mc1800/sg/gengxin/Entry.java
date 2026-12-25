package pw.mc1800.sg.gengxin;

/** 一条更新。short 和 cmd 没写时是空串。 */
record Entry(String name, String text, String brief, String cmd, boolean top) {

    /** 聊天框里名字后面那半句。 */
    String tail() {
        return brief.isEmpty() ? cmd : brief;
    }
}
