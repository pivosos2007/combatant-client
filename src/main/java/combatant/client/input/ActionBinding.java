/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.input;

import combatant.client.config.values.BindMode;
import combatant.client.config.values.KeyBindValue;

import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * Lifecycle-owned binding connecting a persisted {@link KeyBindValue} to an atomic
 * {@link InputBindingRegistry.BindingHandle}. Any change to the underlying value
 * (from config load, profile apply, command, or GUI capture) updates the input
 * registry automatically without GUI widget side effects.
 */
public final class ActionBinding implements AutoCloseable {

    private final String id;
    private final KeyBindValue value;
    private final BindMode mode;
    private final InputBindingRegistry.BindingHandle handle;
    private final AutoCloseable subscription;

    private String hudIcon;
    private String hudLabel;
    private BooleanSupplier hudToggleState;

    private ActionBinding(String id, KeyBindValue value, BindMode mode, InputBindingRegistry registry, String debugId) {
        this.id = Objects.requireNonNull(id, "id");
        this.value = Objects.requireNonNull(value, "value");
        this.mode = mode == null ? BindMode.PRESS : mode;
        this.handle = Objects.requireNonNull(registry, "registry").register(debugId, value.chord());
        this.subscription = value.subscribe(rev -> this.handle.replace(this.value.chord()));
    }

    public static ActionBinding of(String id, KeyBindValue value, BindMode mode) {
        return new ActionBinding(id, value, mode, CombatantInput.bindings(), id);
    }

    public static ActionBinding of(String id, KeyBindValue value, BindMode mode, String debugId) {
        return new ActionBinding(id, value, mode, CombatantInput.bindings(), debugId);
    }

    public static ActionBinding of(String id, KeyBindValue value, BindMode mode, InputBindingRegistry registry) {
        return new ActionBinding(id, value, mode, registry, id);
    }

    public String id() {
        return id;
    }

    public String getActionId() {
        return value.getName();
    }

    public KeyBindValue value() {
        return value;
    }

    public BindMode mode() {
        return mode;
    }

    public InputChord chord() {
        return value.chord();
    }

    public String get() {
        return value.get();
    }

    public boolean isNone() {
        return value.isNone();
    }

    public void set(String keyName) {
        value.set(keyName == null ? "NONE" : keyName);
    }

    public void setChord(InputChord chord) {
        value.setChord(chord);
    }

    public void setActive(boolean active) {
        handle.setActive(active);
    }

    public boolean isActive() {
        return handle.isActive();
    }

    public boolean consumePress(InputScope scope) {
        return handle.consumePress(scope);
    }

    public boolean isPressed() {
        return handle.consumePress(InputScope.GAME);
    }

    /**
     * PRESS edge which remains active while a Minecraft Screen is open.
     * Intended for UI/HUD actions such as BetterChat controls.
     */
    public boolean isPressedAllowScreen() {
        return handle.consumePress(InputScope.GLOBAL);
    }

    public boolean isHeld(InputScope scope) {
        return handle.isHeld(scope);
    }

    public boolean isHeld() {
        return handle.isHeld(InputScope.GAME);
    }

    public boolean isHeldForHud() {
        return handle.isHeld(InputScope.GLOBAL);
    }

    public String getHudLabel() {
        return hudLabel;
    }

    public String getHudIcon() {
        return hudIcon;
    }

    public ActionBinding hudIcon(String icon) {
        this.hudIcon = icon == null || icon.isBlank() ? null : icon.trim();
        return this;
    }

    public ActionBinding hudSvg(String svgName) {
        return hudIcon(svgName);
    }

    public ActionBinding hudLabel(String label) {
        this.hudLabel = label == null || label.isBlank() ? null : label.trim();
        return this;
    }

    public ActionBinding hud(String label, String icon) {
        return hudLabel(label).hudSvg(icon);
    }

    public ActionBinding hudToggle(BooleanSupplier activeState) {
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

    @Override
    public void close() {
        try {
            subscription.close();
        } catch (Exception ignored) {
        }
        handle.close();
    }
}
