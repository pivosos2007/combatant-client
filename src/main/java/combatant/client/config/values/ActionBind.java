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
import combatant.client.input.InputScope;
import combatant.client.util.logging.DebugLog;

import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * One owned input action: a validated chord value synced into an
 * InputBindingRegistry under an owner-scoped id. The sync subscription is
 * held for the bind lifetime; detach() unsubscribes and unbinds only this id.
 */
public final class ActionBind implements AutoCloseable {

    private final KeyBindValue value;
    private final BindMode mode;
    private BooleanSupplier executionGate;
    private String hudLabel;
    private String hudIcon;
    private BooleanSupplier hudToggleState;

    private InputBindingRegistry registry;
    private String bindingId;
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
        return this;
    }

    public ActionBind withExecutionGate(BooleanSupplier gate) {
        this.executionGate = gate;
        return this;
    }

    public boolean hasExecutionGate() {
        return executionGate != null;
    }

    public boolean isAttached() {
        return registry != null;
    }

    public synchronized MutationResult attach(InputBindingRegistry registry, String bindingId) {
        Objects.requireNonNull(registry, "registry");
        Objects.requireNonNull(bindingId, "bindingId");
        if (this.registry != null) {
            if (this.registry == registry && bindingId.equals(this.bindingId)) {
                return MutationResult.unchanged();
            }
            throw new IllegalStateException("ActionBind already attached to " + this.bindingId);
        }
        if (!registry.replaceOwned(this, bindingId, value.chord())) {
            DebugLog.info("[ActionBind] Binding id owned by another bind: %s", bindingId);
            return MutationResult.prohibited(Reason.of("bind.owned_by_another", bindingId));
        }
        this.registry = registry;
        this.bindingId = bindingId;
        value.installCommitGuard(candidate -> {
            InputBindingRegistry r = this.registry;
            String id = this.bindingId;
            if (r == null || id == null) return true;
            if (candidate.equals(value.get())) return true;
            return r.canReplaceOwned(this, id);
        });
        try {
            this.subscription = value.subscribeRequired(revision -> sync());
        } catch (RuntimeException ex) {
            this.registry = null;
            this.bindingId = null;
            value.installCommitGuard(null);
            registry.unbindOwned(this, bindingId);
            throw ex;
        }
        return MutationResult.applied();
    }

    @Override
    public synchronized void close() {
        detach();
    }

    public synchronized void detach() {
        if (registry == null) return;
        InputBindingRegistry owner = registry;
        String id = bindingId;
        registry = null;
        bindingId = null;
        AutoCloseable sub = subscription;
        subscription = null;
        if (sub != null) {
            try { sub.close(); } catch (Exception ignored) { }
        }
        value.installCommitGuard(null);
        owner.unbindOwned(this, id);
    }

    private void sync() {
        InputBindingRegistry r = registry;
        if (r == null) return;
        if (!r.replaceOwned(this, bindingId, value.chord())) {
            throw new IllegalStateException("Binding id owned by another bind: " + bindingId);
        }
    }

    public KeyBindValue value() { return value; }
    public BindMode mode() { return mode; }
    public String bindingId() { return bindingId != null ? bindingId : value.getName(); }
    public String actionId() { return value.getName(); }
    public String get() { return value.get(); }
    public String getName() { return value.getName(); }
    public boolean isNone() { return value.isNone(); }

    public ActionBind visibleWhen(BooleanSupplier condition) {
        value.visibleWhen(condition);
        return this;
    }

    public MutationResult set(String chord) {
        InputBindingRegistry r = registry;
        String id = bindingId;
        if (r != null) {
            if (id == null || !r.canReplaceOwned(this, id)) {
                String canonical = null;
                try {
                    canonical = KeyBindValue.canonical(chord);
                } catch (IllegalArgumentException ignored) {
                }
                if (canonical == null || !canonical.equals(value.get())) {
                    return MutationResult.prohibited(Reason.of("bind.owned_by_another", id == null ? getName() : id));
                }
            }
        }
        return value.set(chord);
    }

    public boolean isPressedOnce() {
        InputBindingRegistry r = registry;
        if (r == null || bindingId == null) return false;
        if (!gateAllows()) {
            r.discardPendingOwned(this, bindingId, InputScope.GAME);
            return false;
        }
        return r.consumePressOwned(this, bindingId, InputScope.GAME);
    }

    /** PRESS edge which remains active while a Minecraft Screen is open. */
    public boolean isPressedAllowScreen() {
        InputBindingRegistry r = registry;
        if (r == null || bindingId == null) return false;
        if (!gateAllows()) {
            r.discardPendingOwned(this, bindingId, InputScope.GLOBAL);
            return false;
        }
        return r.consumePressOwned(this, bindingId, InputScope.GLOBAL);
    }

    public boolean isHeld() {
        InputBindingRegistry r = registry;
        if (r == null || bindingId == null || !gateAllows()) return false;
        return r.isHeldOwned(this, bindingId, InputScope.GAME);
    }

    public boolean isHeldAllowScreen() {
        InputBindingRegistry r = registry;
        if (r == null || bindingId == null || !gateAllows()) return false;
        return r.isHeldOwned(this, bindingId, InputScope.GLOBAL);
    }

    public boolean isHeldForHud() {
        InputBindingRegistry r = registry;
        if (r == null || bindingId == null) return false;
        return r.isHeldOwnedPhysical(this, bindingId);
    }

    private boolean gateAllows() {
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
        } catch (Throwable ignored) {
            return false;
        }
    }
}
