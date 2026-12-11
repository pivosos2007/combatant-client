/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.model.MutationResult;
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

    public synchronized void attach(InputBindingRegistry registry, String bindingId) {
        if (this.registry != null) return;
        this.registry = Objects.requireNonNull(registry, "registry");
        this.bindingId = Objects.requireNonNull(bindingId, "bindingId");
        this.subscription = value.subscribe(revision -> sync());
        sync();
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
        owner.unbindOwned(this, id);
    }

    private void sync() {
        InputBindingRegistry r = registry;
        if (r == null) return;
        boolean ok = r.replaceOwned(this, bindingId, value.chord());
        if (!ok) {
            DebugLog.info("[ActionBind] Binding id owned by another bind: %s", bindingId);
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
        return value.set(chord);
    }

    public boolean isPressedOnce() {
        return gateAllows() && registry != null
                && registry.consumePress(bindingId, InputScope.GAME);
    }

    /** PRESS edge which remains active while a Minecraft Screen is open. */
    public boolean isPressedAllowScreen() {
        return registry != null && registry.consumePress(bindingId, InputScope.GLOBAL);
    }

    public boolean isHeld() {
        return gateAllows() && registry != null
                && registry.isHeld(bindingId, InputScope.GAME);
    }

    public boolean isHeldAllowScreen() {
        return registry != null && registry.isHeld(bindingId, InputScope.GLOBAL);
    }

    public boolean isHeldForHud() {
        return isHeldAllowScreen();
    }

    private boolean gateAllows() {
        BooleanSupplier gate = executionGate;
        return gate == null || gate.getAsBoolean();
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
