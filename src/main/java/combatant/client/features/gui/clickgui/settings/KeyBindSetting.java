/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

import combatant.client.config.values.KeyBindValue;
import combatant.client.features.gui.clickgui.sound.GuiSound;

/**
 * Presentation widget for a module's primary toggle {@link KeyBindValue}.
 * Input registry synchronization is owned by {@link combatant.client.input.ActionBinding},
 * not by this GUI setting widget.
 */
public class KeyBindSetting extends Setting {

    private final KeyBindValue value;
    private final UiState ui = new UiState();

    public KeyBindSetting(KeyBindValue value) {
        super(value.getName(), value);
        this.value = value;
    }

    public KeyBindValue getValue() {
        return value;
    }

    UiState ui() {
        return ui;
    }

    public void setKeyByName(String name) {
        value.set(name == null ? "NONE" : name);
    }

    @Override
    public String getTranslationKey() {
        return "setting.module.bind";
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

    public void onKeySelected(String comboString) {
        boolean wasBound = !value.isNone();

        if (comboString == null || comboString.equalsIgnoreCase("NONE")) {
            value.clear();
            GuiSound.BINDING_NULL.feedback();
        } else {
            value.set(comboString);
            if (wasBound) {
                GuiSound.BIND_RESET.feedback();
            } else {
                GuiSound.BINDING.feedback();
            }
        }

        ui.waiting = false;
        if (getParent() != null) getParent().saveConfig();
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
        float layoutBoxY = 0f;
        float layoutRowH = 46f;
        float layoutBoxW = 36f;
        float layoutTextW = 0f;
    }
}
