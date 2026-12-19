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

    public enum ObserverPolicy {
        /** Failure is reported as an incident without rejecting the mutation or detaching the observer. */
        OPTIONAL,
        /** Failure is reported as an incident and causes mutate/applyLoaded to return FAILED (stateChanged=true). */
        REQUIRED
    }

    private record Subscription(LongConsumer listener, ObserverPolicy policy) {
    }

    private final String name;
    protected T value;
    private long revision;
    private CopyOnWriteArrayList<Subscription> listeners;
    private boolean sensitive;
    private List<Restriction> restrictions;
    private BooleanSupplier visibility;
    private Reason hiddenReason;
    private BooleanSupplier applicability;
    private Reason inapplicableReason;
    private Supplier<String> inapplicableReasonSupplier;
    private Supplier<Reason> inapplicableTypedReasonSupplier;
    private SettingOwner owner;
    private volatile Thread ownerThread = Thread.currentThread();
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

    /** Rebinds the model owner thread when ownership migrates during initialization. */
    public final void bindOwnerThread(Thread thread) {
        this.ownerThread = Objects.requireNonNull(thread, "thread");
    }

    protected final void checkOwnerThread() {
        if (Thread.currentThread() != ownerThread) {
            throw new IllegalStateException("ConfigValue owner thread required: " + name);
        }
    }

    private Reason healthReasonOrDefault() {
        Reason reason = SettingFailure.healthReason(this);
        return reason != null ? reason : Reason.of("value.unhealthy", name);
    }

    /** Interactive mutation: validate, check restrictions, apply, invalidate. */
    public MutationResult mutate(T candidate) {
        checkOwnerThread();
        if (disposed) return MutationResult.prohibited(Reason.of("value.disposed", name));
        if (!SettingFailure.canRun(this)) return MutationResult.prohibited(healthReasonOrDefault());
        final T next;
        try {
            next = normalizeValue(candidate);
        } catch (IllegalArgumentException ex) {
            return MutationResult.invalid(Reason.of("value.invalid", name, message(ex)));
        } catch (NullPointerException ex) {
            if (candidate == null) {
                return MutationResult.invalid(Reason.of("value.invalid", name, message(ex)));
            }
            FailureBoundary.requireRecoverable(ex);
            String existing = SettingFailure.incidentId(this);
            String incident = existing != null ? existing : SettingFailure.report(this, "normalize", ex);
            return MutationResult.failed(Reason.of("value.failed", name, incident == null ? "" : incident), incident);
        } catch (RuntimeException ex) {
            FailureBoundary.requireRecoverable(ex);
            String existing = SettingFailure.incidentId(this);
            String incident = existing != null ? existing : SettingFailure.report(this, "normalize", ex);
            return MutationResult.failed(Reason.of("value.failed", name, incident == null ? "" : incident), incident);
        }
        Reason refusal = editRefusal();
        if (refusal != null) return MutationResult.prohibited(refusal);
        T before = get();
        if (matchesCurrentValue(before, next)) return MutationResult.unchanged();
        try {
            writeValue(next);
        } catch (RuntimeException ex) {
            FailureBoundary.requireRecoverable(ex);
            String incident = SettingFailure.report(this, "write", ex);
            Reason reason = Reason.of("value.failed", name, incident == null ? "" : incident);
            return didStateChange(before)
                    ? MutationResult.failedAfterMutation(reason, incident)
                    : MutationResult.failed(reason, incident);
        }
        String observerIncident = notifyChanged();
        if (observerIncident != null) {
            return MutationResult.failedAfterMutation(Reason.of("value.observer_failed", name, observerIncident), observerIncident);
        }
        return MutationResult.applied();
    }

    protected T normalizeValue(T candidate) { return Objects.requireNonNull(candidate, name); }

    protected boolean matchesCurrentValue(T current, T next) { return Objects.equals(current, next); }

    /** Writes an accepted candidate; values backed by an external sink override this instead of the field. */
    protected void writeValue(T next) { value = next; }

    /**
     * Persisted load: hard invariants apply, edit restrictions do not.
     * A rejected payload leaves the previous valid value in place.
     */
    protected final LoadResult applyLoaded(T candidate) {
        LoadResult gate = loadGate();
        if (gate != null) return gate;
        final T next;
        try {
            next = normalizeValue(candidate);
        } catch (IllegalArgumentException ex) {
            return LoadResult.invalid(Reason.of("value.invalid", name, message(ex)));
        } catch (NullPointerException ex) {
            if (candidate == null) {
                return LoadResult.invalid(Reason.of("value.invalid", name, message(ex)));
            }
            FailureBoundary.requireRecoverable(ex);
            String existing = SettingFailure.incidentId(this);
            String incident = existing != null ? existing : SettingFailure.report(this, "normalize", ex);
            return LoadResult.failed(Reason.of("value.failed", name, incident == null ? "" : incident), incident);
        } catch (RuntimeException ex) {
            FailureBoundary.requireRecoverable(ex);
            String existing = SettingFailure.incidentId(this);
            String incident = existing != null ? existing : SettingFailure.report(this, "normalize", ex);
            return LoadResult.failed(Reason.of("value.failed", name, incident == null ? "" : incident), incident);
        }
        T before = get();
        if (matchesCurrentValue(before, next)) return LoadResult.unchanged();
        try {
            writeValue(next);
        } catch (RuntimeException ex) {
            FailureBoundary.requireRecoverable(ex);
            String incident = SettingFailure.report(this, "write", ex);
            Reason reason = Reason.of("value.failed", name, incident == null ? "" : incident);
            return didStateChange(before)
                    ? LoadResult.failedAfterMutation(reason, incident)
                    : LoadResult.failed(reason, incident);
        }
        String observerIncident = notifyChanged();
        if (observerIncident != null) {
            return LoadResult.failedAfterMutation(Reason.of("value.observer_failed", name, observerIncident), observerIncident);
        }
        return LoadResult.applied();
    }

    private boolean didStateChange(T before) {
        try {
            return !Objects.equals(before, get());
        } catch (RuntimeException ex) {
            FailureBoundary.requireRecoverable(ex);
            return true;
        }
    }

    /** Owner-thread, disposal and health gate shared by persisted loads. */
    protected final LoadResult loadGate() {
        checkOwnerThread();
        if (disposed) return LoadResult.failed(Reason.of("value.disposed", name), null);
        if (!SettingFailure.canRun(this)) return LoadResult.failed(healthReasonOrDefault(), null);
        return null;
    }

    /**
     * Preserves a persisted selection that is unavailable right now without running interactive
     * restrictions or writing through an external sink. Returns FAILED after mutation when a
     * required observer fails.
     */
    protected final LoadResult applyPreservedIntentValue(T candidate, Reason reason) {
        LoadResult gate = loadGate();
        if (gate != null) return gate;
        boolean stateChanged = storePreservedIntent(candidate);
        if (stateChanged) {
            String incident = notifyChanged();
            if (incident != null) {
                return LoadResult.failedAfterMutation(Reason.of("value.observer_failed", name, incident), incident);
            }
        }
        return LoadResult.preservedIntent(reason, stateChanged);
    }

    protected boolean storePreservedIntent(T candidate) {
        if (Objects.equals(value, candidate)) return false;
        value = candidate;
        return true;
    }

    /**
     * Gate for composite values that mutate several fields at once.
     * Returns null when the mutation may proceed.
     */
    protected final MutationResult editGate() {
        checkOwnerThread();
        if (disposed) return MutationResult.prohibited(Reason.of("value.disposed", name));
        if (!SettingFailure.canRun(this)) return MutationResult.prohibited(healthReasonOrDefault());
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
                FailureBoundary.requireRecoverable(ex);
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
        return subscribe(listener, ObserverPolicy.OPTIONAL);
    }

    public final AutoCloseable subscribeRequired(LongConsumer listener) {
        return subscribe(listener, ObserverPolicy.REQUIRED);
    }

    public final AutoCloseable subscribe(LongConsumer listener, ObserverPolicy policy) {
        Objects.requireNonNull(listener, "listener");
        Objects.requireNonNull(policy, "policy");
        checkOwnerThread();
        if (disposed) throw new IllegalStateException("Value disposed: " + name);
        if (listeners == null) listeners = new CopyOnWriteArrayList<>();
        Subscription registration = new Subscription(listener::accept, policy);
        var subscriptions = listeners;
        subscriptions.add(registration);
        return () -> subscriptions.remove(registration);
    }

    /**
     * For composite values, call only after the entire mutation is consistent.
     * Returns the first REQUIRED-observer incident id, or null when no required observer failed.
     * Composite callers must propagate a non-null result as a failed-after-mutation result
     * instead of reporting plain success; OPTIONAL observer failures are already reported
     * through SettingFailure diagnostics inside {@code notifyChanged()}.
     */
    protected final String changed() {
        return notifyChanged();
    }

    /**
     * Advances revision and invokes all observers without detaching failing observers.
     * Returns the first incident id from a {@link ObserverPolicy#REQUIRED} observer failure, or null.
     */
    protected final String notifyChanged() {
        long next = ++revision;
        if (listeners == null) return null;
        String requiredFailureIncident = null;
        for (Subscription sub : listeners) {
            try {
                sub.listener().accept(next);
            } catch (RuntimeException ex) {
                FailureBoundary.requireRecoverable(ex);
                String phase = sub.policy() == ObserverPolicy.REQUIRED ? "observer.required" : "observer";
                String incident = SettingFailure.report(this, phase, ex);
                DebugLog.error("Config observer threw exception (policy=" + sub.policy() + ")", ex);
                if (sub.policy() == ObserverPolicy.REQUIRED && requiredFailureIncident == null) {
                    requiredFailureIncident = incident == null ? "" : incident;
                }
            }
        }
        return requiredFailureIncident;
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

    public final <V extends ConfigValue<T>> V editableWhen(BooleanSupplier blocked, Supplier<Reason> refusalSupplier) {
        return restrict(Restriction.when("editable", blocked, refusalSupplier));
    }

    /** Marks the value as not applicable to the current context; it stays readable. */
    public final <V extends ConfigValue<T>> V applicableWhen(BooleanSupplier applicable, Reason inapplicableReason) {
        this.applicability = Objects.requireNonNull(applicable, "applicable");
        this.inapplicableReason = inapplicableReason;
        this.inapplicableReasonSupplier = null;
        this.inapplicableTypedReasonSupplier = null;
        return self();
    }

    /** Availability driven by a fixed typed reason. */
    public final <V extends ConfigValue<T>> V unavailableWhen(BooleanSupplier unavailable, Reason reason) {
        Objects.requireNonNull(unavailable, "unavailable");
        this.applicability = () -> !unavailable.getAsBoolean();
        this.inapplicableReason = reason;
        this.inapplicableReasonSupplier = null;
        this.inapplicableTypedReasonSupplier = null;
        return self();
    }

    /** Availability driven by a typed reason supplier; fail-closed if null/throwing. */
    public final <V extends ConfigValue<T>> V unavailableWhenReason(BooleanSupplier unavailable, Supplier<Reason> reason) {
        Objects.requireNonNull(unavailable, "unavailable");
        this.applicability = () -> !unavailable.getAsBoolean();
        this.inapplicableReason = null;
        this.inapplicableReasonSupplier = null;
        this.inapplicableTypedReasonSupplier = reason;
        return self();
    }

    /** Availability driven by a dynamic reason supplier; evaluated only while unavailable. */
    public final <V extends ConfigValue<T>> V unavailableWhen(BooleanSupplier unavailable, Supplier<String> reason) {
        Objects.requireNonNull(unavailable, "unavailable");
        this.applicability = () -> !unavailable.getAsBoolean();
        this.inapplicableReason = null;
        this.inapplicableReasonSupplier = reason;
        this.inapplicableTypedReasonSupplier = null;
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

    /** Single-dimension applicability check without evaluating visibility or edit restrictions. */
    public final boolean isApplicable() {
        if (applicability == null) return true;
        Boolean evaluated = evaluate(applicability, "applicability");
        return evaluated != null && evaluated;
    }

    /** Single-dimension editability check without evaluating visibility or applicability. */
    public final boolean isEditable() {
        return editRefusalReason() == null;
    }

    /** Single-dimension edit refusal reason, or null when editable. */
    public final Reason editRefusalReason() {
        if (disposed) return Reason.of("value.disposed", name);
        return editRefusal();
    }

    /** Fail-closed availability: inapplicable, uneditable, or unhealthy values are unavailable. */
    public final boolean isAvailable() {
        return unavailableReason() == null;
    }

    /** Typed blocking reason (health, then applicability, then edit refusal), or null when editable. */
    public final Reason blockingReason() {
        return status().blockingReason();
    }

    /**
     * Evaluated unavailable reason code text, or null when available (includes edit refusal).
     * Code-only legacy view; prefer {@link #blockingReason()} for the typed reason with arguments.
     */
    public final String unavailableReason() {
        Reason blocking = status().blockingReason();
        return blocking == null ? null : blocking.code();
    }

    private Reason evaluateInapplicableReason() {
        if (inapplicableTypedReasonSupplier != null) {
            try {
                Reason supplied = inapplicableTypedReasonSupplier.get();
                return supplied != null ? supplied : Reason.of("value.not_applicable", name);
            } catch (RuntimeException ex) {
                FailureBoundary.requireRecoverable(ex);
                SettingFailure.report(this, "applicability", ex);
                return Reason.of("value.restriction_failed", name);
            }
        }
        if (inapplicableReasonSupplier != null) {
            try {
                String text = (String) inapplicableReasonSupplier.get();
                return text == null || text.isBlank() ? Reason.of("value.restricted", name) : Reason.of(text);
            } catch (RuntimeException ex) {
                FailureBoundary.requireRecoverable(ex);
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
        Reason refusal = editRefusalReason();
        return SettingStatus.of(visible, hidden, refusal == null, refusal,
                applicable, inapplicable, SettingFailure.health(this), SettingFailure.healthReason(this));
    }

    private Boolean evaluate(BooleanSupplier supplier, String phase) {
        try {
            return supplier.getAsBoolean();
        } catch (RuntimeException ex) {
            FailureBoundary.requireRecoverable(ex);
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

    /**
     * Real model recovery probe invoked inside a recovery scope.
     * Re-evaluates configured predicates and restrictions directly without swallowing exceptions.
     */
    public boolean verifyRecovery() {
        checkOwnerThread();
        if (disposed) return false;
        if (visibility != null) {
            visibility.getAsBoolean();
        }
        if (applicability != null) {
            applicability.getAsBoolean();
        }
        List<Restriction> active = restrictions;
        if (active != null) {
            for (Restriction restriction : active) {
                restriction.refuse();
            }
        }
        CopyOnWriteArrayList<Subscription> current = listeners;
        if (current != null) {
            for (Subscription sub : current) {
                if (sub.policy() == ObserverPolicy.REQUIRED) {
                    sub.listener().accept(revision);
                }
            }
        }
        return true;
    }

    /** Releases observers, restrictions, and failure incidents; later mutations are refused. */
    public final void dispose() {
        disposed = true;
        restrictions = null;
        visibility = null;
        applicability = null;
        inapplicableReason = null;
        inapplicableReasonSupplier = null;
        inapplicableTypedReasonSupplier = null;
        if (listeners != null) listeners.clear();
        SettingFailure.unregister(this);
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
