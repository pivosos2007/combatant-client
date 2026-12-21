/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

// TODO: Compose grouped settings with UiAccordion/UiDisclosure and nested SettingsForm. Preserve child visibility, enabled state, i18n and expansion behavior without recursive imperative render/input dispatch.
package combatant.client.features.gui.clickgui.settings;

import combatant.client.config.model.MutationResult;
import combatant.client.config.values.OptionGroupValue;
import combatant.client.config.values.OptionGroupValue.OptionHandle;
import combatant.client.config.values.OptionGroupValue.OptionSection;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class GroupSetting extends Setting {

    private final OptionGroupValue group;
    private final OptionSection section;
    private final UiState ui = new UiState();
    private long cachedRevision = Long.MIN_VALUE;
    private List<OptionHandle> cachedVisibleOptions = List.of();

    public GroupSetting(String name, OptionGroupValue group, OptionSection section) {
        super(name, Objects.requireNonNull(group, "group").configValue());
        this.group = group;
        this.section = Objects.requireNonNull(section, "section");
    }

    OptionGroupValue group() {
        return group;
    }

    OptionSection section() {
        return section;
    }

    UiState ui() {
        return ui;
    }

    List<OptionHandle> visibleOptions() {
        long revision = group.configValue().revision();
        if (revision == cachedRevision) return cachedVisibleOptions;
        List<OptionHandle> visible = new ArrayList<>();
        for (OptionHandle option : section.options()) {
            if (option.visible()) visible.add(option);
        }
        cachedVisibleOptions = List.copyOf(visible);
        cachedRevision = revision;
        return cachedVisibleOptions;
    }

    boolean isOptionVisible(OptionHandle option) {
        return option != null && section.options().contains(option) && option.visible();
    }

    boolean selected(OptionHandle option) {
        return option != null && option.selected();
    }

    boolean toggleOption(OptionHandle option) {
        if (!isVisible() || !isOptionVisible(option)) return false;
        MutationResult result = option.toggle();
        return result.isApplied();
    }

    @Override
    public void preflightI18n() {
        super.preflightI18n();
        for (OptionHandle option : visibleOptions()) {
            text().preflightOptionI18n(option.id());
        }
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
        final Map<String, Float> selectAnims = new HashMap<>();
        float baseX, baseY, baseW;
        float lastLayoutW = Float.NaN;
        int layoutOptionCount = -1;
        int layoutOptionsHash;
        long layoutLanguageGeneration = Long.MIN_VALUE;
        float cachedHeight = 34f;
        float selectX, selectY, selectW, selectH;
        float popupScroll;
        float popupMaxScroll;
        float popupContentY;
        float popupContentH;
        float openAnim;
    }

    record OptionLayout(OptionHandle option, String label, float x, float y, float w) {
        public String getId() {
            return option.id();
        }
    }
}
