/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

import combatant.client.config.values.PickerMode;

import combatant.client.config.values.FlagSetValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.SetValue;
import combatant.client.features.gui.clickgui.ClickGuiRenderer;
import combatant.client.util.combat.protocol.CombatProtocolHeuristicSource;

/**
 * Compact Edit entry backed by per-module source toggles. The actual regex
 * editor is a dedicated screen and stores its shared rules separately.
 */
// TODO: Expose existing heuristic source settings through a reusable editor action and bound selection controls; keep protocol evaluation and serialization outside the view. + Redesign visually
public final class ProtocolHeuristicsSetting extends TextListSetting {
    private final FlagSetValue<?> sources;

    public ProtocolHeuristicsSetting(String name, FlagSetValue<?> sources) {
        super(name, new SetValue(name + "_editor_placeholder"), PickerMode.TEXT);
        this.sources = sources;
    }

    public FlagSetValue<?> sources() {
        return sources;
    }

    public boolean sourceEnabled(CombatProtocolHeuristicSource source) {
        if (sources == null || source == null) return false;
        for (var option : sources.options()) {
            if (option.id().equals(source.key())) return option.selected();
        }
        return false;
    }

    public void setSourceEnabled(CombatProtocolHeuristicSource source, boolean enabled) {
        if (sources == null || source == null) return;
        for (var option : sources.options()) {
            if (!option.id().equals(source.key())) continue;
            if (option.set(enabled).isApplied() && getParent() != null) getParent().saveConfig();
            return;
        }
    }

    @Override
    public void mouseClicked(double mx, double my, int button) {
        if (button != combatant.client.input.InputKeys.MOUSE_LEFT) return;
        UiState ui = ui();
        if (!UnifiedSettingsSkin.inside(mx, my, ui.lastButtonX, ui.lastButtonY, ui.lastButtonW, ui.lastButtonH)) {
            return;
        }
        ClickGuiRenderer.openProtocolHeuristicsEditor(this, getDisplayName());
    }

    @Override
    public Object save() {
        return sources == null ? null : sources.toJson();
    }

    @Override
    public void load(Object value) {
        if (sources != null) sources.fromJson(value);
    }

    @Override
    public ConfigValue<?> getConfigValue() {
        return sources;
    }
}
