/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command;

import combatant.client.features.module.ModuleText;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleManager;
import combatant.client.input.InputChord;
import combatant.client.input.InputKeyCatalog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Reusable Brigadier argument types for client command identities and values. */
public final class CommandArguments {
    private static final ArgumentType<String> STRING = new StringArgument();
    private static final ArgumentType<String> GREEDY_STRING = new GreedyStringArgument();
    private static final ArgumentType<Integer> INTEGER = new IntegerArgument(Integer.MIN_VALUE, Integer.MAX_VALUE);
    private static final ArgumentType<Long> LONG = new LongArgument();
    private static final ArgumentType<Double> DOUBLE = new DoubleArgument();
    private static final ArgumentType<ToggleState> TOGGLE_STATE = new ToggleStateArgument();
    private static final ArgumentType<Module> MODULE = new ModuleArgument();
    private static final ArgumentType<InputChord> CHORD = new ChordArgument();
    private static final ArgumentType<XaeroCoordinate> XAERO_COORDINATE = new XaeroCoordinateArgument();
    private static final ArgumentType<WaypointCoordinate> WAYPOINT_COORDINATE = new WaypointCoordinateArgument();

    private CommandArguments() {
    }

    public interface GreedyArgument {
    }

    public record XaeroCoordinate(boolean current, int value) {
        public int resolve(int currentCoordinate) {
            return current ? currentCoordinate : value;
        }
    }

    public record WaypointCoordinate(boolean relative, double value) {
        public double resolve(double currentCoordinate) {
            return relative ? currentCoordinate + value : value;
        }
    }

    public static CommandSyntaxException error(String message) {
        return new SimpleCommandExceptionType(() -> message).create();
    }

    public static boolean isGreedy(ArgumentType<?> type) {
        return type instanceof GreedyArgument;
    }

    public static ArgumentType<String> string() {
        return STRING;
    }

    public static ArgumentType<String> greedyString() {
        return GREEDY_STRING;
    }

    public static ArgumentType<Integer> integer() {
        return INTEGER;
    }

    public static ArgumentType<Integer> integer(int min, int max) {
        return new IntegerArgument(min, max);
    }

    public static ArgumentType<Long> longValue() {
        return LONG;
    }

    public static ArgumentType<Double> doubleValue() {
        return DOUBLE;
    }

    public static ArgumentType<ToggleState> toggleState() {
        return TOGGLE_STATE;
    }

    public static ArgumentType<Module> module() {
        return MODULE;
    }

    public static ArgumentType<InputChord> bindChord() {
        return CHORD;
    }

    public static ArgumentType<XaeroCoordinate> xaeroCoordinate() {
        return XAERO_COORDINATE;
    }

    public static ArgumentType<WaypointCoordinate> waypointCoordinate() {
        return WAYPOINT_COORDINATE;
    }

    public static ArgumentType<String> choice(String... choices) {
        return new ChoiceArgument(List.of(choices));
    }

    public static ArgumentType<String> choice(List<String> choices) {
        return new ChoiceArgument(List.copyOf(choices));
    }

    public static Module findModule(String query) {
        if (query == null || query.isBlank()) return null;
        for (Module module : ModuleManager.getModules()) {
            if (matchesModule(module, query)) return module;
        }
        return null;
    }

    public static List<Module> sortedModules() {
        return ModuleManager.getModules().stream()
                .sorted(Comparator.comparing(Module::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    public static List<String> suggestPlayers(Minecraft mc, String token) {
        if (mc == null || mc.getConnection() == null) return List.of();
        String lower = normalize(token);
        List<String> names = new ArrayList<>();
        for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
            if (info == null || info.getProfile() == null) continue;
            String name = info.getProfile().name();
            if (name != null && (lower.isEmpty() || name.toLowerCase(Locale.ROOT).startsWith(lower))) {
                names.add(name);
            }
        }
        names.sort(String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    private static boolean matchesModule(Module module, String query) {
        if (module.name().equalsIgnoreCase(query) || ModuleText.displayName(module).equalsIgnoreCase(query)) return true;
        for (String alias : module.getAliases()) {
            if (alias.equalsIgnoreCase(query)) return true;
        }
        return false;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT);
    }

    private static String readToken(StringReader reader) {
        String raw = reader.getRemaining();
        reader.setCursor(reader.getTotalLength());
        return raw;
    }

    private static final class StringArgument implements ArgumentType<String> {
        @Override
        public String parse(StringReader reader) throws CommandSyntaxException {
            String raw = readToken(reader);
            if (raw.isBlank()) throw error("Argument must not be blank");
            return raw;
        }

        @Override
        public String toString() {
            return "string()";
        }
    }

    private static final class GreedyStringArgument implements ArgumentType<String>, GreedyArgument {
        @Override
        public String parse(StringReader reader) throws CommandSyntaxException {
            String raw = readToken(reader);
            if (raw.isBlank()) throw error("Argument must not be blank");
            return raw;
        }

        @Override
        public String toString() {
            return "greedyString()";
        }
    }

    private static final class ChoiceArgument implements ArgumentType<String> {
        private final List<String> choices;

        private ChoiceArgument(List<String> choices) {
            if (choices.isEmpty()) throw new IllegalArgumentException("Command choice list must not be empty");
            this.choices = choices;
        }

        @Override
        public String parse(StringReader reader) throws CommandSyntaxException {
            String raw = readToken(reader).trim();
            for (String choice : choices) {
                if (choice.equalsIgnoreCase(raw)) return choice;
            }
            throw error("Unknown value '" + raw + "'. Expected one of: " + String.join(", ", choices));
        }
    }

    private static final class IntegerArgument implements ArgumentType<Integer> {
        private final int min;
        private final int max;

        private IntegerArgument(int min, int max) {
            this.min = min;
            this.max = max;
        }

        @Override
        public Integer parse(StringReader reader) throws CommandSyntaxException {
            String raw = readToken(reader).trim();
            int value;
            try {
                value = Integer.parseInt(raw);
            } catch (NumberFormatException failure) {
                throw error("Invalid integer: " + raw);
            }
            if (value < min || value > max) {
                throw error("Integer must be between " + min + " and " + max + ": " + raw);
            }
            return value;
        }
    }

    private static final class LongArgument implements ArgumentType<Long> {
        @Override
        public Long parse(StringReader reader) throws CommandSyntaxException {
            String raw = readToken(reader).trim();
            try {
                return Long.parseLong(raw);
            } catch (NumberFormatException failure) {
                throw error("Invalid signed 64-bit integer: " + raw);
            }
        }
    }

    private static final class DoubleArgument implements ArgumentType<Double> {
        @Override
        public Double parse(StringReader reader) throws CommandSyntaxException {
            String raw = readToken(reader).trim();
            try {
                return Double.parseDouble(raw);
            } catch (NumberFormatException failure) {
                throw error("Invalid decimal: " + raw);
            }
        }
    }

    private static final class ToggleStateArgument implements ArgumentType<ToggleState> {
        @Override
        public ToggleState parse(StringReader reader) throws CommandSyntaxException {
            String raw = readToken(reader).trim();
            ToggleState state = ToggleState.parse(raw);
            if (state == null) throw error("Invalid state: " + raw + ". Use on, off or toggle.");
            return state;
        }
    }

    private static final class ModuleArgument implements ArgumentType<Module> {
        @Override
        public Module parse(StringReader reader) throws CommandSyntaxException {
            String raw = readToken(reader).trim();
            Module module = findModule(raw);
            if (module == null) throw error("Module not found: " + raw);
            return module;
        }
    }

    private static final class ChordArgument implements ArgumentType<InputChord> {
        @Override
        public InputChord parse(StringReader reader) throws CommandSyntaxException {
            String raw = readToken(reader).trim();
            String normalized = raw.toUpperCase(Locale.ROOT);
            if (!InputKeyCatalog.isValidChord(normalized)) throw error("Unknown key or combo: " + raw);
            return InputKeyCatalog.parseValidChord(normalized);
        }
    }

    private static final class XaeroCoordinateArgument implements ArgumentType<XaeroCoordinate> {
        @Override
        public XaeroCoordinate parse(StringReader reader) throws CommandSyntaxException {
            String raw = readToken(reader).trim();
            if (raw.equals("~")) return new XaeroCoordinate(true, 0);
            try {
                return new XaeroCoordinate(false, Integer.parseInt(raw));
            } catch (NumberFormatException failure) {
                throw error("Invalid coordinates. Use an integer or ~ for the current coordinate.");
            }
        }
    }

    private static final class WaypointCoordinateArgument implements ArgumentType<WaypointCoordinate> {
        @Override
        public WaypointCoordinate parse(StringReader reader) throws CommandSyntaxException {
            String raw = readToken(reader).trim();
            if (raw.isEmpty()) throw error("Coordinates must be numbers or ~.");
            boolean relative = raw.startsWith("~");
            String number = relative ? raw.substring(1) : raw;
            if (relative && number.isEmpty()) return new WaypointCoordinate(true, 0.0);
            try {
                double value = Double.parseDouble(number);
                if (!Double.isFinite(value)) throw error("Coordinates must be numbers or ~.");
                return new WaypointCoordinate(relative, value);
            } catch (NumberFormatException failure) {
                throw error("Coordinates must be numbers or ~.");
            }
        }
    }
}
