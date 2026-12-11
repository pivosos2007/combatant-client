/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.SettingOwner;
import combatant.client.config.model.LoadResult;
import combatant.client.config.model.MutationResult;
import combatant.client.config.model.Reason;
import combatant.client.config.model.Restriction;
import combatant.client.config.model.SettingFailure;
import combatant.client.config.model.SettingStatus;
import combatant.client.runtime.error.FailureBoundary;
import combatant.client.util.logging.DebugLog;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;
import java.util.function.Supplier;

/**
 * Base type for configuration values.
 *
 * <p>Two policies exist and never mix:
 * <ul>
 *   <li>{@link #mutate(Object)} is the interactive contract: structural validation, then edit
 *       restrictions, then state change, then invalidation. Rejections never touch state.</li>
 *   <li>{@link #applyLoaded(Object)} is the persisted contract: hard invariants only, so a saved
 *       intent survives even when an interactive restriction currently refuses it.</li>
 * </ul>
 */
public abstract class ConfigValue<T> {

    private final String name;
    protected T value;
    private long revision;
    private CopyOnWriteArrayList<LongConsumer> listeners;
    private boolean sensitive;
    private List<Restriction> restrictions;
    private BooleanSupplier visibility;
    private Reason hiddenReason;
    private BooleanSupplier applicability;
    private Reason inapplicableReason;
    private Supplier<String> inapplicableReasonSupplier;
    private SettingOwner owner;
    private boolean disposed;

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
    public MutationResult set(T v) {
        return mutate(v);
    }

    /** Interactive mutation: validate, check restrictions, apply, invalidate. */
    public final MutationResult mutate(T candidate) {
        if (disposed) return MutationResult.prohibited(Reason.of("value.disposed", name));
        final T next;
        try {
            next = normalizeValue(candidate);
        } catch (RuntimeException ex) {
            return MutationResult.invalid(Reason.of("value.invalid", name, message(ex)));
        }
        Reason refusal = editRefusal();
        if (refusal != null) return MutationResult.prohibited(refusal);
        if (Objects.equals(get(), next)) return MutationResult.unchanged();
        writeValue(next);
        changed();
        return MutationResult.applied();
    }

    protected T normalizeValue(T candidate) { return Objects.requireNonNull(candidate, name); }

    /** Writes an accepted candidate; values backed by an external sink override this instead of the field. */
    protected void writeValue(T next) { value = next; }

    /**
     * Persisted load: hard invariants apply, edit restrictions do not.
     * A rejected payload leaves the previous valid value in place.
     */
    protected final LoadResult applyLoaded(T candidate) {
        final T next;
        try {
            next = normalizeValue(candidate);
        } catch (RuntimeException ex) {
            return LoadResult.invalid(Reason.of("value.invalid", name, message(ex)));
        }
        if (Objects.equals(get(), next)) return LoadResult.unchanged();
        writeValue(next);
        changed();
        return LoadResult.applied();
    }

    /**
     * Gate for composite values that mutate several fields at once.
     * Returns null when the mutation may proceed.
     */
    protected final MutationResult editGate() {
        if (disposed) return MutationResult.prohibited(Reason.of("value.disposed", name));
        Reason refusal = editRefusal();
        return refusal == null ? null : MutationResult.prohibited(refusal);
    }

    private Reason editRefusal() {
        List<Restriction> active = restrictions;
        if (active == null) return null;
        for (Restriction restriction : active) {
            final Reason reason;
            try {
                reason = restriction.refuse();
            } catch (RuntimeException ex) {
                String incident = SettingFailure.report(this, "restriction " + restriction.id(), ex);
                return Reason.of("value.restriction_failed", restriction.id(), incident == null ? "" : incident);
            }
            if (reason != null) return reason;
        }
        return null;
    }

    public final long revision() { return revision; }

    /** The callback is an invalidation signal; read the current value on the model owner thread. */
    public final AutoCloseable subscribe(LongConsumer listener) {
        Objects.requireNonNull(listener);
        if (disposed) throw new IllegalStateException("Value disposed: " + name);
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

    // ---- declaration -------------------------------------------------------------------------

    /** Visibility is a consumer concern: it decides whether a presenter should draw this value. */
    public final <V extends ConfigValue<T>> V visibleWhen(BooleanSupplier condition) {
        return visibleWhen(condition, null);
    }

    public final <V extends ConfigValue<T>> V visibleWhen(BooleanSupplier condition, Reason hiddenReason) {
        this.visibility = Objects.requireNonNull(condition, "condition");
        this.hiddenReason = hiddenReason;
        return self();
    }

    /** Refuses interactive mutations while {@code blocked} holds; persisted loads are unaffected. */
    public final <V extends ConfigValue<T>> V editableWhen(BooleanSupplier blocked, Reason refusal) {
        return restrict(Restriction.when("editable", blocked, refusal));
    }

    /** Marks the value as not applicable to the current context; it stays readable. */
    public final <V extends ConfigValue<T>> V applicableWhen(BooleanSupplier applicable, Reason inapplicableReason) {
        this.applicability = Objects.requireNonNull(applicable, "applicable");
        this.inapplicableReason = inapplicableReason;
        this.inapplicableReasonSupplier = null;
        return self();
    }

    /** Availability driven by a dynamic reason supplier; evaluated only while unavailable. */
    public final <V extends ConfigValue<T>> V unavailableWhen(BooleanSupplier unavailable, Supplier<String> reason) {
        Objects.requireNonNull(unavailable, "unavailable");
        this.applicability = () -> !unavailable.getAsBoolean();
        this.inapplicableReason = null;
        this.inapplicableReasonSupplier = reason;
        return self();
    }

    public final <V extends ConfigValue<T>> V availableWhen(BooleanSupplier available, Supplier<String> reasonWhenUnavailable) {
        Objects.requireNonNull(available, "available");
        return unavailableWhen(() -> !available.getAsBoolean(), reasonWhenUnavailable);
    }

    /** Fail-closed visibility: a throwing condition hides the value. */
    public final boolean isVisible() {
        if (visibility == null) return true;
        Boolean evaluated = evaluate(visibility, "visibility");
        return evaluated != null && evaluated;
    }

    /** Fail-closed availability: inapplicable or unhealthy values are unavailable. */
    public final boolean isAvailable() {
        return unavailableReason() == null;
    }

    /** Evaluated unavailable reason text, or null when available. */
    public final String unavailableReason() {
        SettingStatus status = status();
        if (!status.applicable()) {
            return status.inapplicableReason() == null ? "value.restricted" : status.inapplicableReason().code();
        }
        if (status.health() != SettingStatus.Health.OPERATIONAL) {
            return status.healthReason() == null ? "value.unhealthy" : status.healthReason().code();
        }
        return null;
    }

    private Reason evaluateInapplicableReason() {
        if (inapplicableReasonSupplier != null) {
            try {
                String text = (String) inapplicableReasonSupplier.get();
                return text == null || text.isBlank() ? Reason.of("value.restricted", name) : Reason.of(text);
            } catch (RuntimeException ex) {
                SettingFailure.report(this, "applicability", ex);
                return Reason.of("value.restriction_failed", name);
            }
        }
        return inapplicableReason != null ? inapplicableReason : Reason.of("value.not_applicable", name);
    }

    public final <V extends ConfigValue<T>> V restrict(Restriction restriction) {
        Objects.requireNonNull(restriction, "restriction");
        if (disposed) throw new IllegalStateException("Value disposed: " + name);
        List<Restriction> next = new ArrayList<>(restrictions == null ? List.of() : restrictions);
        next.add(restriction);
        restrictions = List.copyOf(next);
        return self();
    }

    public final List<Restriction> restrictions() {
        return restrictions == null ? List.of() : restrictions;
    }

    @SuppressWarnings("unchecked")
    private <V extends ConfigValue<T>> V self() { return (V) this; }

    /** Current presentation-independent state, evaluated on demand. */
    public final SettingStatus status() {
        boolean visible = true;
        Reason hidden = null;
        if (visibility != null) {
            Boolean evaluated = evaluate(visibility, "visibility");
            if (evaluated == null) {
                visible = false;
                hidden = Reason.of("value.restriction_failed", name);
            } else if (!evaluated) {
                visible = false;
                hidden = hiddenReason != null ? hiddenReason : Reason.of("value.hidden", name);
            }
        }
        boolean applicable = true;
        Reason inapplicable = null;
        if (applicability != null) {
            Boolean evaluated = evaluate(applicability, "applicability");
            if (evaluated == null) {
                applicable = false;
                inapplicable = Reason.of("value.restriction_failed", name);
            } else if (!evaluated) {
                applicable = false;
                inapplicable = evaluateInapplicableReason();
            }
        }
        Reason refusal = editRefusal();
        return SettingStatus.of(visible, hidden, refusal == null, refusal,
                applicable, inapplicable, SettingFailure.health(this), SettingFailure.healthReason(this));
    }

    private Boolean evaluate(BooleanSupplier supplier, String phase) {
        try {
            return supplier.getAsBoolean();
        } catch (RuntimeException ex) {
            SettingFailure.report(this, phase, ex);
            return null;
        }
    }

    // ---- owner lifetime ----------------------------------------------------------------------

    public final void attachOwner(SettingOwner owner) {
        if (this.owner != null && this.owner != owner) {
            throw new IllegalStateException("Value already owned: " + name);
        }
        this.owner = owner;
    }

    public final SettingOwner owner() { return owner; }

    public final boolean disposed() { return disposed; }

    /** Releases observers and restrictions; later mutations are refused instead of silently applied. */
    public final void dispose() {
        disposed = true;
        restrictions = null;
        visibility = null;
        applicability = null;
        inapplicableReasonSupplier = null;
        if (listeners != null) listeners.clear();
    }

    // ---- serialization -----------------------------------------------------------------------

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
     * Accepts the representation returned by toJson() and reports what happened to it.
     */
    public abstract LoadResult fromJson(Object json);

    public String toDisplay() {
        return String.valueOf(value);
    }

    private static String message(RuntimeException ex) {
        String message = ex.getMessage();
        return message == null ? ex.getClass().getSimpleName() : message;
    }
}
