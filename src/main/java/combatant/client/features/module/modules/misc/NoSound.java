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

import combatant.client.events.EventHandler;
import combatant.client.events.impl.SoundFilterEvent;

import combatant.client.config.values.SetValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;

import java.util.Locale;
import java.util.Set;

@ModuleInfo(
        id = "nosound",
        displayName = "NoSound",
        category = ModuleCategory.MISC, subcategory = ModuleSubcategory.CLIENT,
        description = "module.nosound.description")
public class NoSound extends Module {
    private static final String SETTING_SOUND_IDS = "sound_ids";
    @SettingId(SETTING_SOUND_IDS) @SettingPicker(PickerMode.SOUNDS) private final SetValue soundIds = new SetValue("noSoundIds");

    {
        soundIds.set(Set.of("minecraft:entity.ender_dragon.growl"));
    }

    @EventHandler
    private void onSoundFilter(SoundFilterEvent event) {
        if (shouldMute(event.getSoundId().toString().toLowerCase())) event.cancel();
    }

    public boolean shouldMute(String id) {
        if (!isEnabled()) return false;
        if (id == null || id.isEmpty()) return false;
        String normalized = id.toLowerCase(Locale.ROOT);
        for (String mutedId : soundIds.get()) {
            if (mutedId != null && mutedId.toLowerCase(Locale.ROOT).equals(normalized)) return true;
        }
        return false;
    }
}
