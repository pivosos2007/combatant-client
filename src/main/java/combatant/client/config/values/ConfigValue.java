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
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.runtime.error.FailureBoundary;
import combatant.client.runtime.error.FailureRegistry.Failure;
import combatant.client.util.logging.DebugLog;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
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

    private record VisibilityRule(BooleanSupplier condition, Reason hiddenReason) { }

    private record ApplicabilityRule(BooleanSupplier applicable, Reason fixedReason,
                                      Supplier<Reason> dynamicReason) { }

    private record VisibilityState(boolean visible, Reason hiddenReason) { }

    private record ApplicabilityState(boolean applicable, Reason inapplicableReason) { }

    private static final VisibilityState VISIBLE = new VisibilityState(true, null);
    private static final ApplicabilityState APPLICABLE = new ApplicabilityState(true, null);
    /** Process-wide mutation marker; readers compare captured values for equality. */
    private static final AtomicLong GLOBAL_REVISION = new AtomicLong();

    private final String name;
    protected T value;
    private final T defaultValue;
    private long revision;
    private CopyOnWriteArrayList<Subscription> listeners;
    private boolean sensitive;
    private List<Restriction> restrictions;
    private List<VisibilityRule> visibilityRules = List.of();
    private List<ApplicabilityRule> applicabilityRules = List.of();
    private SettingOwner owner;
    private volatile Thread ownerThread = Thread.currentThread();
    private boolean disposed;
    private T pendingWriteCandidate;

    public ConfigValue(String name, T def) {
        this.name = name;
        this.value = def;
        this.defaultValue = def;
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

    /** Construction-time default used by reset actions; subclasses backed by external sinks may override. */
    public T getDefault() {
        return defaultValue;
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
        Reason optionRefusal = candidateRefusal(next);
        if (optionRefusal != null) return MutationResult.prohibited(optionRefusal);
        Reason refusal = editRefusal();
        if (refusal != null) return MutationResult.prohibited(refusal);
        T before = get();
        if (matchesCurrentValue(before, next)) return MutationResult.unchanged();
        pendingWriteCandidate = next;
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
        pendingWriteCandidate = null;
        String observerIncident = notifyChanged();
        if (observerIncident != null) {
            return MutationResult.failedAfterMutation(Reason.of("value.observer_failed", name, observerIncident), observerIncident);
        }
        return MutationResult.applied();
    }

    protected T normalizeValue(T candidate) { return Objects.requireNonNull(candidate, name); }

    /** Interactive per-option restriction for selection values; persisted loads do not consult it. */
    protected Reason candidateRefusal(T candidate) { return null; }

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
        pendingWriteCandidate = next;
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
        pendingWriteCandidate = null;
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

    /** Cheap process-wide marker advanced whenever any value publishes a mutation. */
    public static long globalRevision() {
        return GLOBAL_REVISION.get();
    }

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
        GLOBAL_REVISION.incrementAndGet();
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
        Objects.requireNonNull(condition, "condition");
        if (disposed) throw new IllegalStateException("Value disposed: " + name);
        List<VisibilityRule> next = new ArrayList<>(visibilityRules);
        next.add(new VisibilityRule(condition, hiddenReason));
        visibilityRules = List.copyOf(next);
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
        return addApplicability(applicable, inapplicableReason, null);
    }

    /** Availability driven by a fixed typed reason. */
    public final <V extends ConfigValue<T>> V unavailableWhen(BooleanSupplier unavailable, Reason reason) {
        Objects.requireNonNull(unavailable, "unavailable");
        return addApplicability(() -> !unavailable.getAsBoolean(), reason, null);
    }

    /** Availability driven by a typed reason supplier; evaluated only while unavailable and fail-closed. */
    public final <V extends ConfigValue<T>> V unavailableWhen(BooleanSupplier unavailable, Supplier<Reason> reason) {
        Objects.requireNonNull(unavailable, "unavailable");
        Objects.requireNonNull(reason, "reason");
        return addApplicability(() -> !unavailable.getAsBoolean(), null, reason);
    }

    private <V extends ConfigValue<T>> V addApplicability(BooleanSupplier applicable, Reason fixedReason,
                                                           Supplier<Reason> dynamicReason) {
        Objects.requireNonNull(applicable, "applicable");
        if (disposed) throw new IllegalStateException("Value disposed: " + name);
        List<ApplicabilityRule> next = new ArrayList<>(applicabilityRules);
        next.add(new ApplicabilityRule(applicable, fixedReason, dynamicReason));
        applicabilityRules = List.copyOf(next);
        return self();
    }

    /** Fail-closed visibility: a throwing condition hides the value. */
    public final boolean isVisible() {
        return evaluateVisibility().visible();
    }

    /** Single-dimension applicability check without evaluating visibility or edit restrictions. */
    public final boolean isApplicable() {
        return evaluateApplicability().applicable();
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
        return status().blockingReason() == null;
    }

    /** Typed blocking reason (health, then applicability, then edit refusal), or null when editable. */
    public final Reason blockingReason() {
        return status().blockingReason();
    }

    private VisibilityState evaluateVisibility() {
        for (VisibilityRule rule : visibilityRules) {
            final boolean visible;
            try {
                visible = rule.condition().getAsBoolean();
            } catch (RuntimeException ex) {
                FailureBoundary.requireRecoverable(ex);
                String incident = SettingFailure.report(this, "visibility", ex);
                return new VisibilityState(false,
                        Reason.of("value.restriction_failed", name, incident == null ? "" : incident));
            }
            if (!visible) {
                return new VisibilityState(false, rule.hiddenReason() != null
                        ? rule.hiddenReason() : Reason.of("value.hidden", name));
            }
        }
        return VISIBLE;
    }

    private ApplicabilityState evaluateApplicability() {
        for (ApplicabilityRule rule : applicabilityRules) {
            final boolean applicable;
            try {
                applicable = rule.applicable().getAsBoolean();
            } catch (RuntimeException ex) {
                FailureBoundary.requireRecoverable(ex);
                String incident = SettingFailure.report(this, "applicability", ex);
                return new ApplicabilityState(false,
                        Reason.of("value.restriction_failed", name, incident == null ? "" : incident));
            }
            if (!applicable) {
                return new ApplicabilityState(false, resolveInapplicableReason(rule, true));
            }
        }
        return APPLICABLE;
    }

    private Reason resolveInapplicableReason(ApplicabilityRule rule, boolean reportFailure) {
        if (rule.dynamicReason() != null) {
            try {
                Reason supplied = rule.dynamicReason().get();
                return supplied != null ? supplied : Reason.of("value.not_applicable", name);
            } catch (RuntimeException ex) {
                FailureBoundary.requireRecoverable(ex);
                if (reportFailure) {
                    String incident = SettingFailure.report(this, "applicability", ex);
                    return Reason.of("value.restriction_failed", name, incident == null ? "" : incident);
                }
                throw ex;
            }
        }
        return rule.fixedReason() != null ? rule.fixedReason() : Reason.of("value.not_applicable", name);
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
        VisibilityState visibility = evaluateVisibility();
        ApplicabilityState applicability = evaluateApplicability();
        Reason refusal = editRefusalReason();
        return SettingStatus.of(visibility.visible(), visibility.hiddenReason(), refusal == null, refusal,
                applicability.applicable(), applicability.inapplicableReason(),
                SettingFailure.health(this), SettingFailure.healthReason(this));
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
        Failure failure = ErrorHandler.failure(this);
        String failedPhase = failure == null ? null : failure.phase();
        if (pendingWriteCandidate == null && ("write".equals(failedPhase) || "normalize".equals(failedPhase))) {
            return false;
        }
        for (VisibilityRule rule : visibilityRules) {
            rule.condition().getAsBoolean();
        }
        for (ApplicabilityRule rule : applicabilityRules) {
            if (!rule.applicable().getAsBoolean()) {
                resolveInapplicableReason(rule, false);
            }
        }
        List<Restriction> active = restrictions;
        if (active != null) {
            for (Restriction restriction : active) {
                restriction.refuse();
            }
        }
        if (pendingWriteCandidate != null) {
            T candidate = pendingWriteCandidate;
            writeValue(candidate);
            pendingWriteCandidate = null;
            String incident = notifyChanged();
            if (incident != null) {
                throw new IllegalStateException("Recovered observer failed: " + incident);
            }
            return true;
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
        visibilityRules = List.of();
        applicabilityRules = List.of();
        pendingWriteCandidate = null;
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
