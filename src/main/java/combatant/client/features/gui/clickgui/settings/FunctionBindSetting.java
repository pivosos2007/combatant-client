/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

import combatant.client.config.values.BindMode;
import combatant.client.config.values.KeyBindValue;
import combatant.client.features.gui.clickgui.sound.GuiSound;

/**
 * Presentation widget for a module or HUD action {@link KeyBindValue}.
 * Input registry synchronization and press/hold queries are owned by
 * {@link combatant.client.input.ActionBinding}, not by this GUI setting widget.
 */
public class FunctionBindSetting extends Setting {

    private final KeyBindValue value;
    private final BindMode mode;
    private final UiState ui = new UiState();

    public FunctionBindSetting(String id, KeyBindValue value, BindMode mode) {
        super("Function: " + id, value);
        this.value = value;
        this.mode = mode == null ? BindMode.PRESS : mode;
    }

    public String get() {
        return value.get();
    }

    public void set(String keyName) {
        value.set(keyName == null ? "NONE" : keyName);
    }

    BindMode mode() {
        return mode;
    }

    public BindMode getMode() {
        return mode;
    }

    public String getActionId() {
        return value != null ? value.getName() : getId();
    }

    UiState ui() {
        return ui;
    }

    @Override
    public Object save() {
        return value.toJson();
    }

    @Override
    public void load(Object o) {
        value.fromJson(o);
    }

    @Override
    public void render(float x, float y, float w, float mx, float my) {
        SettingRendererBridge.render(this, x, y, w, mx, my);
    }

    @Override
    public void mouseClicked(double mx, double my, int b) {
        SettingRendererBridge.mouseClicked(this, mx, my, b);
    }

    @Override
    public float getHeight() {
        return SettingRendererBridge.getHeight(this);
    }

    public void onKeySelected(String combo) {
        boolean wasBound = !value.isNone();
        if (combo == null || combo.equalsIgnoreCase("NONE")) {
            value.clear();
            GuiSound.BINDING_NULL.feedback();
        } else {
            value.set(combo);
            if (wasBound) {
                GuiSound.BIND_RESET.feedback();
            } else {
                GuiSound.BINDING.feedback();
            }
        }
        ui.waiting = false;
        if (getParent() != null) getParent().saveConfig();
    }

    @Override
    protected String getTranslationId() {
        return value != null ? value.getName() : super.getTranslationId();
    }

    static final class UiState {
        float lastX;
        float lastY;
        boolean waiting = false;
        float lastW;
        float lastH;
        float lastBx, lastBy, lastBw, lastBh;
        float hoverAnim = 0f;
        float waitAnim = 0f;
        float layoutW = Float.NaN;
        String layoutLabel = null;
        String layoutDisplay = null;
        String[] layoutLines = new String[]{""};
        float layoutLineH = 0f;
        float layoutLabelY = 0f;
        float layoutMarkerY = 0f;
        float layoutBoxY = 0f;
        float layoutRowH = 54f;
        float layoutBoxW = 36f;
        float layoutTextW = 0f;
    }
}
