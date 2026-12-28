/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import combatant.client.config.SettingId;
import lombok.RequiredArgsConstructor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.MovementInputEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.util.entity.EagleUtil;

@ModuleInfo(
        id = "safewalk",
        displayName = "SafeWalk",
        category = ModuleCategory.MOVEMENT, subcategory = ModuleSubcategory.BASIC,
        description = "module.safewalk.description")
public final class SafeWalk extends Module {

    private final Minecraft mc = Minecraft.getInstance();
    @SettingId private final EnumValue<Mode> mode = new EnumValue<>("mode", Mode.ON_EDGE, Mode.values());
    @SettingId private final EnumValue<OnEdgeMode> onEdgeMode =
            new EnumValue<>("on_edge_mode", OnEdgeMode.STOP, OnEdgeMode.values()).visibleWhen(this::isOnEdgeMode);
    @SettingId private final NumberValue<Double> edgeDistance =
            new NumberValue<Double>("edge_distance", 0.1, 0.01, 0.5).visibleWhen(this::isOnEdgeMode);
    @SettingId private final NumberValue<Integer> keepTicks =
            new NumberValue<Integer>("keep_ticks", 2, 1, 20).visibleWhen(this::isOnEdgeMode);
    @SettingId private final NumberValue<Integer> sneakTicks =
            new NumberValue<Integer>("sneak_ticks", 0, 0, 20).visibleWhen(this::isOnEdgeMode);
    @SettingId private final BooleanValue jump =
            new BooleanValue("jump", false).visibleWhen(this::isOnEdgeMode);
    private final EagleUtil.EdgeRecovery edgeRecovery = new EagleUtil.EdgeRecovery();

    private boolean isOnEdgeMode() {
        return mode.get() == Mode.ON_EDGE;
    }

    @Override
    public void onDisable() {
        edgeRecovery.reset();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        edgeRecovery.reset();
    }

    public boolean handleExternalOnEdge(LocalPlayer player, MovementInputEvent event) {
        if (player == null || event == null || player.getAbilities().flying) {
            edgeRecovery.reset();
            return false;
        }

        if (!player.onGround() && !event.isSneak()) {
            edgeRecovery.reset();
            return false;
        }

        boolean applied = edgeRecovery.handleOnEdge(
                player,
                event,
                edgeDistance.get(),
                onEdgeMode.get().recoveryMode(),
                keepTicks.get(),
                sneakTicks.get(),
                jump.get()
        );
        if (event.isSneak()) {
            event.setSprint(false);
        }
        return applied;
    }

    static void applySafeSneak(MovementInputEvent event) {
        if (event == null) return;
        event.setSneak(true);
        event.setSprint(false);
    }

    @EventHandler
    private void onMovementInput(MovementInputEvent event) {
        if (!isEnabled()) {
            edgeRecovery.reset();
            return;
        }

        LocalPlayer player = mc.player;
        if (player == null || player.getAbilities().flying) {
            edgeRecovery.reset();
            return;
        }

        if (mode.get() == Mode.SAFE) {
            edgeRecovery.reset();
            // isStayingOnGroundSurface() in vanilla returns the actual Sneak input. Client-only edge
            // clipping without that input causes a movement the server cannot reproduce. Request
            // Sneak through MovementInputEvent so the player and ServerboundPlayerInputPacket agree.
            if (player.onGround() && !event.isSneak() && EagleUtil.isCloseToEdge(player, event, 0.18)) {
                if (event.isForward() != event.isBackward() && event.isLeft() != event.isRight()) {
                    // Suppress diagonal motion through the actual input packet. Injecting
                    // Sneak after vanilla has updated crouching can desync input speed.
                    event.setForward(false);
                    event.setBackward(false);
                    event.setLeft(false);
                    event.setRight(false);
                    event.setSprint(false);
                } else {
                    applySafeSneak(event);
                }
            }
            return;
        }

        if (!player.onGround() && !event.isSneak()) {
            edgeRecovery.reset();
            return;
        }

        handleExternalOnEdge(player, event);
    }

    public enum Mode {
        SAFE,
        ON_EDGE
    }

    @RequiredArgsConstructor
    public enum OnEdgeMode {
        STOP(EagleUtil.RecoveryMode.STOP),
        INVERT(EagleUtil.RecoveryMode.INVERT),
        CENTER(EagleUtil.RecoveryMode.CENTER);

        private final EagleUtil.RecoveryMode recoveryMode;

        public EagleUtil.RecoveryMode recoveryMode() {
            return recoveryMode;
        }
    }
}
