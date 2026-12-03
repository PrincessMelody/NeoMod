package neo.studio;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.context.CommandContextBuilder;
import com.mojang.brigadier.context.SuggestionContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.tree.CommandNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/**
 * コマンドの検査。接続中のサーバーが送ってきたコマンドの木 (ClientPacketListener#getCommands) で、チャット欄と同じ手順で構文を解析する。
 * したがって、サーバーの版・入っているデータパック・自分の権限で使えるコマンドだけが「正しい」と判定される。
 */
final class CommandCheck {
    enum State { OK, INCOMPLETE, ERROR, EMPTY, OFFLINE }

    record Result(State state, String message, List<String> usage) {
        boolean ok() {
            return state == State.OK;
        }
    }

    private CommandCheck() {}

    private static ClientPacketListener connection() {
        return Studio.mc().getConnection();
    }

    static ParseResults<ClientSuggestionProvider> parse(String command) {
        ClientPacketListener c = connection();
        if (c == null) {
            return null;
        }
        return c.getCommands().parse(new StringReader(command), c.getSuggestionsProvider());
    }

    static Result check(String command) {
        String s = Studio.stripSlash(command);
        if (s.isEmpty()) {
            return new Result(State.EMPTY, "", List.of());
        }
        ClientPacketListener c = connection();
        if (c == null) {
            return new Result(State.OFFLINE, Component.translatable("neo.studio.check.offline").getString(), List.of());
        }
        ParseResults<ClientSuggestionProvider> parse;
        try {
            parse = parse(s);
        } catch (RuntimeException e) {
            return new Result(State.ERROR, String.valueOf(e.getMessage()), List.of());
        }
        List<String> usage = usage(c.getCommands(), parse, s.length());
        CommandSyntaxException ex = Commands.getParseException(parse);
        if (ex != null) {
            return new Result(State.ERROR, ex.getMessage(), usage);
        }
        if (parse.getReader().canRead()) {
            if (!parse.getExceptions().isEmpty()) {
                Map.Entry<CommandNode<ClientSuggestionProvider>, CommandSyntaxException> first = parse.getExceptions().entrySet().iterator().next();
                return new Result(State.ERROR, first.getValue().getMessage(), usage);
            }
            int at = parse.getReader().getCursor();
            return new Result(State.ERROR, Component.translatable("neo.studio.check.trailing", at, excerpt(s, at)).getString(), usage);
        }
        if (parse.getContext().getCommand() == null) {
            return new Result(State.INCOMPLETE, Component.translatable("neo.studio.check.incomplete").getString(), usage);
        }
        return new Result(State.OK, Component.translatable("neo.studio.check.ok").getString(), usage);
    }

    private static String excerpt(String s, int at) {
        int from = Math.max(0, at - 10);
        return (from > 0 ? "..." : "") + s.substring(from, Math.min(s.length(), at)) + "<--";
    }

    /** 入力の最後の位置で、次に書ける引数の形 (チャット欄の下に出る使い方と同じ)。 */
    private static List<String> usage(CommandDispatcher<ClientSuggestionProvider> dispatcher, ParseResults<ClientSuggestionProvider> parse, int cursor) {
        List<String> out = new ArrayList<>();
        try {
            CommandContextBuilder<ClientSuggestionProvider> ctx = parse.getContext().getLastChild();
            SuggestionContext<ClientSuggestionProvider> sc = ctx.findSuggestionContext(cursor);
            Map<CommandNode<ClientSuggestionProvider>, String> map = dispatcher.getSmartUsage(sc.parent, parse.getContext().getSource());
            for (String u : map.values()) {
                out.add(u);
                if (out.size() >= 8) {
                    break;
                }
            }
        } catch (RuntimeException ignored) {
            // 位置が節の外 (入力の途中) のときは使い方を出さない
        }
        return out;
    }

    static CompletableFuture<Suggestions> suggest(String command) {
        ClientPacketListener c = connection();
        if (c == null) {
            return Suggestions.empty();
        }
        ParseResults<ClientSuggestionProvider> parse = parse(command);
        return c.getCommands().getCompletionSuggestions(parse, command.length());
    }
}
