/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

import combatant.client.config.MutationPolicy;
import combatant.client.config.MutationResult;
import combatant.client.config.SettingReason;
import combatant.client.config.values.SelectionValue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class ModeSetting extends Setting {

    private final SelectionValue<?> selection;
    private final UiState ui = new UiState();

    public ModeSetting(String name, SelectionValue<?> value) {
        super(name, Objects.requireNonNull(value, "value").asConfigValue());
        this.selection = value;
    }

    SelectionValue<?> selection() {
        return selection;
    }

    UiState ui() {
        return ui;
    }

    List<String> optionIds() {
        return selection.visibleOptionIds();
    }

    @Override
    public String getOptionDisplayName(String optionId) {
        String label = selection.optionLabel(optionId);
        return label != null ? label : super.getOptionDisplayName(optionId);
    }

    String selectedId() {
        return selection.selectedId();
    }

    MutationResult selectId(String id) {
        if (!isVisible()) {
            return MutationResult.prohibited(SettingReason.literal("Setting is hidden"));
        }
        if (!evaluateStatus().editable()) {
            SettingReason reason = evaluateStatus().primaryEditRefusal();
            return MutationResult.prohibited(reason != null ? reason : SettingReason.literal("Setting is not editable"));
        }
        return selection.selectById(id, MutationPolicy.INTERACTIVE);
    }

    @Override
    public void preflightI18n() {
        super.preflightI18n();
        for (String opt : optionIds()) {
            preflightOptionI18n(opt);
        }
    }

    @Override
    public Object save() {
        return selection.asConfigValue().toJson();
    }

    @Override
    public void load(Object o) {
        selection.asConfigValue().fromJson(o);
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
        final List<OptionLayout> optionLayouts = new ArrayList<>();
        final Map<String, Float> hoverAnims = new HashMap<>();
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
        List<String> layoutOptionIds = List.of();
        long layoutFontGeneration = Long.MIN_VALUE;
    }

    record OptionLayout(String id, String label, float x, float y, float w) {
        public String getId() {
            return id;
        }
    }
}
