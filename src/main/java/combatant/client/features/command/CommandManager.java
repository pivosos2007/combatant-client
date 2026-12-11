/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command;

import com.mojang.brigadier.context.StringRange;
import com.mojang.brigadier.suggestion.Suggestion;
import combatant.client.runtime.discovery.CombatantIndex;
import combatant.client.runtime.error.FailureBoundary;
import combatant.client.util.logging.DebugLog;
import net.minecraft.client.Minecraft;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

public enum CommandManager {
    ;
    private static final List<ClientCommand> COMMANDS = new CopyOnWriteArrayList<>();
    private static volatile boolean initialized;

    record Token(String value, int start, int end, boolean quoted) {
    }

    public static synchronized void init() {
        if (initialized) return;
        initialized = true;
        discover("combatant.client.features.command.impl");
    }

    public static List<ClientCommand> getCommands() {
        if (!initialized) init();
        return Collections.unmodifiableList(COMMANDS);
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
        COMMANDS.add(cmd);
    }

    static synchronized boolean unregisterForTest(ClientCommand cmd) {
        return cmd != null && COMMANDS.remove(cmd);
    }

    public static boolean handle(String raw) {
        if (raw == null) return false;
        int start = firstNonWhitespace(raw);
        if (start < 0 || raw.charAt(start) != '@') return false;
        if (!initialized) init();

        List<Token> tokens = tokenize(raw, start + 1, raw.length());
        if (tokens.isEmpty()) return false;
        String name = tokens.getFirst().value().toLowerCase(Locale.ROOT);

        ClientCommand cmd = find(name);
        if (cmd == null) {
            CommandOutput.error("Unknown client command: @" + name + ". Use @help.");
            return true;
        }
        try {
            if (!cmd.isAvailable()) {
                return true; // silently ignore when command is disabled
            }

            List<String> args = new ArrayList<>(Math.max(0, tokens.size() - 1));
            for (int i = 1; i < tokens.size(); i++) {
                args.add(tokens.get(i).value());
            }
            CommandContext ctx = new CommandContext(Minecraft.getInstance(), raw, name, args);
            return cmd.execute(ctx);
        } catch (RuntimeException ex) {
            FailureBoundary.requireRecoverable(ex);
            DebugLog.error("Client command @%s failed", ex, name);
            CommandOutput.error("Command @" + name + " failed: " + ex.getMessage());
            return true;
        }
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
            ClientCommand cmd = find(cmdName);
            if (cmd == null) return List.of();
            try {
                if (!cmd.isAvailable()) return List.of();
                List<String> args = new ArrayList<>();
                for (int i = 1; i < tokens.size(); i++) {
                    args.add(tokens.get(i).value());
                }
                if (trailingWhitespace) {
                    args.add("");
                }
                CommandContext ctx = new CommandContext(Minecraft.getInstance(), input, cmdName, args);
                suggestions = cmd.suggest(ctx, argIndex, token);
            } catch (RuntimeException ex) {
                FailureBoundary.requireRecoverable(ex);
                DebugLog.error("Command suggestions failed for @%s", ex, cmdName);
                return List.of();
            }
        }

        if (suggestions == null || suggestions.isEmpty()) return List.of();
        List<Suggestion> out = new ArrayList<>(suggestions.size());
        for (String s : suggestions) {
            if (s == null || s.isBlank()) continue;
            out.add(new Suggestion(range, s));
        }
        return out;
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
        return findRegistered(name);
    }

    private static ClientCommand findRegistered(String name) {
        if (name == null || name.isBlank()) return null;
        for (ClientCommand cmd : COMMANDS) {
            CommandMetadata metadata = cmd.metadata();
            if (metadata.id().equalsIgnoreCase(name)) return cmd;
            for (String alias : metadata.aliases()) {
                if (alias.equalsIgnoreCase(name)) return cmd;
            }
        }
        return null;
    }

    private static boolean isCommandLike(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c)) continue;
            return c == '@';
        }
        return false;
    }

    private static List<String> suggestCommandNames(String token) {
        String lower = token == null ? "" : token.toLowerCase(Locale.ROOT);
        LinkedHashSet<String> matches = new LinkedHashSet<>();
        for (ClientCommand cmd : COMMANDS) {
            boolean available;
            try {
                available = cmd.isAvailable();
            } catch (RuntimeException ex) {
                FailureBoundary.requireRecoverable(ex);
                DebugLog.error("Command availability check failed for %s", ex, cmd.metadata().id());
                continue;
            }
            if (!available) continue;
            CommandMetadata metadata = cmd.metadata();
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
