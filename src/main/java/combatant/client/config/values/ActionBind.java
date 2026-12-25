/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.model.MutationResult;
import combatant.client.config.model.Reason;
import combatant.client.config.model.SettingFailure;
import combatant.client.input.InputBindingRegistry;
import combatant.client.input.InputChord;
import combatant.client.input.InputScope;
import combatant.client.runtime.RuntimeGate;
import combatant.client.util.logging.DebugLog;

import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * One owned input action: a validated chord value synced into an
 * InputBindingRegistry under an owner-scoped id. The sync subscription is
 * held for the bind lifetime; detach() unsubscribes and unbinds only this id.
 */
public final class ActionBind implements AutoCloseable {

    /** Runtime execution policy governing when this binding may fire. */
    public enum ExecutionPolicy {
        /** Standard feature action: requires {@link RuntimeGate#canRunModules()}. */
        NORMAL,
        /** Runtime control action (e.g. Panic): requires {@link RuntimeGate#canRunRuntimeController()}. */
        RUNTIME_CONTROL,
        /** No runtime-state gate (standalone / test bindings). */
        UNGATED
    }

    private final KeyBindValue value;
    private final BindMode mode;
    private BooleanSupplier executionGate;
    private ExecutionPolicy executionPolicy = ExecutionPolicy.UNGATED;
    private String hudLabel;
    private String hudIcon;
    private BooleanSupplier hudToggleState;

    private InputBindingRegistry registry;
    private InputBindingRegistry.OwnedBinding handle;
    private AutoCloseable subscription;

    public ActionBind(KeyBindValue value, BindMode mode) {
        this(value, mode, null);
    }

    public ActionBind(KeyBindValue value, BindMode mode, BooleanSupplier executionGate) {
        this.value = Objects.requireNonNull(value, "value");
        this.mode = mode == null ? BindMode.PRESS : mode;
        this.executionGate = executionGate;
    }

    public ActionBind ungated() {
        this.executionGate = null;
        this.executionPolicy = ExecutionPolicy.UNGATED;
        return this;
    }

    public ActionBind withExecutionGate(BooleanSupplier gate) {
        this.executionGate = gate;
        return this;
    }

    public ActionBind withExecutionPolicy(ExecutionPolicy policy) {
        this.executionPolicy = Objects.requireNonNull(policy, "policy");
        return this;
    }

    public ExecutionPolicy executionPolicy() {
        return executionPolicy;
    }

    public boolean hasExecutionGate() {
        return executionGate != null || executionPolicy != ExecutionPolicy.UNGATED;
    }

    public boolean isAttached() {
        InputBindingRegistry.OwnedBinding current = handle;
        return current != null && current.isAttached();
    }

    public synchronized MutationResult attach(InputBindingRegistry registry, String bindingId) {
        Objects.requireNonNull(registry, "registry");
        Objects.requireNonNull(bindingId, "bindingId");
        if (this.handle != null) {
            if (this.registry == registry && bindingId.equals(this.handle.id())) {
                return MutationResult.unchanged();
            }
            throw new IllegalStateException("ActionBind already attached to " + this.handle.id());
        }
        InputBindingRegistry.OwnedBinding acquired = registry.registerOwned(this, bindingId, value.get());
        if (acquired == null) {
            DebugLog.info("[ActionBind] Binding id owned by another bind: %s", bindingId);
            return MutationResult.prohibited(Reason.of("bind.owned_by_another", bindingId));
        }
        this.registry = registry;
        this.handle = acquired;
        value.installCommitGuard(candidate -> {
            InputBindingRegistry.OwnedBinding current = this.handle;
            if (current == null) return true;
            if (candidate.equals(value.get())) return true;
            return current.isAttached();
        });
        try {
            this.subscription = value.subscribeRequired(revision -> sync());
        } catch (RuntimeException ex) {
            this.registry = null;
            this.handle = null;
            value.installCommitGuard(null);
            acquired.close();
            throw ex;
        }
        return MutationResult.applied();
    }

    @Override
    public synchronized void close() {
        detach();
    }

    public synchronized void detach() {
        InputBindingRegistry.OwnedBinding current = handle;
        if (current == null) return;
        registry = null;
        handle = null;
        AutoCloseable sub = subscription;
        subscription = null;
        if (sub != null) {
            try { sub.close(); } catch (Exception ignored) { }
        }
        value.installCommitGuard(null);
        current.close();
    }

    private void sync() {
        InputBindingRegistry.OwnedBinding current = handle;
        if (current == null) return;
        if (!current.replace(value.get())) {
            throw new IllegalStateException("Binding id owned by another bind: " + current.id());
        }
    }

    public KeyBindValue value() { return value; }
    public BindMode mode() { return mode; }
    public String bindingId() {
        InputBindingRegistry.OwnedBinding current = handle;
        return current != null ? current.id() : value.getName();
    }
    public String actionId() { return value.getName(); }
    public InputChord chord() { return value.get(); }
    public String serialized() { return value.serialized(); }
    public String getName() { return value.getName(); }
    public boolean isNone() { return value.isNone(); }

    public ActionBind visibleWhen(BooleanSupplier condition) {
        value.visibleWhen(condition);
        return this;
    }

    public MutationResult set(InputChord chord) {
        InputBindingRegistry.OwnedBinding current = handle;
        if (chord != null && current != null && !current.isAttached()) {
            InputChord canonical = null;
            try {
                canonical = KeyBindValue.canonical(chord);
            } catch (RuntimeException ignored) {
            }
            if (canonical == null || !canonical.equals(value.get())) {
                return MutationResult.prohibited(Reason.of("bind.owned_by_another", current.id()));
            }
        }
        return value.set(chord);
    }

    public boolean isPressedOnce() {
        InputBindingRegistry.OwnedBinding current = handle;
        if (current == null) return false;
        if (!gateAllows()) {
            current.discardPending(InputScope.GAME);
            return false;
        }
        return current.consumePress(InputScope.GAME);
    }

    /** PRESS edge which remains active while a Minecraft Screen is open. */
    public boolean isPressedAllowScreen() {
        InputBindingRegistry.OwnedBinding current = handle;
        if (current == null) return false;
        if (!gateAllows()) {
            current.discardPending(InputScope.GLOBAL);
            return false;
        }
        return current.consumePress(InputScope.GLOBAL);
    }

    public boolean isHeld() {
        InputBindingRegistry.OwnedBinding current = handle;
        if (current == null || !gateAllows()) return false;
        return current.isHeld(InputScope.GAME);
    }

    public boolean isHeldAllowScreen() {
        InputBindingRegistry.OwnedBinding current = handle;
        if (current == null || !gateAllows()) return false;
        return current.isHeld(InputScope.GLOBAL);
    }

    public boolean isHeldForHud() {
        InputBindingRegistry.OwnedBinding current = handle;
        if (current == null) return false;
        return current.isPhysicallyHeld();
    }

    /** Drops queued presses for both input scopes without changing registration or chord. */
    public void discardPending() {
        InputBindingRegistry.OwnedBinding current = handle;
        if (current == null) return;
        current.discardPending(InputScope.GAME);
        current.discardPending(InputScope.GLOBAL);
    }

    private boolean gateAllows() {
        boolean policyAllows = switch (executionPolicy) {
            case NORMAL -> RuntimeGate.canRunModules();
            case RUNTIME_CONTROL -> RuntimeGate.canRunRuntimeController();
            case UNGATED -> true;
        };
        if (!policyAllows) return false;
        BooleanSupplier gate = executionGate;
        if (gate == null) return true;
        try {
            return gate.getAsBoolean();
        } catch (RuntimeException e) {
            SettingFailure.report(value, "gate", e);
            return false;
        }
    }

    public String getHudLabel() { return hudLabel; }
    public String getHudIcon() { return hudIcon; }

    public ActionBind hudIcon(String icon) {
        this.hudIcon = icon == null || icon.isBlank() ? null : icon.trim();
        return this;
    }

    public ActionBind hudSvg(String svgName) {
        return hudIcon(svgName);
    }

    public ActionBind hudLabel(String label) {
        this.hudLabel = label == null || label.isBlank() ? null : label.trim();
        return this;
    }

    public ActionBind hud(String label, String icon) {
        return hudLabel(label).hudSvg(icon);
    }

    public ActionBind hudToggle(BooleanSupplier activeState) {
        this.hudToggleState = activeState;
        return this;
    }

    public boolean isHudToggle() {
        return hudToggleState != null;
    }

    public boolean isHudToggleActive() {
        if (hudToggleState == null) return false;
        try {
            return hudToggleState.getAsBoolean();
        } catch (RuntimeException failure) {
            DebugLog.error("HUD toggle state supplier failed", failure);
            return false;
        }
    }
}
