package pw.mc1800.sg.common.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.function.Predicate;

/** Brigadier 命令的小工具。 */
public final class Cmd {

    public static final int OK = Command.SINGLE_SUCCESS;

    private Cmd() {
    }

    public static CommandSender sender(CommandContext<CommandSourceStack> ctx) {
        return ctx.getSource().getSender();
    }

    /** 执行者是玩家时返回玩家，否则返回 null。 */
    public static Player player(CommandContext<CommandSourceStack> ctx) {
        return ctx.getSource().getExecutor() instanceof Player p ? p
                : ctx.getSource().getSender() instanceof Player p2 ? p2 : null;
    }

    public static Predicate<CommandSourceStack> perm(String permission) {
        return src -> src.getSender().hasPermission(permission);
    }

    public static Predicate<CommandSourceStack> playerWithPerm(String permission) {
        return src -> src.getSender() instanceof Player && src.getSender().hasPermission(permission);
    }
}
