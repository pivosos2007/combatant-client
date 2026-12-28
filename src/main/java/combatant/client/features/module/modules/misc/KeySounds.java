/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.misc;

import combatant.client.config.SettingId;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.input.InputAction;
import combatant.client.input.event.KeyboardInputEvent;
import combatant.client.util.screen.ClientScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

@ModuleInfo(id = "keysounds", displayName = "KeySounds", aliases = {"CreamyKeys"},
        category = ModuleCategory.MISC, subcategory = ModuleSubcategory.CLIENT,
        description = "module.keysounds.description")
public final class KeySounds extends Module {
    private enum Tone { WOOD, BAMBOO, STONE }

    @SettingId("tone") private final EnumValue<Tone> tone = new EnumValue<>("keySoundsTone", Tone.WOOD, Tone.values());
    @SettingId("volume") private final NumberValue<Integer> volume = new NumberValue<>("keySoundsVolume", 18, 0, 100);
    @SettingId("pitch") private final NumberValue<Float> pitch = new NumberValue<>("keySoundsPitch", 1.4f, 0.5f, 2f);

    @EventHandler
    private void onKey(KeyboardInputEvent event) {
        if (!isEnabled() || !accepts(event) || volume.get() == 0) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.isWindowActive() || ClientScreen.current(mc) != null) return;
        var sound = switch (tone.get()) {
            case WOOD -> SoundEvents.WOODEN_BUTTON_CLICK_ON;
            case BAMBOO -> SoundEvents.BAMBOO_WOOD_BUTTON_CLICK_ON;
            case STONE -> SoundEvents.STONE_BUTTON_CLICK_ON;
        };
        mc.getSoundManager().play(SimpleSoundInstance.forUI(
                net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound),
                pitch.get(), volume.get() / 100f));
    }

    static boolean accepts(KeyboardInputEvent event) {
        return !event.isCancelled() && event.action() == InputAction.PRESS && event.focus().allowsGameBindings();
    }
}
