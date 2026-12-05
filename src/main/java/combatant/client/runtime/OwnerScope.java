/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime;

import combatant.client.runtime.error.FailureBoundary;
import combatant.client.runtime.error.FailureExecution;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.runtime.task.TaskScope;
import java.util.ArrayDeque;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;

/** A lifetime identity; registration and disposal are confined to its creating thread. */
public final class OwnerScope implements AutoCloseable {
    public enum Lifetime { CLIENT, SESSION, WORLD, FEATURE, DOCUMENT }

    /** Binds an existing instance's capabilities to its registered lifetime. */
    public interface Participant {
        void attachTo(OwnerScope owner);
    }

    private final Class<?> type;
    private final Lifetime lifetime;
    private final Thread thread = Thread.currentThread();
    private final BooleanSupplier activation;
    private final BiConsumer<String, RuntimeException> failureHandler;
    private final ArrayDeque<AutoCloseable> resources = new ArrayDeque<>();
    private volatile boolean closed;

    public OwnerScope(Class<?> type, Lifetime lifetime, BooleanSupplier activation) {
        this(type, lifetime, activation, null);
    }

    public OwnerScope(Class<?> type, Lifetime lifetime, BooleanSupplier activation,
                      BiConsumer<String, RuntimeException> failureHandler) {
        this.type = Objects.requireNonNull(type);
        this.lifetime = Objects.requireNonNull(lifetime);
        this.activation = Objects.requireNonNull(activation);
        this.failureHandler = failureHandler;
    }

    public Class<?> type() { return type; }
    public Lifetime lifetime() { return lifetime; }
    public boolean isClosed() { return closed; }
    /** The activation supplier must be safe on any thread that reads this scope. */
    public boolean isActive() { return !closed && activation.getAsBoolean() && ErrorHandler.canRun(this); }

    public <T extends AutoCloseable> T own(T resource) {
        requireOpen();
        Objects.requireNonNull(resource);
        resources.push(resource);
        return resource;
    }

    public void requireOpen() {
        checkThread();
        if (closed) throw new IllegalStateException("Closed owner: " + type.getName());
    }

    public TaskScope tasks(int maxInFlight) {
        requireOpen();
        return own(new TaskScope(maxInFlight, () -> !closed));
    }

    public boolean run(String phase, FailureBoundary boundary, Runnable action) {
        checkThread();
        if (!isActive()) return false;
        if (failureHandler == null) return FailureExecution.run(this, type.getName(), phase, boundary, action);
        Objects.requireNonNull(action);
        if (boundary == FailureBoundary.PROPAGATE) {
            action.run();
            return true;
        }
        try {
            action.run();
            return true;
        } catch (RuntimeException failure) {
            reportFailure(phase, failure);
            return false;
        }
    }

    public void reportFailure(String phase, RuntimeException failure) {
        checkThread();
        FailureBoundary.requireRecoverable(failure);
        if (failureHandler != null) failureHandler.accept(phase, failure);
        else FailureExecution.reportComponent(this, type.getName(), phase, failure, FailureBoundary.ISOLATE);
    }

    @Override public void close() {
        checkThread();
        if (closed) return;
        closed = true;
        RuntimeException failure = null;
        while (!resources.isEmpty()) {
            try { resources.pop().close(); }
            catch (Exception ex) {
                RuntimeException next = FailureBoundary.propagate(ex);
                if (failure == null) failure = next; else if (failure != next) failure.addSuppressed(next);
            }
        }
        ErrorHandler.unregister(this);
        if (failure != null) throw failure;
    }

    private void checkThread() {
        if (Thread.currentThread() != thread) throw new IllegalStateException("Owner thread required: " + type.getName());
    }
}
