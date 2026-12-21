/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.misc;

import combatant.client.config.SettingPicker;
import combatant.client.config.SettingId;
import combatant.client.config.values.PickerMode;

import net.minecraft.network.chat.Component;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.SetValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;

import java.util.Locale;
import java.util.Set;

@ModuleInfo(
        id = "message_filter",
        displayName = "MessageFilter",
        category = ModuleCategory.MISC, subcategory = ModuleSubcategory.CLIENT,
        description = "module.message_filter.description")
public class MessageFilter extends Module {

    private static final String SETTING_FILTER_CHAT = "filter_chat";
    private static final String SETTING_FILTER_HUD = "filter_hud";
    private static final String SETTING_CHAT_FILTERS = "chat_filters";
    private static final String SETTING_HUD_FILTERS = "hud_filters";

    @SettingId(SETTING_FILTER_CHAT) private final BooleanValue chatEnabled = new BooleanValue("filter_chat", false);

    @SettingId(SETTING_CHAT_FILTERS) @SettingPicker(PickerMode.TEXT) private final SetValue chatFilters = new SetValue("chat_filters");

    @SettingId(SETTING_FILTER_HUD) private final BooleanValue hudEnabled = new BooleanValue("filter_hud", false);

    @SettingId(SETTING_HUD_FILTERS) @SettingPicker(PickerMode.TEXT) private final SetValue hudFilters = new SetValue("hud_filters");

    public boolean shouldHideChat(Component message) {
        return isEnabled() && chatEnabled.get() && matches(message, chatFilters.get());
    }

    public boolean shouldHideHud(Component message) {
        return isEnabled() && hudEnabled.get() && matches(message, hudFilters.get());
    }

    private boolean matches(Component message, Set<String> patterns) {
        if (patterns.isEmpty() || message == null) return false;
        String body = message.getString().toLowerCase(Locale.ROOT);
        for (String pat : patterns) {
            if (pat == null) continue;
            String needle = pat.trim().toLowerCase(Locale.ROOT);
            if (needle.isEmpty()) continue;
            if (body.contains(needle)) return true;
        }
        return false;
    }
}
