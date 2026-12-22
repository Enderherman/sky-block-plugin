package pw.mc1800.sg.abyss;

import org.bukkit.Material;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** 给一个玩家的一次选择：祝福、遗物、宝箱、商店、营地、奇遇、下一层往哪走都用它。 */
final class Choice {

    /** act 返回 true = 选完了，false = 界面留着（商店买东西、钱不够）。 */
    static final class Option {
        final Material icon;
        final int amount;
        final String name;
        final List<String> lore;
        final boolean glow;
        BooleanSupplier act;

        Option(Material icon, int amount, String name, List<String> lore, boolean glow, BooleanSupplier act) {
            this.icon = icon;
            this.amount = amount;
            this.name = name;
            this.lore = lore;
            this.glow = glow;
            this.act = act;
        }
    }

    final String title;
    final List<Option> options = new ArrayList<>();
    /** 到时间没选时替他选哪个，-1 = 随机。 */
    int fallback = -1;
    /** 不为空就能重抽。 */
    Supplier<Choice> reroll;

    Choice(String title) {
        this.title = title;
    }

    Choice add(Material icon, int amount, String name, List<String> lore, boolean glow, BooleanSupplier act) {
        options.add(new Option(icon, amount, name, lore, glow, act));
        return this;
    }
}
