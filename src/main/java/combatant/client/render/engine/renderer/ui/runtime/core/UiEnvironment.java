/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;

/** Immutable environment overrides and effective values. Missing overrides inherit from the parent. */
public final class UiEnvironment {
    public static final int LAYOUT = 1;
    public static final int PAINT = 2;
    public static final int BEHAVIOR = 4;

    /** Palette profile ID; density and typography changes use their own keys. */
    public static final Key<String> THEME = new Key<>(0, String.class, "", PAINT);
    public static final Key<Locale> LOCALE = new Key<>(1, Locale.class, Locale.ROOT, LAYOUT);
    public static final Key<String> DENSITY = new Key<>(2, String.class, "", LAYOUT);
    public static final Key<String> TYPOGRAPHY = new Key<>(3, String.class, "", LAYOUT);
    public static final Key<Boolean> REDUCED_MOTION = new Key<>(4, Boolean.class, false, BEHAVIOR);
    public static final Key<Boolean> PREVIEW = new Key<>(5, Boolean.class, false, LAYOUT | PAINT | BEHAVIOR);
    private static final Key<?>[] KEYS = {THEME, LOCALE, DENSITY, TYPOGRAPHY, REDUCED_MOTION, PREVIEW};
    public static final UiEnvironment EMPTY = new UiEnvironment(new Object[KEYS.length], 0);

    private final Object[] values;
    private final int present;

    private UiEnvironment(Object[] values, int present) {
        this.values = values;
        this.present = present;
    }

    public static final class Key<T> {
        private final int slot;
        private final Class<T> type;
        private final T defaultValue;
        private final int effects;

        private Key(int slot, Class<T> type, T defaultValue, int effects) {
            this.slot = slot;
            this.type = type;
            this.defaultValue = defaultValue;
            this.effects = effects;
        }

        int bit() { return 1 << slot; }
    }

    /** Absent named profiles resolve to the empty string; no default kit ID is implied. */
    public <T> T get(Key<T> key) {
        Objects.requireNonNull(key);
        Object value = values[key.slot];
        return value == null ? key.defaultValue : key.type.cast(value);
    }

    public boolean hasOverride(Key<?> key) { return (present & key.bit()) != 0; }

    /** An explicit default masks an inherited non-default value. Use without to restore inheritance. */
    public <T> UiEnvironment with(Key<T> key, T value) {
        Objects.requireNonNull(key);
        key.type.cast(Objects.requireNonNull(value));
        if (hasOverride(key) && value.equals(values[key.slot])) return this;
        Object[] next = values.clone();
        next[key.slot] = value;
        return new UiEnvironment(next, present | key.bit());
    }

    public UiEnvironment without(Key<?> key) {
        if (!hasOverride(key)) return this;
        int remaining = present & ~key.bit();
        if (remaining == 0) return EMPTY;
        Object[] next = values.clone();
        next[key.slot] = null;
        return new UiEnvironment(next, remaining);
    }

    /** Child overrides win; unmodified scopes share their parent's immutable value object. */
    public UiEnvironment overlay(UiEnvironment overrides) {
        Objects.requireNonNull(overrides);
        if (overrides.present == 0) return this;
        if (present == 0 || (present & ~overrides.present) == 0) return overrides;
        Object[] next = null;
        for (int bits = overrides.present; bits != 0; bits &= bits - 1) {
            int slot = Integer.numberOfTrailingZeros(bits);
            Object value = overrides.values[slot];
            if (!Objects.equals(values[slot], value)) {
                if (next == null) next = values.clone();
                next[slot] = value;
            }
        }
        return next == null ? this : new UiEnvironment(next, present | overrides.present);
    }

    int changedKeys(UiEnvironment next) {
        if (this == next) return 0;
        int changed = 0;
        for (Key<?> key : KEYS) {
            if (!Objects.equals(get(key), next.get(key))) changed |= key.bit();
        }
        return changed;
    }

    static int effects(int changedKeys) {
        int effects = 0;
        for (int bits = changedKeys; bits != 0; bits &= bits - 1) {
            effects |= KEYS[Integer.numberOfTrailingZeros(bits)].effects;
        }
        return effects;
    }

    @Override public boolean equals(Object other) {
        return this == other || other instanceof UiEnvironment env && Arrays.equals(values, env.values);
    }

    @Override public int hashCode() { return Arrays.hashCode(values); }
}
