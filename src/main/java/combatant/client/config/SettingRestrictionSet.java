/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import combatant.client.runtime.error.ErrorHandler;
import combatant.client.runtime.error.FailureIsolation;
import combatant.client.runtime.error.FailureRegistry;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Composable, fail-closed restriction rules for a setting or group member.
 * Visibility, editability, and applicability are evaluated independently in declaration order.
 * Any evaluation exception reports a model-scoped failure and blocks the affected operation.
 */
public final class SettingRestrictionSet {

    private static final ThreadLocal<Set<SettingRestrictionSet>> ACTIVE_EVALUATIONS =
            ThreadLocal.withInitial(() -> Collections.newSetFromMap(new IdentityHashMap<>()));

    private record Rule(BooleanSupplier condition, Supplier<SettingReason> reason) { }

    private final List<BooleanSupplier> visibilityRules = new ArrayList<>();
    private final List<Rule> editProhibitions = new ArrayList<>();
    private final List<Rule> inapplicabilityRules = new ArrayList<>();

    public void addVisibility(BooleanSupplier visiblePredicate) {
        Objects.requireNonNull(visiblePredicate, "visiblePredicate");
        visibilityRules.add(visiblePredicate);
    }

    public void addEditProhibition(BooleanSupplier prohibitedPredicate, Supplier<SettingReason> reasonSupplier) {
        Objects.requireNonNull(prohibitedPredicate, "prohibitedPredicate");
        Objects.requireNonNull(reasonSupplier, "reasonSupplier");
        editProhibitions.add(new Rule(prohibitedPredicate, reasonSupplier));
    }

    public void addInapplicability(BooleanSupplier inapplicablePredicate, Supplier<SettingReason> reasonSupplier) {
        Objects.requireNonNull(inapplicablePredicate, "inapplicablePredicate");
        Objects.requireNonNull(reasonSupplier, "reasonSupplier");
        inapplicabilityRules.add(new Rule(inapplicablePredicate, reasonSupplier));
    }

    public boolean hasVisibilityRules() {
        return !visibilityRules.isEmpty();
    }

    public boolean hasEditRestrictions() {
        return !editProhibitions.isEmpty();
    }

    public boolean hasApplicabilityRules() {
        return !inapplicabilityRules.isEmpty();
    }

    /**
     * Evaluates visibility, editability, applicability, and operational health for {@code modelKey}.
     * Never fails open on predicate or reason-provider exceptions.
     */
    public SettingStatus evaluate(Object modelKey, String ownerName, String settingId) {
        Objects.requireNonNull(modelKey, "modelKey");
        FailureRegistry.Failure existing = ErrorHandler.failure(modelKey);
        if (existing != null && !ErrorHandler.canRun(modelKey)) {
            SettingReason blocked = SettingReason.quarantined(existing.id());
            return new SettingStatus(
                    true,
                    false,
                    List.of(blocked),
                    false,
                    List.of(blocked),
                    existing.state(),
                    existing.id());
        }

        Set<SettingRestrictionSet> active = ACTIVE_EVALUATIONS.get();
        if (!active.add(this)) {
            IllegalStateException cycle = new IllegalStateException(
                    "Cyclic restriction dependency detected for setting '" + settingId + "'");
            return failClosed(modelKey, ownerName, settingId, "restriction cycle", cycle);
        }

        try {
            boolean visible = true;
            for (BooleanSupplier rule : visibilityRules) {
                if (!rule.getAsBoolean()) {
                    visible = false;
                    break;
                }
                if (!ErrorHandler.canRun(modelKey)) {
                    return blockedFromActiveFailure(modelKey);
                }
            }
            if (!ErrorHandler.canRun(modelKey)) {
                return blockedFromActiveFailure(modelKey);
            }

            List<SettingReason> editRefusals = evaluateRules(editProhibitions, modelKey, ownerName, settingId, "editability");
            if (editRefusals == null) {
                return blockedFromActiveFailure(modelKey);
            }

            List<SettingReason> inapplicabilityReasons = evaluateRules(inapplicabilityRules, modelKey, ownerName, settingId, "applicability");
            if (inapplicabilityReasons == null) {
                return blockedFromActiveFailure(modelKey);
            }

            FailureRegistry.Failure current = ErrorHandler.failure(modelKey);
            FailureRegistry.State health = current == null ? FailureRegistry.State.HEALTHY : current.state();
            Long incidentId = current == null ? null : current.id();
            return new SettingStatus(
                    visible,
                    editRefusals.isEmpty(),
                    editRefusals,
                    inapplicabilityReasons.isEmpty(),
                    inapplicabilityReasons,
                    health,
                    incidentId);
        } catch (RuntimeException e) {
            return failClosed(modelKey, ownerName, settingId, "visibility", e);
        } finally {
            active.remove(this);
        }
    }

    /**
     * Checks whether an edit is permitted under {@code policy}.
     * Under {@link MutationPolicy#PERSISTENCE_LOAD}, temporary runtime edit restrictions are not applied;
     * callers still enforce structural validation separately.
     */
    public MutationResult checkEdit(Object modelKey, String ownerName, String settingId, MutationPolicy policy) {
        Objects.requireNonNull(policy, "policy");
        if (policy == MutationPolicy.PERSISTENCE_LOAD) {
            return MutationResult.applied();
        }
        SettingStatus status = evaluate(modelKey, ownerName, settingId);
        if (status.isBlockedByFailure()) {
            long incident = status.incidentId() == null ? -1L : status.incidentId();
            SettingReason reason = status.primaryEditRefusal() != null
                    ? status.primaryEditRefusal()
                    : SettingReason.quarantined(incident);
            return MutationResult.failed(reason, incident);
        }
        if (!status.editable()) {
            return MutationResult.prohibited(status.primaryEditRefusal());
        }
        return MutationResult.applied();
    }

    private List<SettingReason> evaluateRules(List<Rule> rules,
                                              Object modelKey,
                                              String ownerName,
                                              String settingId,
                                              String phase) {
        if (rules.isEmpty()) {
            return List.of();
        }
        List<SettingReason> reasons = new ArrayList<>();
        for (Rule rule : rules) {
            boolean triggered;
            try {
                triggered = rule.condition().getAsBoolean();
            } catch (RuntimeException e) {
                FailureIsolation.reportSettingModel(modelKey, ownerName, settingId, phase, e);
                return null;
            }
            if (!triggered) {
                continue;
            }
            SettingReason reason;
            try {
                reason = rule.reason().get();
            } catch (RuntimeException e) {
                FailureIsolation.reportSettingModel(modelKey, ownerName, settingId, phase + " reason", e);
                return null;
            }
            reasons.add(reason != null ? reason : SettingReason.invalidReasonProvider());
        }
        return reasons;
    }

    private static SettingStatus failClosed(Object modelKey,
                                            String ownerName,
                                            String settingId,
                                            String phase,
                                            RuntimeException cause) {
        FailureRegistry.Failure failure = FailureIsolation.reportSettingModel(
                modelKey, ownerName, settingId, phase, cause);
        SettingReason reason = SettingReason.evaluationFailed(failure.id());
        return new SettingStatus(
                true,
                false,
                List.of(reason),
                false,
                List.of(reason),
                failure.state(),
                failure.id());
    }

    private static SettingStatus blockedFromActiveFailure(Object modelKey) {
        FailureRegistry.Failure failure = ErrorHandler.failure(modelKey);
        long id = failure == null ? -1L : failure.id();
        FailureRegistry.State state = failure == null ? FailureRegistry.State.QUARANTINED : failure.state();
        SettingReason reason = SettingReason.evaluationFailed(id);
        return new SettingStatus(true, false, List.of(reason), false, List.of(reason), state, failure == null ? null : id);
    }
}
