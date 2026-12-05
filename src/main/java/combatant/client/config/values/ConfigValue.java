/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.runtime.error.FailureBoundary;
import combatant.client.util.logging.DebugLog;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.LongConsumer;

/**
 * Base type for configuration values.
 */
public abstract class ConfigValue<T> {

    private final String name; 
    protected T value;
    private long revision;
    private CopyOnWriteArrayList<LongConsumer> listeners;
    private boolean sensitive;

    public ConfigValue(String name, T def) {
        this.name = name;
        this.value = def;
    }

    /**
     * Persisted configuration key.
     */
    public String getName() {
        return name;
    }

    public T get() {
        return value;
    }

    /** Mutations and synchronous callbacks belong to the value's model owner thread. */
    public void set(T v) {
        T next = normalizeValue(v);
        if (Objects.equals(value, next)) return;
        value = next;
        changed();
    }

    protected T normalizeValue(T candidate) { return Objects.requireNonNull(candidate, name); }

    public final long revision() { return revision; }

    /** The callback is an invalidation signal; read the current value on the model owner thread. */
    public final AutoCloseable subscribe(LongConsumer listener) {
        Objects.requireNonNull(listener);
        if (listeners == null) listeners = new CopyOnWriteArrayList<>();
        LongConsumer registration = listener::accept;
        var subscriptions = listeners;
        subscriptions.add(registration);
        return () -> subscriptions.remove(registration);
    }

    /** For composite values, call only after the entire mutation is consistent. */
    protected final void changed() {
        long next = ++revision;
        if (listeners == null) return;
        for (LongConsumer listener : listeners) {
            try { listener.accept(next); }
            catch (RuntimeException ex) {
                FailureBoundary.requireRecoverable(ex);
                listeners.remove(listener);
                DebugLog.error("Config observer detached after exception", ex);
            }
        }
    }

    public boolean isSensitive() {
        return sensitive;
    }

    @SuppressWarnings("unchecked")
    public <V extends ConfigValue<T>> V sensitive() {
        this.sensitive = true;
        return (V) this;
    }

    public void setSensitive(boolean sensitive) {
        this.sensitive = sensitive;
    }

    /**
     * Serialization:
     * Returns a primitive or a Map/List representation.
     */
    public abstract Object toJson();

    /**
     * Deserialization:
     * Accepts the representation returned by toJson().
     */
    public abstract void fromJson(Object json);

    public String toDisplay() {
        return String.valueOf(value);
    }
}
