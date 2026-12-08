package pw.mc1800.sg.rank;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import pw.mc1800.sg.common.command.Cmd;
import pw.mc1800.sg.common.command.NameArgument;
import pw.mc1800.sg.common.lang.Messages;
import pw.mc1800.sg.common.util.Sync;

import java.util.concurrent.CompletableFuture;
import java.util.function.UnaryOperator;

/** /rank 指令树。 */
final class RankCommand {

    private final RankPlugin plugin;

    RankCommand(RankPlugin plugin) {
        this.plugin = plugin;
    }

    LiteralCommandNode<CommandSourceStack> build() {
        return Commands.literal("rank")
                .requires(Cmd.perm("sg.rank.use"))
                .executes(this::self)
                .then(Commands.literal("info")
                        .executes(this::self)
                        .then(Commands.argument("player", NameArgument.onlinePlayer())
                                .executes(ctx -> info(ctx, ctx.getArgument("player", String.class)))))
                .then(Commands.literal("top")
                        .executes(ctx -> top(ctx, 1))
                        .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                .executes(ctx -> top(ctx, IntegerArgumentType.getInteger(ctx, "page")))))
                .then(Commands.literal("admin")
                        .requires(Cmd.perm("sg.rank.admin"))
                        .then(Commands.literal("set")
                                .then(Commands.argument("player", NameArgument.onlinePlayer())
                                        .then(Commands.argument("exp", IntegerArgumentType.integer(0))
                                                .executes(ctx -> {
                                                    int v = IntegerArgumentType.getInteger(ctx, "exp");
                                                    return modify(ctx, old -> v);
                                                }))))
                        .then(Commands.literal("add")
                                .then(Commands.argument("player", NameArgument.onlinePlayer())
                                        .then(Commands.argument("exp", IntegerArgumentType.integer())
                                                .executes(ctx -> {
                                                    int v = IntegerArgumentType.getInteger(ctx, "exp");
                                                    return modify(ctx, old -> old + v);
                                                }))))
                        .then(Commands.literal("reload").executes(this::reload)))
                .build();
    }

    private int self(CommandContext<CommandSourceStack> ctx) {
        Player p = Cmd.player(ctx);
        if (p == null) {
            plugin.messages().send(Cmd.sender(ctx), "player-only");
            return 0;
        }
        RankData d = plugin.service().cached(p.getUniqueId());
        if (d == null) {
            plugin.messages().send(p, "db-busy");
            return 0;
        }
        show(p, d, true);
        return Cmd.OK;
    }

    private int info(CommandContext<CommandSourceStack> ctx, String name) {
        CommandSender sender = Cmd.sender(ctx);
        reply(sender, plugin.service().lookup(name), d -> {
            if (d == null) {
                plugin.messages().send(sender, "player-not-found", Messages.text("player", name));
            } else {
                show(sender, d, false);
            }
        });
        return Cmd.OK;
    }

    private void show(CommandSender to, RankData d, boolean self) {
        RankRules rules = plugin.settings().rules();
        RankLevel lv = rules.levelFor(d.exp());
        RankLevel next = rules.next(lv);
        Messages m = plugin.messages();
        m.send(to, self ? "info.self-header" : "info.other-header", Messages.text("player", d.name()));
        m.send(to, "info.rank", Messages.text("rank", lv.name()), Messages.parsed("rank_prefix", lv.prefix()),
                Messages.text("level", lv.id()));
        m.send(to, "info.exp", Messages.text("exp", d.exp()));
        if (next == null) {
            m.send(to, "info.max");
        } else {
            m.send(to, "info.next", Messages.text("next", next.name()), Messages.text("need", next.exp() - d.exp()));
        }
        m.send(to, "info.kd", Messages.text("kills", d.kills()), Messages.text("deaths", d.deaths()));
    }

    private int top(CommandContext<CommandSourceStack> ctx, int page) {
        CommandSender sender = Cmd.sender(ctx);
        int size = plugin.settings().topPageSize();
        reply(sender, plugin.service().top(page), list -> {
            Messages m = plugin.messages();
            m.send(sender, "top.header", Messages.text("page", page));
            if (list.isEmpty()) {
                m.send(sender, "top.empty");
            }
            int i = (page - 1) * size;
            RankRules rules = plugin.settings().rules();
            for (RankRepository.TopEntry e : list) {
                RankLevel lv = rules.levelFor(e.exp());
                m.send(sender, "top.line", Messages.text("pos", ++i), Messages.text("player", e.name()),
                        Messages.text("rank", lv.name()), Messages.parsed("rank_prefix", lv.prefix()),
                        Messages.text("exp", e.exp()));
            }
        });
        return Cmd.OK;
    }

    private int modify(CommandContext<CommandSourceStack> ctx, UnaryOperator<Integer> change) {
        CommandSender sender = Cmd.sender(ctx);
        String name = ctx.getArgument("player", String.class);
        reply(sender, plugin.service().modifyExp(name, change), d -> {
            if (d == null) {
                plugin.messages().send(sender, "player-not-found", Messages.text("player", name));
            } else {
                plugin.service().clearTopCache();
                plugin.messages().send(sender, "admin.done", Messages.text("player", d.name()),
                        Messages.text("exp", d.exp()), Messages.text("rank", plugin.settings().rules().levelFor(d.exp()).name()));
            }
        });
        return Cmd.OK;
    }

    private int reload(CommandContext<CommandSourceStack> ctx) {
        CommandSender sender = Cmd.sender(ctx);
        try {
            plugin.reloadAll();
            plugin.messages().send(sender, "admin.reloaded");
        } catch (RuntimeException e) {
            plugin.messages().send(sender, "admin.reload-failed", Messages.text("error", e.getMessage()));
            plugin.getLogger().warning("重载失败：" + e);
        }
        return Cmd.OK;
    }

    /** 异步结果回主线程处理；数据库出错时提示「数据繁忙」。 */
    private <T> void reply(CommandSender sender, CompletableFuture<T> future, java.util.function.Consumer<T> then) {
        future.thenAcceptAsync(then, Sync.main(plugin)).exceptionally(t -> {
            plugin.database().logError("指令", t);
            plugin.messages().send(sender, "db-busy");
            return null;
        });
    }
}
