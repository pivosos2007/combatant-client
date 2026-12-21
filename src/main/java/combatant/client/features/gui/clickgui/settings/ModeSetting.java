/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

import combatant.client.config.model.MutationResult;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.Selection;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

// TODO: Bind enum/mode selection to UiSelect or UiSegmentedControl; preserve option IDs, i18n and disabled/visibility rules without custom popup input.
public class ModeSetting extends Setting {

    private final Selection<?> selection;
    private final UiState ui = new UiState();

    public ModeSetting(String name, Selection<?> selection) {
        super(name, requireConfigValue(selection));
        this.selection = selection;
        text().setOptionLabelOverride(optionId -> {
            for (Selection.Option<?> option : selection.options()) {
                if (option.id().equals(optionId) && option.label() != null) return option.label();
            }
            return null;
        });
    }

    private static ConfigValue<?> requireConfigValue(Selection<?> selection) {
        Objects.requireNonNull(selection, "selection");
        if (selection instanceof ConfigValue<?> configValue) return configValue;
        throw new IllegalArgumentException("Selection must be backed by a ConfigValue: " + selection.getClass().getName());
    }

    Selection<?> selection() {
        return selection;
    }

    UiState ui() {
        return ui;
    }

    java.util.List<Selection.Option<?>> visibleOptions() {
        java.util.List<Selection.Option<?>> visible = new ArrayList<>();
        for (Selection.Option<?> option : selection.options()) {
            if (option.visible()) visible.add(option);
        }
        return List.copyOf(visible);
    }

    String selectedId() {
        return selection.selectedId();
    }

    MutationResult selectId(String id) {
        return selection.select(id);
    }

    @Override
    public void preflightI18n() {
        super.preflightI18n();
        for (Selection.Option<?> option : selection.options()) {
            text().preflightOptionI18n(option.id());
        }
    }

    @Override
    public Object save() {
        return ((ConfigValue) selection).toJson();
    }

    @Override
    public void load(Object o) {
        ((ConfigValue) selection).fromJson(o);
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

    static final class UiState {
        final java.util.List<OptionLayout> optionLayouts = new ArrayList<>();
        final java.util.Map<String, Float> hoverAnims = new HashMap<>();
        float baseX, baseY, baseW;
        float cachedHeight = 64f;
        float selectX, selectY, selectW;
        float selectH;
        float popupScroll;
        float popupMaxScroll;
        float popupContentY;
        float popupContentH;
        float openAnim;
        boolean selectInit = false;
        float lastLayoutW = Float.NaN;
        int layoutOptionCount = -1;
        java.util.List<String> layoutOptionIds = List.of();
        long layoutFontGeneration = Long.MIN_VALUE;
        long layoutLanguageGeneration = Long.MIN_VALUE;
    }

    record OptionLayout(String id, String label, float x, float y, float w) {
        public String getId() {
            return id;
        }
    }
}
