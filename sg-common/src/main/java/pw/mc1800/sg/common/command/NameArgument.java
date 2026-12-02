package pw.mc1800.sg.common.command;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import io.papermc.paper.command.brigadier.MessageComponentSerializer;
import io.papermc.paper.command.brigadier.argument.CustomArgumentType;
import net.kyori.adventure.text.Component;

import java.util.Collection;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * 读到下一个空格为止的一个词。和 Brigadier 自带的 word() 不同，它接受中文（离线服可能有中文 ID、公会名是中文）。
 */
public final class NameArgument implements CustomArgumentType<String, String> {

    private static final SimpleCommandExceptionType EMPTY = new SimpleCommandExceptionType(
            MessageComponentSerializer.message().serialize(Component.text("缺少参数")));

    private final Supplier<Collection<String>> suggestions;

    private NameArgument(Supplier<Collection<String>> suggestions) {
        this.suggestions = suggestions;
    }

    /** @param suggestions 补全候选，可为 null */
    public static NameArgument name(Supplier<Collection<String>> suggestions) {
        return new NameArgument(suggestions);
    }

    public static NameArgument onlinePlayer() {
        return new NameArgument(() -> org.bukkit.Bukkit.getOnlinePlayers().stream().map(org.bukkit.entity.Player::getName).toList());
    }

    @Override
    public String parse(StringReader reader) throws CommandSyntaxException {
        int start = reader.getCursor();
        while (reader.canRead() && reader.peek() != ' ') {
            reader.skip();
        }
        String s = reader.getString().substring(start, reader.getCursor());
        if (s.isEmpty()) {
            throw EMPTY.createWithContext(reader);
        }
        return s;
    }

    @Override
    public ArgumentType<String> getNativeType() {
        return StringArgumentType.word();
    }

    @Override
    public <S> CompletableFuture<Suggestions> listSuggestions(CommandContext<S> context, SuggestionsBuilder builder) {
        if (suggestions != null) {
            String remaining = builder.getRemainingLowerCase();
            for (String s : suggestions.get()) {
                if (s.toLowerCase(Locale.ROOT).startsWith(remaining)) {
                    builder.suggest(s);
                }
            }
        }
        return builder.buildFuture();
    }
}
