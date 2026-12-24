package pw.mc1800.sg.yewai;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/** 按占比分整数个东西。 */
final class Shares {

    private Shares() {
    }

    /** 整数部分直接给，零头按各人的零头大小抽签；分出去的总数正好是 n，一个都没分到的人不在结果里。 */
    static <K> Map<K, Integer> split(int n, Map<K, Double> weight, Random rnd) {
        double total = weight.values().stream().mapToDouble(Double::doubleValue).sum();
        Map<K, Integer> out = new HashMap<>();
        Map<K, Double> frac = new HashMap<>();
        int left = n;
        for (var en : weight.entrySet()) {
            double want = n * en.getValue() / total;
            int whole = (int) Math.floor(want);
            left -= whole;
            if (whole > 0) {
                out.put(en.getKey(), whole);
            }
            frac.put(en.getKey(), want - whole);
        }
        while (left > 0) {
            double r = rnd.nextDouble() * frac.values().stream().mapToDouble(Double::doubleValue).sum();
            K pick = null;
            for (var en : frac.entrySet()) {
                pick = en.getKey();
                r -= en.getValue();
                if (r < 0) {
                    break;
                }
            }
            out.merge(pick, 1, Integer::sum);
            if (frac.size() > 1) {
                frac.remove(pick);
            }
            left--;
        }
        return out;
    }
}
