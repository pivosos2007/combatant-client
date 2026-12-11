/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.action;

import combatant.client.config.values.ConfigValue;
import combatant.client.runtime.OwnerScope;

import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * Owner-thread scalar edit of an H02 configuration value. A preview is an immutable proposal,
 * not a model write. ConfigValue.set remains the sole normalization and publication boundary.
 */
public final class UiSettingBinding<T> implements AutoCloseable {
    public enum Result { PREVIEWED, COMMITTED, CANCELLED, STALE, UNAVAILABLE, READ_ONLY, INVALID, NO_PREVIEW, FAILED }

    /** An opaque, binding-local edit identity; never reusable after completion or replacement. */
    public static final class Edit {
        private final long revision;
        private Edit(long revision) { this.revision = revision; }
        public long revision() { return revision; }
    }

    /** The display value may be an unnormalized proposal; committed is always read from H02. */
    public record View<T>(long revision, T committed, T display, boolean editing, boolean writable) { }

    private final Thread thread = Thread.currentThread();
    private final Class<T> type;
    private OwnerScope owner;
    private ConfigValue<T> source;
    private BooleanSupplier available;
    private BooleanSupplier writable;
    private AutoCloseable subscription;
    private Edit active;
    private T draft;
    private boolean checking;
    private boolean committing;

    private enum Access { UNAVAILABLE, READ_ONLY, WRITABLE }

    private UiSettingBinding(OwnerScope owner, ConfigValue<T> source, Class<T> type,
                             BooleanSupplier available, BooleanSupplier writable) {
        this.owner = owner;
        this.source = source;
        this.type = type;
        this.available = available;
        this.writable = writable;
        subscription = source.subscribe(ignored -> {
            checkThread();
            if (active != null && active.revision != source.revision()) clearEdit();
        });
    }

    /**
     * Mount once per control lifetime, on the model owner thread. The availability predicate must
     * enforce host visibility/permission constraints; the writable predicate is checked on every
     * edit operation. Sensitive values are always unavailable. Predicates are owner-thread reads.
     * Only immutable scalar types are supported. Group and composite writes require H02 transactions.
     */
    public static <T> UiSettingBinding<T> open(OwnerScope owner, ConfigValue<T> source, Class<T> type,
                                               BooleanSupplier available, BooleanSupplier writable) {
        Objects.requireNonNull(owner).requireOpen();
        Objects.requireNonNull(source);
        Objects.requireNonNull(available);
        Objects.requireNonNull(writable);
        if (type != Boolean.class && type != String.class && type != Integer.class && type != Long.class
                && type != Float.class && type != Double.class) {
            throw new IllegalArgumentException("Unsupported setting scalar type");
        }
        return owner.own(new UiSettingBinding<>(owner, source, type, available, writable));
    }

    /** Null denotes an unavailable value; neither a committed value nor a draft escapes that state. */
    public View<T> read() {
        checkThread();
        Access access = access();
        if (access == Access.UNAVAILABLE) return null;
        ConfigValue<T> model = source;
        long revision = model.revision();
        T committed = model.get();
        if (!valid(committed)) { clearEdit(); return null; }
        if (active != null && active.revision != revision) clearEdit();
        return new View<>(revision, committed, draft != null ? draft : committed, active != null, access == Access.WRITABLE);
    }

    /** Starts a new edit at the displayed model revision; supersedes an earlier local edit. */
    public Edit begin(long expectedRevision) {
        checkThread();
        if (committing || access() != Access.WRITABLE || source.revision() != expectedRevision || !valid(source.get())) return null;
        clearEdit();
        active = new Edit(expectedRevision);
        return active;
    }

    /** A rejected proposal clears the prior draft, preventing an accidental commit of an older input. */
    public Result preview(Edit edit, T value) {
        checkThread();
        Result rejected = checkEdit(edit);
        if (rejected != null) return rejected;
        if (!valid(value)) {
            draft = null;
            return Result.INVALID;
        }
        draft = value;
        return Result.PREVIEWED;
    }

    /**
     * Consumes the edit before invoking the model setter. Read again after COMMITTED or FAILED:
     * normalization and synchronous model observers may change the resulting value. No retry or rollback.
     */
    public Result commit(Edit edit) {
        checkThread();
        Result rejected = checkEdit(edit);
        if (rejected != null) return rejected;
        T proposed = draft;
        clearEdit();
        if (proposed == null) return Result.NO_PREVIEW;
        ConfigValue<T> model = source;
        OwnerScope scope = owner;
        committing = true;
        try {
            model.set(proposed);
            return Result.COMMITTED;
        } catch (RuntimeException failure) {
            scope.reportFailure("ui-setting-commit", failure);
            return Result.FAILED;
        } finally {
            committing = false;
        }
    }

    public Result cancel(Edit edit) {
        checkThread();
        if (edit == null || active != edit) return Result.STALE;
        clearEdit();
        return Result.CANCELLED;
    }

    private Result checkEdit(Edit edit) {
        if (committing || edit == null || active != edit) return Result.STALE;
        Access access = access();
        if (access == Access.UNAVAILABLE) return Result.UNAVAILABLE;
        if (access == Access.READ_ONLY) return Result.READ_ONLY;
        // Availability may synchronously invalidate or retire this edit.
        if (active != edit) return Result.STALE;
        if (source.revision() != edit.revision) {
            clearEdit();
            return Result.STALE;
        }
        return null;
    }

    private Access access() {
        if (checking) return Access.UNAVAILABLE;
        OwnerScope scope = owner;
        ConfigValue<T> model = source;
        if (scope == null || model == null) return Access.UNAVAILABLE;
        checking = true;
        Access access = Access.UNAVAILABLE;
        try {
            if (scope.isActive() && owner == scope && !model.isSensitive() && available.getAsBoolean()
                    && owner == scope && !model.isSensitive()) {
                boolean canWrite = writable.getAsBoolean();
                if (owner == scope && scope.isActive() && owner == scope && !scope.isClosed() && !model.isSensitive()) {
                    access = canWrite ? Access.WRITABLE : Access.READ_ONLY;
                }
            }
        } catch (RuntimeException failure) {
            scope.reportFailure("ui-setting-availability", failure);
        } finally {
            checking = false;
            if (access != Access.WRITABLE) clearEdit();
        }
        return access;
    }

    private boolean valid(T value) {
        return type.isInstance(value)
                && (!(value instanceof Float f) || Float.isFinite(f))
                && (!(value instanceof Double d) || Double.isFinite(d));
    }

    private void clearEdit() {
        active = null;
        draft = null;
    }

    private void checkThread() {
        if (Thread.currentThread() != thread) throw new IllegalStateException("Setting binding owner thread required");
    }

    @Override public void close() {
        checkThread();
        if (source == null) return;
        clearEdit();
        AutoCloseable listener = subscription;
        subscription = null;
        source = null;
        owner = null;
        available = null;
        writable = null;
        try { listener.close(); }
        catch (RuntimeException failure) { throw failure; }
        catch (Exception failure) { throw new IllegalStateException("Setting subscription close failed", failure); }
    }
}
