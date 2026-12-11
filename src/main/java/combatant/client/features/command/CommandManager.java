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
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Discovers, indexes, suggests, and dispatches {@link ClientCommand} instances.
 */
public enum CommandManager {
    ;
    private static final List<ClientCommand> COMMANDS = new ArrayList<>();
    private static final List<ClientCommand> COMMANDS_VIEW = Collections.unmodifiableList(COMMANDS);
    private static final Map<String, ClientCommand> BY_NAME = new LinkedHashMap<>();
    private static boolean initialized;

    public static synchronized void init() {
        if (initialized) return;
        initialized = true;
        discover("combatant.client.features.command.impl");
    }

    public static List<ClientCommand> getCommands() {
        if (!initialized) init();
        return COMMANDS_VIEW;
    }

    public static synchronized void register(ClientCommand cmd) {
        if (cmd == null) return;
        CommandMetadata metadata = cmd.metadata();
        if (BY_NAME.containsKey(metadata.id())) {
            throw new IllegalArgumentException("Duplicate client command: @" + metadata.id());
        }
        for (String alias : metadata.aliases()) {
            if (BY_NAME.containsKey(alias)) {
                throw new IllegalArgumentException("Duplicate client command alias: @" + alias);
            }
        }
        COMMANDS.add(cmd);
        BY_NAME.put(metadata.id(), cmd);
        for (String alias : metadata.aliases()) {
            BY_NAME.put(alias, cmd);
        }
    }

    public static boolean handle(String raw) {
        if (raw == null) return false;
        String trimmed = raw.trim();
        if (!isCommandLike(trimmed)) return false;
        if (!initialized) init();

        String body = trimmed.substring(1).trim();
        if (body.isEmpty()) return false;
        String[] parts = body.split("\\s+");
        if (parts.length == 0) return false;
        String name = parts[0].toLowerCase(Locale.ROOT);

        ClientCommand cmd = findRegistered(name);
        if (cmd == null) {
            CommandOutput.error("Unknown client command: @" + name + ". Use @help.");
            return true;
        }
        if (!cmd.isAvailable()) {
            return true;
        }

        List<String> args = Arrays.asList(parts).subList(1, parts.length);
        CommandContext ctx = new CommandContext(Minecraft.getInstance(), raw, name, List.copyOf(args));
        try {
            return cmd.execute(ctx);
        } catch (Throwable failure) {
            FailureBoundary.requireRecoverable(failure);
            DebugLog.error("Client command failed: @%s", failure, name);
            CommandOutput.error("Command @" + name + " failed: " + failure.getClass().getSimpleName());
            return true;
        }
    }

    public static List<Suggestion> suggest(String input, int cursor) {
        if (input == null) return List.of();
        int start = firstNonWhitespace(input);
        if (start < 0 || input.charAt(start) != '@') return List.of();
        if (!initialized) init();

        int cursorClamped = Math.max(start + 1, Math.min(cursor, input.length()));
        String before = input.substring(start + 1, cursorClamped);
        String[] parts = before.split("\\s+", -1);
        if (parts.length == 0) return List.of();

        int argIndex = parts.length - 1;
        String token = parts[argIndex];
        String cmdName = parts[0].toLowerCase(Locale.ROOT);

        int tokenStartInBefore = before.lastIndexOf(' ');
        tokenStartInBefore = tokenStartInBefore >= 0 ? tokenStartInBefore + 1 : 0;
        int tokenStartInInput = start + 1 + tokenStartInBefore;
        int tokenEndInInput = tokenStartInInput + token.length();
        StringRange range = StringRange.between(tokenStartInInput, tokenEndInInput);

        List<String> suggestions;
        if (argIndex == 0) {
            suggestions = suggestCommandNames(token);
        } else {
            ClientCommand cmd = findRegistered(cmdName);
            if (cmd == null || !cmd.isAvailable()) return List.of();
            List<String> args = Arrays.asList(parts).subList(1, parts.length);
            CommandContext ctx = new CommandContext(Minecraft.getInstance(), input, cmdName, List.copyOf(args));
            try {
                suggestions = cmd.suggest(ctx, argIndex, token);
            } catch (Throwable failure) {
                FailureBoundary.requireRecoverable(failure);
                DebugLog.error("Client command suggestion failed: @%s", failure, cmdName);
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

    public static ClientCommand find(String name) {
        if (!initialized) init();
        return findRegistered(name);
    }

    private static ClientCommand findRegistered(String name) {
        if (name == null || name.isBlank()) return null;
        String normalized = name.trim().toLowerCase(Locale.ROOT);
        if (!normalized.isEmpty() && normalized.charAt(0) == '@') {
            normalized = normalized.substring(1);
        }
        return BY_NAME.get(normalized);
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
        List<String> out = new ArrayList<>();
        for (ClientCommand cmd : COMMANDS) {
            if (!cmd.isAvailable()) continue;
            CommandMetadata metadata = cmd.metadata();
            if (lower.isEmpty() || metadata.id().startsWith(lower)) {
                out.add(metadata.id());
            }
            for (String alias : metadata.aliases()) {
                if (alias == null || alias.isBlank()) continue;
                if (lower.isEmpty() || alias.startsWith(lower)) {
                    out.add(alias);
                }
            }
        }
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
