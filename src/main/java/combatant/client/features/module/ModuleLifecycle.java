/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module;

import combatant.client.addon.ModuleExtensionManager;
import combatant.client.config.model.MutationResult;
import combatant.client.config.model.Reason;
import combatant.client.runtime.RuntimeGate;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.runtime.error.FailureIsolation;
import net.minecraft.client.Minecraft;

/** Owns module activation state, transition ordering and lifecycle failure cleanup. */
final class ModuleLifecycle {
    private final Module module;
    private volatile boolean enabled;
    private ModuleActivationSource activationSource = ModuleActivationSource.NONE;
    private boolean failureCleanupAttempted;
    private boolean failureCleanupInProgress;
    private boolean transitionInProgress;

    ModuleLifecycle(Module module) {
        this.module = module;
    }

    boolean isEnabled() {
        return enabled;
    }

    ModuleActivationSource activationSource() {
        return activationSource;
    }

    MutationResult toggle(ModuleActivationSource source) {
        return setEnabled(!enabled, source);
    }

    MutationResult setEnabled(boolean state, ModuleActivationSource source) {
        return transition(state, source, true, true, true);
    }

    MutationResult setRuntimeEnabledTransient(boolean state) {
        return transition(state, ModuleActivationSource.NONE, false, false, false);
    }

    MutationResult applyConfiguredState(boolean configuredEnabled, ModuleActivationSource configuredSource,
                                        boolean enforceRuntimeGate) {
        return transition(configuredEnabled, configuredSource, false, true, enforceRuntimeGate);
    }

    private MutationResult transition(boolean state, ModuleActivationSource source, boolean persist,
                                      boolean assignSource, boolean enforceRuntimeGate) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && !mc.isSameThread()) {
            return MutationResult.prohibited(Reason.of("module.transition_off_thread"));
        }
        if (state) {
            if (!ErrorHandler.canRun(module)) {
                return MutationResult.prohibited(Reason.of("module.blocked"));
            }
            Reason unavailable = module.availabilityReason();
            if (unavailable != null) {
                return MutationResult.prohibited(unavailable);
            }
        }
        if ((persist || enforceRuntimeGate) && state && !RuntimeGate.canRunModules()
                && !(module instanceof RuntimeControlModule)) {
            return MutationResult.prohibited(Reason.of("module.runtime_unavailable"));
        }
        ModuleActivationSource normalized = normalizeActivationSource(state, source);
        if (enabled == state) {
            if (!persist) {
                if (!assignSource) return MutationResult.unchanged();
                if (!state) module.discardPendingActions();
                if (activationSource == normalized) return MutationResult.unchanged();
                activationSource = normalized;
                return MutationResult.applied();
            }
            if (!state) module.discardPendingActions();
            if (activationSource == normalized
                    && module.configuredEnabled() == enabled
                    && module.configuredActivationSource() == activationSource) {
                return MutationResult.unchanged();
            }
            activationSource = normalized;
            module.persistEnabledState(enabled, activationSource);
            ModulePersistence.save(module);
            return MutationResult.applied();
        }
        if (transitionInProgress) {
            return MutationResult.prohibited(Reason.of("module.transition_reentrant"));
        }
        transitionInProgress = true;
        ModuleActivationSource previousSource = activationSource;
        try {
            if (state) {
                if (!ModuleExtensionManager.beforeEnable(module)) {
                    return MutationResult.prohibited(Reason.of("module.enable_vetoed"));
                }
            } else {
                if (!ModuleExtensionManager.beforeDisable(module)) {
                    return MutationResult.prohibited(Reason.of("module.disable_vetoed"));
                }
            }
            module.discardPendingActions();
            enabled = state;
            if (assignSource) activationSource = normalized;
            if (state) {
                failureCleanupAttempted = false;
                module.onEnable();
                if (!ErrorHandler.canRun(module)) {
                    enabled = false;
                    activationSource = previousSource;
                    return MutationResult.failed(Reason.of("module.enable_failed"), currentIncidentId());
                }
                ModuleExtensionManager.afterEnable(module);
            } else {
                failureCleanupAttempted = true;
                module.onDisable();
                ModuleExtensionManager.afterDisable(module);
            }
        } catch (RuntimeException e) {
            if (state) {
                enabled = false;
                activationSource = previousSource;
                FailureIsolation.reportModule(module, "enable", e, false);
                return MutationResult.failed(Reason.of("module.lifecycle_failed", "enable"), currentIncidentId());
            }
            enabled = false;
            FailureIsolation.reportModule(module, "disable", e, true);
            return MutationResult.failed(Reason.of("module.disable_cleanup_failed"), currentIncidentId());
        } finally {
            transitionInProgress = false;
        }
        if (!ErrorHandler.canRun(module)) {
            if (state) {
                enabled = false;
                activationSource = previousSource;
            }
            return MutationResult.failed(Reason.of("module.transition_failed"), currentIncidentId());
        }
        ModuleStateEvents.notifyChanged(module, enabled);
        if (persist) {
            module.persistEnabledState(enabled, activationSource);
            ModulePersistence.save(module);
        }
        return MutationResult.applied();
    }

    void quarantineAfterFailure() {
        if (failureCleanupInProgress) return;
        boolean wasEnabled = enabled;
        module.discardPendingActions();
        enabled = false;
        activationSource = ModuleActivationSource.NONE;
        if (!wasEnabled || failureCleanupAttempted) {
            if (wasEnabled) ModuleStateEvents.notifyChanged(module, false);
            return;
        }
        failureCleanupAttempted = true;
        failureCleanupInProgress = true;
        try {
            module.onDisable();
            ModuleExtensionManager.afterDisable(module);
        } finally {
            failureCleanupInProgress = false;
            ModuleStateEvents.notifyChanged(module, false);
        }
    }

    boolean recoverAfterFailure() {
        if (!ErrorHandler.isRecovering(module)) return false;
        if (enabled) return true;
        setRuntimeEnabledTransient(true);
        return enabled && ErrorHandler.canRun(module);
    }

    void applyLoadedActivation(boolean configuredEnabled, ModuleActivationSource configuredSource) {
        applyConfiguredState(configuredEnabled, configuredSource, false);
    }

    private String currentIncidentId() {
        var failure = ErrorHandler.failure(module);
        return failure == null ? null : String.valueOf(failure.id());
    }

    private static ModuleActivationSource normalizeActivationSource(boolean state, ModuleActivationSource source) {
        if (!state) return ModuleActivationSource.NONE;
        return source == null || source == ModuleActivationSource.NONE ? ModuleActivationSource.INTERNAL : source;
    }
}
