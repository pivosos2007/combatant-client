/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command;

import net.minecraft.client.Minecraft;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Parsed command invocation: source, raw tokens and typed argument values by declaration name. */
public final class CommandContext {
    private final Minecraft mc;
    private final String raw;
    private final String name;
    private final List<String> args;
    private final Map<String, Object> arguments;

    public CommandContext(Minecraft mc, String raw, String name, List<String> args) {
        this(mc, raw, name, args, Map.of());
    }

    public CommandContext(Minecraft mc, String raw, String name, List<String> args, Map<String, Object> arguments) {
        this.mc = mc;
        this.raw = raw == null ? "" : raw;
        this.name = name == null ? "" : name;
        this.args = args == null ? List.of() : List.copyOf(args);
        this.arguments = arguments == null || arguments.isEmpty()
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(arguments));
    }

    public Minecraft mc() {
        return mc;
    }

    public String raw() {
        return raw;
    }

    public String name() {
        return name;
    }

    public List<String> args() {
        return args;
    }

    public boolean hasArgument(String argumentName) {
        return arguments.containsKey(argumentName);
    }

    public <T> T argument(String argumentName, Class<T> type) {
        Objects.requireNonNull(argumentName, "argumentName");
        Objects.requireNonNull(type, "type");
        Object value = arguments.get(argumentName);
        return value == null ? null : type.cast(value);
    }

    public String string(String argumentName) {
        return argument(argumentName, String.class);
    }

    public Integer integer(String argumentName) {
        return argument(argumentName, Integer.class);
    }

    public int integer(String argumentName, int fallback) {
        Integer value = integer(argumentName);
        return value == null ? fallback : value;
    }

    public Long longValue(String argumentName) {
        return argument(argumentName, Long.class);
    }

    public long longValue(String argumentName, long fallback) {
        Long value = longValue(argumentName);
        return value == null ? fallback : value;
    }
}
