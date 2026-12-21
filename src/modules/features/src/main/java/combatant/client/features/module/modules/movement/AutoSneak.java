/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import combatant.client.config.SettingId;
import combatant.client.config.values.EnumValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.MovementInputEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Input;

@ModuleInfo(
        id = "autosneak",
        displayName = "AutoSneak",
        aliases = {"Sneak", "SilentSneak"},
        category = ModuleCategory.MOVEMENT,
        subcategory = ModuleSubcategory.BASIC,
        description = "module.autosneak.description")
public final class AutoSneak extends Module {
    private final Minecraft mc = Minecraft.getInstance();
    @SettingId("mode") private final EnumValue<Mode> mode = new EnumValue<>("autoSneakMode", Mode.INPUT, Mode.values());

    @EventHandler
    private void onMovementInput(MovementInputEvent event) {
        if (eventRequestsSneak(mode.get(), isEnabled(), canForceSneak(mc.player))) {
            event.setSneak(true);
        }
    }

    public boolean overridesLocalInput() {
        return mode.get() == Mode.PACKET && isEnabled() && canForceSneak(mc.player);
    }

    public Input applyLocalInputOverride(Input input) {
        return applyEffectiveInput(mode.get(), isEnabled(), canForceSneak(mc.player), input);
    }

    static boolean eventRequestsSneak(Mode mode, boolean enabled, boolean allowed) {
        return enabled && allowed && mode == Mode.INPUT;
    }

    static Input applyEffectiveInput(Mode mode, boolean enabled, boolean allowed, Input input) {
        if (!enabled || !allowed || mode != Mode.PACKET) {
            return input;
        }
        return AutoSneakState.withSneak(input, true);
    }

    public static boolean canForceSneak(LocalPlayer player) {
        if (player == null) {
            return false;
        }
        return AutoSneakState.canForceSneak(
                player.getAbilities().flying,
                player.isSwimming(),
                player.isInWater(),
                player.isPassenger(),
                player.isFallFlying(),
                player.isSleeping()
        );
    }

    @Getter
    @RequiredArgsConstructor
    enum Mode implements EnumValue.IdProvider {
        INPUT("input"),
        PACKET("packet");

        private final String id;

        @Override
        public String id() {
            return id;
        }
    }
}
