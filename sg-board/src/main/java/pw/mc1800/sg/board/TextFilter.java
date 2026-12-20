package pw.mc1800.sg.board;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 改字审核（B7）：宽度、屏蔽词、外服广告、冒充官方。返回 null 表示通过，否则是原因。 */
final class TextFilter {

    private static final Pattern URL = Pattern.compile(
            "(?i)(https?://|www\\.|[a-z0-9-]+\\s*[.。,，]\\s*(com|cn|net|top|xyz|pw|cc|me|org|io|vip|club|fun|site|online|gg|tk|ml|icu))");
    private static final Pattern IP = Pattern.compile("\\d{1,3}\\s*[.。,，]\\s*\\d{1,3}\\s*[.。,，]\\s*\\d{1,3}\\s*[.。,，]\\s*\\d{1,3}");
    private static final Pattern DIGITS = Pattern.compile("\\d+");

    private TextFilter() {}

    /** 估算一行的像素宽度：汉字等宽字符按 cjk 像素，其余按 6 像素（空格 4）。 */
    static int width(String s, int cjk) {
        int w = 0;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == ' ') {
                w += 4;
            } else if (cp < 0x2E80) {
                w += (cp == 'i' || cp == 'l' || cp == '!' || cp == '.' || cp == ',' || cp == '\'' || cp == '|') ? 2 : 6;
            } else {
                w += cjk;
            }
        }
        return w;
    }

    static String check(Settings s, String[] lines) {
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i] == null ? "" : lines[i];
            if (line.length() > 40 || width(line, s.cjkWidth()) > s.maxLineWidth()) {
                return "第 " + (i + 1) + " 行太长了，最多大约 " + (s.maxLineWidth() / Math.max(1, s.cjkWidth())) + " 个汉字";
            }
            for (int k = 0; k < line.length(); k++) {
                char c = line.charAt(k);
                if (c == '§' || Character.isISOControl(c)) {
                    return "第 " + (i + 1) + " 行有不能用的字符";
                }
            }
            all.append(line).append(' ');
        }
        String text = all.toString();
        String first = lines[0] == null ? "" : lines[0].strip();
        for (String p : s.blockedPrefixes()) {
            if (!p.isEmpty() && first.toLowerCase(Locale.ROOT).startsWith(p.toLowerCase(Locale.ROOT))) {
                return "不能用「" + p + "」开头（防止冒充服务器通知）";
            }
        }
        String squeezed = squeeze(text);
        for (String w : s.blockedWords()) {
            String sw = squeeze(w);
            if (!sw.isEmpty() && squeezed.contains(sw)) {
                return "有不能用的词";
            }
        }
        if (s.blockUrls() && URL.matcher(text).find()) {
            return "不能写网址";
        }
        if (s.blockIps() && IP.matcher(text).find()) {
            return "不能写 IP 地址";
        }
        // 连续数字：先把空格和符号去掉再数，防止「6 4 7 6 8 4」这样拆开写
        String digitsOnly = text.replaceAll("[\\s\\p{Punct}，。、·\\-—_]", "");
        Matcher m = DIGITS.matcher(digitsOnly);
        while (m.find()) {
            String run = m.group();
            if (run.length() > s.maxDigitRun() && !s.digitWhitelist().contains(run)) {
                return "不能写 " + (s.maxDigitRun() + 1) + " 位以上的连续数字（QQ 号、群号）";
            }
        }
        return null;
    }

    /** 去掉空格、符号，转小写，用来匹配屏蔽词。 */
    private static String squeeze(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isLetterOrDigit(cp)) {
                b.appendCodePoint(Character.toLowerCase(cp));
            }
        }
        return b.toString();
    }
}
