/*
 * This file is part of the Combatant Client distribution.
 * Combatant modifications copyright (c) 2026 pivosos2007.
 *
 * Portions of this file are based on, adapted from, or implemented
 * with reference to Meteor Client
 * (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 *
 * Licensed under the GNU General Public License v3.0.
 * See THIRD_PARTY_NOTICES.md for details.
 */

package combatant.client.features.module.modules.movement;

import combatant.client.config.SettingId;
import combatant.client.util.screen.ClientScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import combatant.client.config.values.EnumValue;
import net.minecraft.client.multiplayer.ClientLevel;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.MovementInputEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.input.InputAction;
import combatant.client.input.event.KeyboardInputEvent;
import combatant.client.input.minecraft.MinecraftInputAdapter;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.visuals.Freecam;

@ModuleInfo(
        id = "airjump",
        displayName = "AirJump",
        category = ModuleCategory.MOVEMENT, subcategory = ModuleSubcategory.RAGE,
        description = "module.airjump.description")
public class AirJump extends Module {

    @SettingId private final EnumValue<Mode> mode =
            new EnumValue<>("mode", Mode.NORMAL, Mode.values());
    private final AirJumpQueue pendingJump = new AirJumpQueue();
    private int level;
    private boolean maintainLevelReady;
    private LocalPlayer trackedPlayer;
    private ClientLevel trackedLevel;

    @Override
    public void onEnable() {
        Minecraft mc = Minecraft.getInstance();
        pendingJump.clear();
        maintainLevelReady = false;
        trackedPlayer = null;
        trackedLevel = null;
        if (mc == null || mc.player == null) return;
        level = mc.player.blockPosition().getY();
        trackedPlayer = mc.player;
        trackedLevel = mc.level;
    }

    @Override
    public void onDisable() {
        pendingJump.clear();
        maintainLevelReady = false;
        trackedPlayer = null;
        trackedLevel = null;
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        pendingJump.clear();
        maintainLevelReady = false;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc == null ? null : mc.player;
        trackedPlayer = player;
        trackedLevel = mc == null ? null : mc.level;
        if (player != null) {
            level = player.blockPosition().getY();
        }
    }

    @EventHandler
    private void onKeyInput(KeyboardInputEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.options == null) return;
        if (event.action() != InputAction.PRESS) return;
        if (ClientScreen.current() != null || mc.player.onGround() || isFreecamActive()) return;

        if (MinecraftInputAdapter.matches(mc.options.keyJump, event.key())) {
            level = mc.player.blockPosition().getY();
            maintainLevelReady = false;
            pendingJump.request();
        } else if (MinecraftInputAdapter.matches(mc.options.keyShift, event.key())) {
            level--;
            maintainLevelReady = false;
        }
    }

    @EventHandler
    private void onGameTick(GameTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.options == null) {
            pendingJump.clear();
            return;
        }
        if (trackedPlayer != mc.player || trackedLevel != mc.level) {
            pendingJump.clear();
            trackedPlayer = mc.player;
            trackedLevel = mc.level;
            level = mc.player.blockPosition().getY();
            maintainLevelReady = false;
        }
        if (mc.player.onGround()) {
            maintainLevelReady = false;
            pendingJump.clear();
            return;
        }
        if (isFreecamActive()) {
            pendingJump.clear();
            return;
        }

        if (mc.player.getY() > level + 0.2) {
            maintainLevelReady = true;
        }

        if (mode.get() == Mode.MAINTAIN_LEVEL
                && mc.options.keyJump.isDown()
                && maintainLevelReady
                && mc.player.getDeltaMovement().y <= 0.0
                && mc.player.blockPosition().getY() == level) {
            maintainLevelReady = false;
            pendingJump.request();
        }
    }

    @EventHandler
    private void onMovementInput(MovementInputEvent event) {
        if (!isEnabled() || !pendingJump.pending()) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc == null ? null : mc.player;
        if (!pendingJump.consume(player != null && !player.onGround() && !isFreecamActive())) return;
        event.setJump(true);
        jumpVanillaClamped(player);
    }

    private boolean isFreecamActive() {
        return Modules.get(Freecam.class) != null && Modules.get(Freecam.class).isEnabled();
    }

    public boolean performNoFallJump() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || isFreecamActive()) return false;

        level = mc.player.blockPosition().getY();
        maintainLevelReady = false;
        pendingJump.clear();
        jumpVanillaClamped(mc.player);
        return true;
    }

    private void jumpVanillaClamped(LocalPlayer player) {
        if (player == null) return;

        player.jumpFromGround();
    }

    public enum Mode {
        NORMAL,
        MAINTAIN_LEVEL
    }
}
