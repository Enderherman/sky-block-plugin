package pw.mc1800.sg.board;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.SingleOptionDialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.DyeColor;
import org.bukkit.entity.Player;

/** 改字对话框（Paper 的 Dialog 接口，@Experimental；出问题时玩家可以用 /ggl wenzi 行号 文字）。 */
final class EditDialog {

    private static final Map<DyeColor, String> NAMES = Map.of(
            DyeColor.BLACK, "黑", DyeColor.WHITE, "白", DyeColor.RED, "红", DyeColor.ORANGE, "橙",
            DyeColor.YELLOW, "黄", DyeColor.LIME, "绿", DyeColor.LIGHT_BLUE, "浅蓝", DyeColor.PURPLE, "紫",
            DyeColor.BLUE, "蓝");

    private EditDialog() {}

    static void open(BoardPlugin plugin, Player p, Slot s) {
        try {
            p.showDialog(build(plugin, s));
        } catch (Throwable t) {
            plugin.getLogger().warning("改字对话框打不开：" + t);
            plugin.msg(p, "<yellow>你的客户端打不开改字框，用指令改：<white>/ggl wenzi 行号 文字</white>（例如 /ggl wenzi 2 经验修补500一本！）");
        }
    }

    private static Dialog build(BoardPlugin plugin, Slot s) {
        Settings c = plugin.settings();
        int maxChars = Math.max(1, c.maxLineWidth() / Math.max(1, c.cjkWidth()));
        List<DialogInput> inputs = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            inputs.add(DialogInput.text("line" + (i + 1), Component.text("第 " + (i + 1) + " 行"))
                    .initial(s.line(i)).maxLength(40).width(220).build());
        }
        List<SingleOptionDialogInput.OptionEntry> opts = new ArrayList<>();
        for (DyeColor d : c.colors()) {
            opts.add(SingleOptionDialogInput.OptionEntry.create(d.name(),
                    Component.text(NAMES.getOrDefault(d, d.name())), d == s.color()));
        }
        inputs.add(DialogInput.singleOption("color", Component.text("字的颜色"), opts).build());
        if (c.allowGlow()) {
            inputs.add(DialogInput.bool("glow", Component.text("发光字")).initial(s.glow()).build());
        }
        int no = s.no();
        ActionButton ok = ActionButton.builder(Component.text("确定", NamedTextColor.GREEN))
                .action(DialogAction.customClick((view, audience) -> {
                    if (!(audience instanceof Player pl)) {
                        return;
                    }
                    String[] lines = new String[4];
                    for (int i = 0; i < 4; i++) {
                        String t = view.getText("line" + (i + 1));
                        lines[i] = t == null ? "" : t;
                    }
                    DyeColor color = null;
                    String col = view.getText("color");
                    if (col != null) {
                        try {
                            color = DyeColor.valueOf(col);
                        } catch (IllegalArgumentException ignored) {
                            // 不认识的颜色就不改
                        }
                    }
                    Boolean glow = c.allowGlow() ? view.getBoolean("glow") : null;
                    DyeColor fc = color;
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        Slot mine = plugin.slotOf(pl.getUniqueId());
                        if (mine == null || mine.no() != no) {
                            return;
                        }
                        plugin.applyText(pl, lines, fc, glow);
                    });
                }, ClickCallback.Options.builder().uses(1).lifetime(java.time.Duration.ofMinutes(10)).build()))
                .build();
        ActionButton cancel = ActionButton.builder(Component.text("取消")).build();
        return Dialog.create(b -> b.empty()
                .base(DialogBase.builder(Component.text("改告示牌 " + BoardPlugin.two(no) + " 号"))
                        .canCloseWithEscape(true)
                        .body(List.of(io.papermc.paper.registry.data.dialog.body.DialogBody.plainMessage(
                                Component.text("每行最多大约 " + maxChars + " 个汉字。只能写纯文字，不能写网址、QQ 号。"))))
                        .inputs(inputs)
                        .build())
                .type(DialogType.confirmation(ok, cancel)));
    }
}
