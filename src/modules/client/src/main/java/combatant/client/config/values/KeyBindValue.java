/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.model.LoadResult;
import combatant.client.config.model.Reason;
import combatant.client.input.InputChord;
import combatant.client.input.InputKeyCatalog;

import java.util.Objects;

/**
 * Typed chord setting. Serialized strings exist only at declaration defaults,
 * persistence boundaries and presentation formatting; the model stores a
 * canonical immutable {@link InputChord}, with an empty chord meaning unbound.
 */
public class KeyBindValue extends ConfigValue<InputChord> {

    private String cachedSerialized;
    private CommitGuard commitGuard;

    public KeyBindValue(String name, String def) {
        super(name, parseDefault(def));
        this.cachedSerialized = InputKeyCatalog.serializeChord(value.keys());
    }

    private static InputChord parseDefault(String def) {
        try {
            return InputKeyCatalog.parseValidChord(def);
        } catch (IllegalArgumentException ignored) {
            return InputChord.EMPTY;
        }
    }

    @Override
    protected InputChord normalizeValue(InputChord candidate) {
        Objects.requireNonNull(candidate, getName());
        InputChord canonical = InputKeyCatalog.canonicalChord(candidate);
        CommitGuard guard = commitGuard;
        if (guard != null && !guard.allows(canonical)) {
            throw new IllegalArgumentException("Binding id owned by another bind: " + getName());
        }
        return canonical;
    }

    static InputChord canonical(InputChord candidate) {
        return InputKeyCatalog.canonicalChord(candidate);
    }

    @Override
    protected void writeValue(InputChord next) {
        super.writeValue(next);
        this.cachedSerialized = InputKeyCatalog.serializeChord(next.keys());
    }

    @Override
    public Object toJson() {
        return serialized();
    }

    @Override
    public LoadResult fromJson(Object json) {
        if (!(json instanceof String serialized)) return LoadResult.ignored();
        LoadResult gate = loadGate();
        if (gate != null) return gate;
        final InputChord parsed;
        try {
            parsed = InputKeyCatalog.parseValidChord(serialized);
        } catch (IllegalArgumentException ex) {
            return LoadResult.invalid(Reason.of("value.invalid", getName(), ex.getMessage()));
        }
        return applyLoaded(parsed);
    }

    /** Canonical persisted/display form; unbound is always {@code NONE}. */
    public String serialized() {
        return cachedSerialized;
    }

    public boolean isNone() {
        return value.isEmpty();
    }

    @FunctionalInterface
    interface CommitGuard {
        boolean allows(InputChord candidate);
    }

    /** Rejects candidate chords before commit; installed by the owning ActionBind while attached. */
    void installCommitGuard(CommitGuard guard) {
        this.commitGuard = guard;
    }
}
