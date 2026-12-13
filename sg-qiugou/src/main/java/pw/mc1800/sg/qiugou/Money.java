package pw.mc1800.sg.qiugou;

final class Money {
    private Money() {}

    static double round(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    static String fmt(double v) {
        double r = round(v);
        if (r == Math.rint(r)) {
            return String.valueOf((long) r);
        }
        return String.format("%.2f", r).replaceAll("0+$", "");
    }
}
