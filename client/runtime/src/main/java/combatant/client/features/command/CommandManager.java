/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContextBuilder;
import com.mojang.brigadier.context.StringRange;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import combatant.client.runtime.discovery.CombatantIndex;
import combatant.client.runtime.error.FailureBoundary;
import combatant.client.util.logging.DebugLog;
import net.minecraft.client.Minecraft;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

public enum CommandManager {
    ;
    private static final List<RegisteredCommand> COMMANDS = new CopyOnWriteArrayList<>();
    private static final CommandDispatcher<CommandContext> BRIGADIER = new CommandDispatcher<>();
    private static volatile boolean initialized;

    record Token(String value, int start, int end, boolean quoted) {
    }

    private record RegisteredCommand(ClientCommand command,
                                     CommandMetadata metadata,
                                     LiteralCommandNode<CommandContext> root,
                                     String usage) {
    }

    private record SuggestionMatch(CommandNode<CommandContext> node,
                                   ArgumentCommandNode<CommandContext, ?> greedyChild) {
    }

    private static final class ParseState {
        private final Minecraft mc;
        private final String raw;
        private final String name;
        private final List<String> rawArgs;
        private final Map<String, Object> arguments = new LinkedHashMap<>();

        private ParseState(Minecraft mc, String raw, String name, List<String> rawArgs) {
            this.mc = mc;
            this.raw = raw;
            this.name = name;
            this.rawArgs = rawArgs;
        }

        private CommandContext source() {
            return new CommandContext(mc, raw, name, rawArgs, arguments);
        }
    }

    public static synchronized void init() {
        if (initialized) return;
        initialized = true;
        discover("combatant.client.features.command.impl");
    }

    public static List<ClientCommand> getCommands() {
        if (!initialized) init();
        return List.copyOf(COMMANDS.stream().map(RegisteredCommand::command).toList());
    }

    public static synchronized void register(ClientCommand cmd) {
        if (cmd == null) return;
        CommandMetadata metadata = cmd.metadata();
        if (findRegistered(metadata.id()) != null) {
            throw new IllegalArgumentException("Duplicate client command: @" + metadata.id());
        }
        for (String alias : metadata.aliases()) {
            if (findRegistered(alias) != null) {
                throw new IllegalArgumentException("Duplicate client command alias: @" + alias);
            }
        }
        LiteralArgumentBuilder<CommandContext> rootBuilder = LiteralArgumentBuilder.literal(metadata.id());
        LiteralArgumentBuilder<CommandContext> declared = cmd.declaration(rootBuilder);
        if (declared == null) {
            throw new IllegalArgumentException("Command declaration returned null: @" + metadata.id());
        }
        LiteralCommandNode<CommandContext> root = declared.build();
        if (!root.getLiteral().equalsIgnoreCase(metadata.id())) {
            throw new IllegalArgumentException("Command declaration root '" + root.getLiteral()
                    + "' does not match metadata id '" + metadata.id() + "'");
        }
        COMMANDS.add(new RegisteredCommand(cmd, metadata, root, buildUsage(root)));
    }

    static synchronized boolean unregisterForTest(ClientCommand cmd) {
        if (cmd == null) return false;
        return COMMANDS.removeIf(entry -> entry.command() == cmd);
    }

    public static boolean handle(String raw) {
        if (raw == null) return false;
        int start = firstNonWhitespace(raw);
        if (start < 0 || raw.charAt(start) != '@') return false;
        if (!initialized) init();

        List<Token> tokens = tokenize(raw, start + 1, raw.length());
        if (tokens.isEmpty()) return false;
        String name = tokens.getFirst().value().toLowerCase(Locale.ROOT);

        RegisteredCommand registration = findRegistered(name);
        if (registration == null) {
            CommandOutput.error("Unknown client command: @" + name + ". Use @help.");
            return true;
        }
        try {
            if (!registration.command().isAvailable()) {
                return true;
            }
            List<String> rawArgs = new ArrayList<>(Math.max(0, tokens.size() - 1));
            for (int i = 1; i < tokens.size(); i++) {
                rawArgs.add(tokens.get(i).value());
            }
            ParseState state = new ParseState(Minecraft.getInstance(), raw, name, List.copyOf(rawArgs));
            CommandNode<CommandContext> node = match(registration.root(), tokens, 1, state, registration.usage());
            Command<CommandContext> executor = node.getCommand();
            if (executor == null) throw usageSyntax(registration.usage());
            executor.run(brigadierContext(registration.root(), state.source()));
        } catch (CommandSyntaxException syntax) {
            reportSyntax(syntax);
        } catch (RuntimeException ex) {
            FailureBoundary.requireRecoverable(ex);
            DebugLog.error("Client command @%s failed", ex, name);
            CommandOutput.error("Command @" + name + " failed: " + ex.getMessage());
        }
        return true;
    }

    public static List<Suggestion> suggest(String input, int cursor) {
        if (input == null) return List.of();
        int start = firstNonWhitespace(input);
        if (start < 0 || input.charAt(start) != '@') return List.of();
        if (!initialized) init();

        int cursorClamped = Math.max(start + 1, Math.min(cursor, input.length()));
        List<Token> tokens = tokenize(input, start + 1, cursorClamped);
        boolean trailingWhitespace = tokens.isEmpty() || tokens.getLast().end() < cursorClamped;

        int argIndex = trailingWhitespace ? tokens.size() : tokens.size() - 1;
        String token;
        StringRange range;
        if (trailingWhitespace) {
            token = "";
            range = StringRange.between(cursorClamped, cursorClamped);
        } else {
            Token last = tokens.getLast();
            token = last.value();
            range = StringRange.between(last.start(), cursorClamped);
        }

        List<String> suggestions;
        if (argIndex == 0) {
            suggestions = suggestCommandNames(token);
        } else {
            String cmdName = tokens.getFirst().value().toLowerCase(Locale.ROOT);
            RegisteredCommand registration = findRegistered(cmdName);
            if (registration == null) return List.of();
            try {
                if (!registration.command().isAvailable()) return List.of();
                List<Token> argumentTokens = tokens.subList(1, tokens.size());
                List<Token> completeTokens = trailingWhitespace
                        ? argumentTokens
                        : argumentTokens.subList(0, Math.max(0, argumentTokens.size() - 1));
                List<String> completeArgs = completeTokens.stream().map(Token::value).toList();
                ParseState state = new ParseState(Minecraft.getInstance(), input, cmdName, completeArgs);
                SuggestionMatch match = matchForSuggestions(registration, completeTokens, state);
                suggestions = collectSuggestions(registration, match, state, token);
            } catch (CommandSyntaxException syntax) {
                return List.of();
            } catch (RuntimeException ex) {
                FailureBoundary.requireRecoverable(ex);
                DebugLog.error("Command suggestions failed for @%s", ex, cmdName);
                return List.of();
            }
        }

        if (suggestions == null || suggestions.isEmpty()) return List.of();
        List<Suggestion> out = new ArrayList<>(suggestions.size());
        for (String value : suggestions) {
            if (value == null || value.isBlank()) continue;
            out.add(new Suggestion(range, value));
        }
        return out;
    }

    public static String usage(ClientCommand command) {
        if (command == null) return "";
        if (!initialized) init();
        for (RegisteredCommand registration : COMMANDS) {
            if (registration.command() == command) return registration.usage();
        }
        return "@" + command.metadata().id();
    }

    private static CommandNode<CommandContext> match(CommandNode<CommandContext> node,
                                                      List<Token> tokens,
                                                      int index,
                                                      ParseState state,
                                                      String usage) throws CommandSyntaxException {
        if (index >= tokens.size()) return node;
        Token token = tokens.get(index);
        for (CommandNode<CommandContext> child : node.getChildren()) {
            if (child instanceof LiteralCommandNode<?> literal
                    && literal.getLiteral().equalsIgnoreCase(token.value())) {
                return match(child, tokens, index + 1, state, usage);
            }
        }
        for (CommandNode<CommandContext> child : node.getChildren()) {
            if (!(child instanceof ArgumentCommandNode<CommandContext, ?> argument)) continue;
            boolean greedy = CommandArguments.isGreedy(argument.getType());
            String input = greedy ? joinTokens(tokens, index) : token.value();
            Object value = parseArgument(argument.getType(), input);
            state.arguments.put(argument.getName(), value);
            return match(child, tokens, greedy ? tokens.size() : index + 1, state, usage);
        }
        throw usageSyntax(usage);
    }

    private static SuggestionMatch matchForSuggestions(RegisteredCommand registration,
                                                       List<Token> completeTokens,
                                                       ParseState state) throws CommandSyntaxException {
        CommandNode<CommandContext> node = registration.root();
        int index = 0;
        while (index < completeTokens.size()) {
            Token token = completeTokens.get(index);
            CommandNode<CommandContext> literalMatch = null;
            for (CommandNode<CommandContext> child : node.getChildren()) {
                if (child instanceof LiteralCommandNode<?> literal
                        && literal.getLiteral().equalsIgnoreCase(token.value())) {
                    literalMatch = child;
                    break;
                }
            }
            if (literalMatch != null) {
                node = literalMatch;
                index++;
                continue;
            }
            ArgumentCommandNode<CommandContext, ?> greedy = null;
            ArgumentCommandNode<CommandContext, ?> normal = null;
            for (CommandNode<CommandContext> child : node.getChildren()) {
                if (!(child instanceof ArgumentCommandNode<CommandContext, ?> argument)) continue;
                if (CommandArguments.isGreedy(argument.getType())) {
                    greedy = argument;
                    break;
                }
                if (normal == null) normal = argument;
            }
            if (greedy != null) return new SuggestionMatch(node, greedy);
            if (normal == null) throw usageSyntax(registration.usage());
            Object value = parseArgument(normal.getType(), token.value());
            state.arguments.put(normal.getName(), value);
            node = normal;
            index++;
        }
        return new SuggestionMatch(node, null);
    }

    private static List<String> collectSuggestions(RegisteredCommand registration,
                                                   SuggestionMatch match,
                                                   ParseState state,
                                                   String token) throws CommandSyntaxException {
        if (match.greedyChild() != null) {
            return suggestionsFromArgument(registration, match.greedyChild(), state.source(), token);
        }
        List<String> out = new ArrayList<>();
        for (CommandNode<CommandContext> child : match.node().getChildren()) {
            if (child instanceof LiteralCommandNode<?> literal
                    && matchesPrefix(token, literal.getLiteral())) {
                out.add(literal.getLiteral());
            }
        }
        for (CommandNode<CommandContext> child : match.node().getChildren()) {
            if (!(child instanceof ArgumentCommandNode<CommandContext, ?> argument)) continue;
            out.addAll(suggestionsFromArgument(registration, argument, state.source(), token));
        }
        return out;
    }

    private static List<String> suggestionsFromArgument(RegisteredCommand registration,
                                                        ArgumentCommandNode<CommandContext, ?> argument,
                                                        CommandContext source,
                                                        String token) throws CommandSyntaxException {
        SuggestionProvider<CommandContext> provider = argument.getCustomSuggestions();
        if (provider == null) return List.of();
        SuggestionsBuilder builder = new SuggestionsBuilder(token, 0);
        Suggestions suggestions = provider.getSuggestions(brigadierContext(registration.root(), source), builder).join();
        if (suggestions == null || suggestions.isEmpty()) return List.of();
        List<String> out = new ArrayList<>(suggestions.getList().size());
        for (Suggestion suggestion : suggestions.getList()) {
            if (suggestion != null && suggestion.getText() != null) out.add(suggestion.getText());
        }
        return out;
    }

    private static boolean matchesPrefix(String token, String value) {
        if (value == null) return false;
        String lower = token == null ? "" : token.toLowerCase(Locale.ROOT);
        return lower.isEmpty() || value.toLowerCase(Locale.ROOT).startsWith(lower);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Object parseArgument(ArgumentType type, String input) throws CommandSyntaxException {
        StringReader reader = new StringReader(input);
        Object value = type.parse(reader);
        if (reader.canRead()) throw CommandArguments.error("Invalid argument: " + input);
        return value;
    }

    private static String joinTokens(List<Token> tokens, int start) {
        StringBuilder builder = new StringBuilder();
        for (int i = start; i < tokens.size(); i++) {
            String part = tokens.get(i).value();
            if (part == null || part.isBlank()) continue;
            if (!builder.isEmpty()) builder.append(' ');
            builder.append(part.trim());
        }
        return builder.toString();
    }

    private static com.mojang.brigadier.context.CommandContext<CommandContext> brigadierContext(
            LiteralCommandNode<CommandContext> root, CommandContext source) {
        return new CommandContextBuilder<>(BRIGADIER, source, root, 0).build(source.raw());
    }

    private static CommandSyntaxException usageSyntax(String usage) {
        return CommandArguments.error("Usage: " + usage);
    }

    private static void reportSyntax(CommandSyntaxException syntax) {
        String message = syntax.getRawMessage() != null && syntax.getRawMessage().getString() != null
                ? syntax.getRawMessage().getString()
                : syntax.getMessage();
        if (message == null || message.isBlank()) message = "Invalid command usage.";
        if (message.startsWith("Usage:")) CommandOutput.warning(message);
        else CommandOutput.error(message);
    }

    private static String buildUsage(LiteralCommandNode<CommandContext> root) {
        CommandContext source = new CommandContext(null, "", root.getLiteral(), List.of());
        Map<CommandNode<CommandContext>, String> smart = BRIGADIER.getSmartUsage(root, source);
        List<String> parts = new ArrayList<>();
        if (root.getCommand() != null) parts.add("@" + root.getLiteral());
        for (String value : smart.values()) {
            if (value == null || value.isBlank()) continue;
            parts.add("@" + root.getLiteral() + " " + value);
        }
        if (parts.isEmpty()) parts.add("@" + root.getLiteral());
        return String.join(" | ", parts);
    }

    static List<Token> tokenize(String input, int from, int to) {
        if (input == null || from >= to) return List.of();
        int end = Math.min(to, input.length());
        int i = Math.max(0, from);
        List<Token> tokens = new ArrayList<>();
        while (i < end) {
            while (i < end && Character.isWhitespace(input.charAt(i))) {
                i++;
            }
            if (i >= end) break;
            int tokenStart = i;
            StringBuilder sb = new StringBuilder();
            boolean quoted = false;
            if (input.charAt(i) == '"') {
                quoted = true;
                i++;
                while (i < end) {
                    char c = input.charAt(i);
                    if (c == '\\' && i + 1 < end) {
                        char next = input.charAt(i + 1);
                        if (next == '"' || next == '\\') {
                            sb.append(next);
                            i += 2;
                            continue;
                        }
                    }
                    if (c == '"') {
                        i++;
                        break;
                    }
                    sb.append(c);
                    i++;
                }
            } else {
                while (i < end) {
                    char c = input.charAt(i);
                    if (Character.isWhitespace(c)) break;
                    sb.append(c);
                    i++;
                }
            }
            tokens.add(new Token(sb.toString(), tokenStart, i, quoted));
        }
        return tokens;
    }

    public static ClientCommand find(String name) {
        if (!initialized) init();
        RegisteredCommand registration = findRegistered(name);
        return registration == null ? null : registration.command();
    }

    private static RegisteredCommand findRegistered(String name) {
        if (name == null || name.isBlank()) return null;
        for (RegisteredCommand registration : COMMANDS) {
            CommandMetadata metadata = registration.metadata();
            if (metadata.id().equalsIgnoreCase(name)) return registration;
            for (String alias : metadata.aliases()) {
                if (alias.equalsIgnoreCase(name)) return registration;
            }
        }
        return null;
    }

    private static List<String> suggestCommandNames(String token) {
        String lower = token == null ? "" : token.toLowerCase(Locale.ROOT);
        LinkedHashSet<String> matches = new LinkedHashSet<>();
        for (RegisteredCommand registration : COMMANDS) {
            boolean available;
            try {
                available = registration.command().isAvailable();
            } catch (RuntimeException ex) {
                FailureBoundary.requireRecoverable(ex);
                DebugLog.error("Command availability check failed for %s", ex, registration.metadata().id());
                continue;
            }
            if (!available) continue;
            CommandMetadata metadata = registration.metadata();
            if (lower.isEmpty() || metadata.id().toLowerCase(Locale.ROOT).startsWith(lower)) {
                matches.add(metadata.id());
            }
            for (String alias : metadata.aliases()) {
                if (alias == null || alias.isBlank()) continue;
                if (lower.isEmpty() || alias.toLowerCase(Locale.ROOT).startsWith(lower)) {
                    matches.add(alias);
                }
            }
        }
        List<String> out = new ArrayList<>(matches);
        out.sort(String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    private static int firstNonWhitespace(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (!Character.isWhitespace(c)) return i;
        }
        return -1;
    }

    private static void discover(String basePackage) {
        CombatantIndex.classNames(CombatantIndex.Kind.COMMAND, basePackage)
                .forEach(CommandManager::loadCandidate);
    }

    private static void loadCandidate(String className) {
        try {
            Class<?> type = Class.forName(className, false, CommandManager.class.getClassLoader());
            if (!ClientCommand.class.isAssignableFrom(type)) {
                DebugLog.config("Skipping annotated non-command: %s", type.getName());
                return;
            }
            int modifiers = type.getModifiers();
            if (Modifier.isAbstract(modifiers) || Modifier.isInterface(modifiers) || type.isAnnotation()) {
                DebugLog.config("Skipping non-concrete command class: %s", type.getName());
                return;
            }
            Constructor<?> constructor = type.getDeclaredConstructor();
            constructor.setAccessible(true);
            register((ClientCommand) constructor.newInstance());
            DebugLog.config("Loaded command: %s", type.getName());
        } catch (NoSuchMethodException exception) {
            DebugLog.error("Failed to load command %s: no no-args constructor", exception, className);
        } catch (Throwable throwable) {
            DebugLog.error("Failed to load command: %s", throwable, className);
        }
    }
}
