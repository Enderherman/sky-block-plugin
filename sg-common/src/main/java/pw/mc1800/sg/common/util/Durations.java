package pw.mc1800.sg.common.util;

import java.util.Locale;

/** 解析配置里的时长：{@code 10s}、{@code 5m}、{@code 2h}、{@code 7d}，纯数字按秒算。 */
public final class Durations {

    private Durations() {
    }

    public static long toMillis(String text, long defMillis) {
        if (text == null || text.isBlank()) {
            return defMillis;
        }
        String s = text.trim().toLowerCase(Locale.ROOT);
        try {
            char unit = s.charAt(s.length() - 1);
            if (Character.isDigit(unit)) {
                return (long) (Double.parseDouble(s) * 1000);
            }
            double n = Double.parseDouble(s.substring(0, s.length() - 1));
            return switch (unit) {
                case 's' -> (long) (n * 1000);
                case 'm' -> (long) (n * 60_000);
                case 'h' -> (long) (n * 3_600_000);
                case 'd' -> (long) (n * 86_400_000);
                default -> defMillis;
            };
        } catch (NumberFormatException e) {
            return defMillis;
        }
    }
}
