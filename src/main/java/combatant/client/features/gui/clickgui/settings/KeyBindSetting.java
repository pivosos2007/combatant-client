/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

import combatant.client.config.values.ActionBind;
import combatant.client.config.values.BindMode;
import combatant.client.config.values.KeyBindValue;
import combatant.client.features.gui.clickgui.sound.GuiSound;

/**
 * Presentation-only bind row. All registry sync lives in ActionBind;
 * this presenter only renders and forwards capture results into the value.
 */
public class KeyBindSetting extends Setting {

    private final ActionBind bind;
    private final BindMode displayMode;
    private final boolean moduleToggle;
    private final UiState ui = new UiState();

    public KeyBindSetting(KeyBindValue value) {
        this(value.getName(), new ActionBind(value, BindMode.PRESS), null, false);
    }

    public KeyBindSetting(String id, KeyBindValue value, BindMode mode) {
        this(id, new ActionBind(value, mode), mode, false);
    }

    public KeyBindSetting(String id, ActionBind bind) {
        this(id, bind, bind.mode(), false);
    }

    public KeyBindSetting(String id, ActionBind bind, BindMode displayMode, boolean moduleToggle) {
        super(id, bind.value());
        this.bind = bind;
        this.displayMode = displayMode;
        this.moduleToggle = moduleToggle;
    }

    public ActionBind bind() { return bind; }
    public KeyBindValue getValue() { return bind.value(); }
    public String get() { return bind.get(); }
    public BindMode mode() { return displayMode; }
    UiState ui() { return ui; }

    public combatant.client.config.model.MutationResult setKeyByName(String name) {
        return bind.set(name);
    }

    @Override
    public String getTranslationKey() {
        return moduleToggle ? "setting.module.bind" : super.getTranslationKey();
    }

    @Override
    protected String getTranslationId() {
        return bind.value().getName();
    }

    @Override
    public Object save() {
        return bind.value().toJson();
    }

    @Override
    public void load(Object o) {
        bind.value().fromJson(o);
    }

    @Override
    public void refreshFromValue() {
        // ActionBind subscription syncs the registry; nothing to do here.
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
        boolean wasBound = !bind.value().isNone();
        combatant.client.config.model.MutationResult result;
        if (comboString == null || comboString.equalsIgnoreCase("NONE")) {
            result = bind.set("NONE");
            if (result.isApplied()) GuiSound.BINDING_NULL.feedback();
        } else {
            result = bind.set(comboString);
            if (result.isApplied()) {
                if (wasBound) {
                    GuiSound.BIND_RESET.feedback();
                } else {
                    GuiSound.BINDING.feedback();
                }
            }
        }

        ui.waiting = false;
        if (result.isApplied() && getParent() != null) getParent().saveConfig();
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
