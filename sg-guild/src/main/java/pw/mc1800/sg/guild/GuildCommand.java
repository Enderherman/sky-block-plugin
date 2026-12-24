package pw.mc1800.sg.guild;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.entity.Player;
import pw.mc1800.sg.common.command.Cmd;
import pw.mc1800.sg.common.command.NameArgument;
import pw.mc1800.sg.common.lang.Messages;

import java.util.List;
import java.util.function.Consumer;

/** /guild（别名 /g、/公会）指令树。第一版只有指令，没有 GUI。 */
final class GuildCommand {

    private final GuildPlugin plugin;

    GuildCommand(GuildPlugin plugin) {
        this.plugin = plugin;
    }

    private GuildService svc() {
        return plugin.service();
    }

    /** 只有玩家能执行的子指令。 */
    private int asPlayer(CommandContext<CommandSourceStack> ctx, Consumer<Player> action) {
        Player p = Cmd.player(ctx);
        if (p == null) {
            plugin.messages().send(Cmd.sender(ctx), "player-only");
            return 0;
        }
        action.accept(p);
        return Cmd.OK;
    }

    private static String str(CommandContext<CommandSourceStack> ctx, String name) {
        return ctx.getArgument(name, String.class);
    }

    private NameArgument guildName() {
        return NameArgument.name(() -> plugin.manager().guildNames());
    }

    LiteralCommandNode<CommandSourceStack> build() {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("guild")
                .requires(Cmd.perm("sg.guild.use"))
                .executes(ctx -> {
                    Player p = Cmd.player(ctx);
                    if (p != null && plugin.manager().member(p.getUniqueId()) != null) {
                        svc().info(p, null);
                    } else {
                        help(ctx);
                    }
                    return Cmd.OK;
                });

        root.then(Commands.literal("help").executes(ctx -> {
            help(ctx);
            return Cmd.OK;
        }));
        root.then(Commands.literal("create").requires(Cmd.perm("sg.guild.create"))
                .then(Commands.argument("name", NameArgument.name(null))
                        .executes(ctx -> asPlayer(ctx, p -> svc().create(p, str(ctx, "name"))))));
        root.then(Commands.literal("rename")
                .then(Commands.argument("name", NameArgument.name(null))
                        .executes(ctx -> asPlayer(ctx, p -> svc().rename(p, str(ctx, "name"))))));
        root.then(Commands.literal("disband").executes(ctx -> asPlayer(ctx, svc()::disband)));
        root.then(Commands.literal("confirm").executes(ctx -> asPlayer(ctx, svc()::confirm)));
        root.then(Commands.literal("invite")
                .then(Commands.argument("player", NameArgument.onlinePlayer())
                        .executes(ctx -> asPlayer(ctx, p -> svc().invite(p, str(ctx, "player"))))));
        root.then(Commands.literal("accept").executes(ctx -> asPlayer(ctx, svc()::accept)));
        root.then(Commands.literal("deny").executes(ctx -> asPlayer(ctx, svc()::deny)));
        root.then(Commands.literal("leave").executes(ctx -> asPlayer(ctx, svc()::leave)));
        root.then(Commands.literal("kick")
                .then(Commands.argument("player", memberSuggestions())
                        .executes(ctx -> asPlayer(ctx, p -> svc().kick(p, str(ctx, "player"))))));
        root.then(Commands.literal("role")
                .then(Commands.argument("player", memberSuggestions())
                        .then(Commands.argument("role", NameArgument.name(() -> List.of("副会长", "精英", "成员")))
                                .executes(ctx -> asPlayer(ctx, p -> svc().setRole(p, str(ctx, "player"), str(ctx, "role")))))));
        root.then(Commands.literal("transfer")
                .then(Commands.argument("player", memberSuggestions())
                        .executes(ctx -> asPlayer(ctx, p -> svc().transfer(p, str(ctx, "player"))))));
        root.then(Commands.literal("donate")
                .then(Commands.argument("amount", DoubleArgumentType.doubleArg(0.01))
                        .executes(ctx -> asPlayer(ctx, p -> svc().donate(p, DoubleArgumentType.getDouble(ctx, "amount"))))));
        root.then(Commands.literal("upgrade").executes(ctx -> asPlayer(ctx, svc()::upgrade)));
        root.then(Commands.literal("signin").executes(ctx -> asPlayer(ctx, svc()::signin)));
        root.then(Commands.literal("land")
                .executes(ctx -> asPlayer(ctx, svc()::landInfo))
                .then(Commands.literal("info").executes(ctx -> asPlayer(ctx, svc()::landInfo)))
                .then(Commands.literal("buy").executes(ctx -> asPlayer(ctx, svc()::landBuy))));
        root.then(Commands.literal("home").executes(ctx -> asPlayer(ctx, svc()::home)));
        root.then(Commands.literal("sethome").executes(ctx -> asPlayer(ctx, svc()::setHome)));
        root.then(Commands.literal("warp").executes(ctx -> asPlayer(ctx, svc()::toggleWarp)));
        root.then(Commands.literal("visit")
                .then(Commands.argument("guild", guildName())
                        .executes(ctx -> asPlayer(ctx, p -> svc().visit(p, str(ctx, "guild"))))));
        root.then(Commands.literal("c")
                .executes(ctx -> asPlayer(ctx, svc()::toggleChat))
                .then(Commands.argument("message", StringArgumentType.greedyString())
                        .executes(ctx -> asPlayer(ctx, p -> svc().chat(p, StringArgumentType.getString(ctx, "message"))))));
        root.then(Commands.literal("info")
                .executes(ctx -> {
                    svc().info(Cmd.sender(ctx), null);
                    return Cmd.OK;
                })
                .then(Commands.argument("guild", guildName())
                        .executes(ctx -> {
                            svc().info(Cmd.sender(ctx), str(ctx, "guild"));
                            return Cmd.OK;
                        })));
        root.then(Commands.literal("list")
                .executes(ctx -> {
                    svc().list(Cmd.sender(ctx), 1);
                    return Cmd.OK;
                })
                .then(Commands.argument("page", IntegerArgumentType.integer(1))
                        .executes(ctx -> {
                            svc().list(Cmd.sender(ctx), IntegerArgumentType.getInteger(ctx, "page"));
                            return Cmd.OK;
                        })));
        root.then(Commands.literal("top")
                .executes(ctx -> {
                    // 玩家不带参数：打开排行界面（可点击传送）；控制台照旧打印
                    if (Cmd.player(ctx) instanceof Player p) {
                        plugin.topGui().open(p);
                    } else {
                        svc().top(Cmd.sender(ctx), "funds");
                    }
                    return Cmd.OK;
                })
                .then(Commands.argument("type", NameArgument.name(() -> List.of("funds", "members", "land")))
                        .executes(ctx -> {
                            svc().top(Cmd.sender(ctx), str(ctx, "type"));
                            return Cmd.OK;
                        })));
        root.then(Commands.literal("notice")
                .then(Commands.argument("text", StringArgumentType.greedyString())
                        .executes(ctx -> asPlayer(ctx, p -> svc().notice(p, StringArgumentType.getString(ctx, "text"))))));
        root.then(Commands.literal("ff").executes(ctx -> asPlayer(ctx, svc()::toggleFriendlyFire)));
        root.then(Commands.literal("build").executes(ctx -> asPlayer(ctx, svc()::toggleMemberBuild)));
        for (String s : List.of("perks", "zengyi")) {
            root.then(Commands.literal(s).executes(ctx -> asPlayer(ctx, plugin.infoGui()::openPerks)));
        }
        for (String s : List.of("weekly", "zhou")) {
            root.then(Commands.literal(s).executes(ctx -> asPlayer(ctx, plugin.infoGui()::openWeekly)));
        }
        for (String s : List.of("banquet", "yan")) {
            root.then(Commands.literal(s).executes(ctx -> asPlayer(ctx, svc()::banquet)));
        }
        root.then(admin());
        return root.build();
    }

    /** sgguild activity 玩家 类型 数量：别的插件用控制台报公会周目标进度。 */
    LiteralCommandNode<CommandSourceStack> buildConsole() {
        return Commands.literal("sgguild").requires(Cmd.perm("sg.guild.admin"))
                .then(Commands.literal("activity")
                        .then(Commands.argument("player", NameArgument.onlinePlayer())
                                .then(Commands.argument("type", NameArgument.name(() -> plugin.weeklyConfig().goals().keySet()))
                                        .then(Commands.argument("count", IntegerArgumentType.integer(1))
                                                .executes(ctx -> {
                                                    plugin.weekly().activity(Cmd.sender(ctx), str(ctx, "player"), str(ctx, "type"),
                                                            IntegerArgumentType.getInteger(ctx, "count"));
                                                    return Cmd.OK;
                                                })))))
                .build();
    }

    /** 补全：自己公会的成员名。 */
    private NameArgument memberSuggestions() {
        return NameArgument.name(() -> {
            // 补全时拿不到执行者，这里列出所有在线玩家里有公会的人
            return plugin.getServer().getOnlinePlayers().stream()
                    .filter(p -> plugin.manager().member(p.getUniqueId()) != null)
                    .map(Player::getName).toList();
        });
    }

    private LiteralArgumentBuilder<CommandSourceStack> admin() {
        return Commands.literal("admin")
                .requires(Cmd.perm("sg.guild.admin"))
                .then(Commands.literal("disband")
                        .then(Commands.argument("guild", guildName())
                                .executes(ctx -> {
                                    svc().adminDisband(Cmd.sender(ctx), str(ctx, "guild"));
                                    return Cmd.OK;
                                })))
                .then(Commands.literal("funds")
                        .then(Commands.argument("guild", guildName())
                                .then(Commands.literal("set")
                                        .then(Commands.argument("amount", DoubleArgumentType.doubleArg(0))
                                                .executes(ctx -> {
                                                    svc().adminFunds(Cmd.sender(ctx), str(ctx, "guild"), true,
                                                            DoubleArgumentType.getDouble(ctx, "amount"));
                                                    return Cmd.OK;
                                                })))
                                .then(Commands.literal("add")
                                        .then(Commands.argument("amount", DoubleArgumentType.doubleArg())
                                                .executes(ctx -> {
                                                    svc().adminFunds(Cmd.sender(ctx), str(ctx, "guild"), false,
                                                            DoubleArgumentType.getDouble(ctx, "amount"));
                                                    return Cmd.OK;
                                                })))))
                .then(Commands.literal("land")
                        .then(Commands.argument("guild", guildName())
                                .then(Commands.argument("side", IntegerArgumentType.integer(1))
                                        .executes(ctx -> {
                                            svc().adminLand(Cmd.sender(ctx), str(ctx, "guild"),
                                                    IntegerArgumentType.getInteger(ctx, "side"));
                                            return Cmd.OK;
                                        }))))
                .then(Commands.literal("giveland")
                        .then(Commands.argument("guild", guildName())
                                .executes(ctx -> {
                                    svc().adminGiveLand(Cmd.sender(ctx), str(ctx, "guild"));
                                    return Cmd.OK;
                                })))
                .then(Commands.literal("tp")
                        .then(Commands.argument("guild", guildName())
                                .executes(ctx -> asPlayer(ctx, p -> svc().adminTp(p, str(ctx, "guild"))))))
                .then(Commands.literal("reload").executes(ctx -> {
                    try {
                        plugin.reloadAll();
                        plugin.messages().send(Cmd.sender(ctx), "admin.reloaded");
                    } catch (RuntimeException e) {
                        plugin.messages().send(Cmd.sender(ctx), "admin.reload-failed", Messages.text("error", e.getMessage()));
                    }
                    return Cmd.OK;
                }));
    }

    private void help(CommandContext<CommandSourceStack> ctx) {
        for (String line : plugin.messages().raw("help").split("\n")) {
            Cmd.sender(ctx).sendMessage(plugin.messages().miniMessage().deserialize(line));
        }
    }
}
