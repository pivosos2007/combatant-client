/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player;

import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.PacketEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.mixins.accessors.LocalPlayerAccessor;
import combatant.client.mixins.accessors.ServerboundMovePlayerPacketAccessor;
import combatant.client.util.combat.SprintController;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.world.entity.player.Input;

@ModuleInfo(
        id = "antihunger",
        displayName = "AntiHunger",
        aliases = {"NoHunger", "HungerSpoof"},
        category = ModuleCategory.PLAYER,
        subcategory = ModuleSubcategory.EXPLOIT,
        description = "module.antihunger.description")
public final class AntiHunger extends Module {
    private final Minecraft mc = Minecraft.getInstance();

    @SettingId("sprint_spoof") private final BooleanValue sprintSpoof = new BooleanValue("antiHungerSprintSpoof", true);
    @SettingId("ground_spoof") private final BooleanValue groundSpoof = new BooleanValue("antiHungerGroundSpoof", true);

    private boolean observedSprintSpoof;
    private boolean resyncingSprint;
    private boolean forwardingSpoofedInput;

    @Override
    public void onEnable() {
        observedSprintSpoof = sprintSpoof.get();
        if (observedSprintSpoof) suppressWireSprint();
    }

    @Override
    public void onDisable() {
        restoreWireSprint();
    }

    @Override
    public void onTick() {
        if (!isEnabled()) return;
        boolean spoof = sprintSpoof.get();
        if (spoof != observedSprintSpoof) {
            observedSprintSpoof = spoof;
            if (spoof) suppressWireSprint(); else restoreWireSprint();
            return;
        }
        // Silent replays or other modules may still put sprint state on the wire.
        if (spoof) suppressWireSprint();
    }

    @EventHandler(priority = 100)
    public void onPacketSend(PacketEvent.Send event) {
        if (!isEnabled() || event.isCancelled()) return;

        Packet<?> packet = event.getPacket();
        if (packet instanceof ServerboundPlayerInputPacket inputPacket) {
            if (sprintSpoof.get() && !resyncingSprint && !forwardingSpoofedInput) {
                Input input = inputPacket.input();
                Input sanitized = stripSprint(input);
                if (sanitized != input) {
                    event.cancel();
                    forwardSpoofedInput(sanitized);
                }
            }
            return;
        }

        if (sprintSpoof.get() && !resyncingSprint && packet instanceof ServerboundPlayerCommandPacket commandPacket) {
            ServerboundPlayerCommandPacket.Action action = commandPacket.getAction();
            if (action == ServerboundPlayerCommandPacket.Action.START_SPRINTING
                    || action == ServerboundPlayerCommandPacket.Action.STOP_SPRINTING) {
                event.cancel();
                return;
            }
        }

        if (!(packet instanceof ServerboundMovePlayerPacket movePacket) || mc.player == null) {
            return;
        }
        if (!shouldSpoofGround(groundSpoof.get(), (float) mc.player.fallDistance,
                mc.player.isFallFlying(), mc.player.isPassenger())) {
            return;
        }
        ((ServerboundMovePlayerPacketAccessor) movePacket).combatant$setOnGround(false);
    }

    /** Removes the sprint bit from a player input packet without touching any other key state. */
    static Input stripSprint(Input input) {
        if (input == null || !input.sprint()) return input;
        return new Input(
                input.forward(),
                input.backward(),
                input.left(),
                input.right(),
                input.jump(),
                input.shift(),
                false
        );
    }

    static boolean shouldSpoofGround(boolean groundSpoof, float fallDistance,
                                     boolean fallFlying, boolean passenger) {
        return groundSpoof && fallDistance < 2.0f && !fallFlying && !passenger;
    }

    static ServerboundPlayerCommandPacket.Action syncSprintAction(boolean localSprinting, boolean wireSprinting) {
        if (localSprinting == wireSprinting) return null;
        return localSprinting
                ? ServerboundPlayerCommandPacket.Action.START_SPRINTING
                : ServerboundPlayerCommandPacket.Action.STOP_SPRINTING;
    }

    private void suppressWireSprint() {
        if (mc == null || mc.player == null || mc.getConnection() == null) return;
        if (!SprintController.INSTANCE.isWireServerSprinting()) return;
        sendSprintCommand(ServerboundPlayerCommandPacket.Action.STOP_SPRINTING);
    }

    private void restoreWireSprint() {
        LocalPlayer player = mc != null ? mc.player : null;
        if (player == null || mc.getConnection() == null) return;
        boolean localSprinting = player.isSprinting();
        ServerboundPlayerCommandPacket.Action action =
                syncSprintAction(localSprinting, SprintController.INSTANCE.isWireServerSprinting());
        if (action == null) return;
        if (player instanceof LocalPlayerAccessor accessor) {
            accessor.combatant$setLastSprinting(localSprinting);
        }
        sendSprintCommand(action);
    }

    private void sendSprintCommand(ServerboundPlayerCommandPacket.Action action) {
        if (mc == null || mc.player == null || mc.getConnection() == null) return;
        resyncingSprint = true;
        try {
            mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player, action));
        } finally {
            resyncingSprint = false;
        }
    }

    private void forwardSpoofedInput(Input sanitized) {
        if (mc == null || mc.getConnection() == null) return;
        forwardingSpoofedInput = true;
        try {
            mc.getConnection().send(new ServerboundPlayerInputPacket(sanitized));
        } finally {
            forwardingSpoofedInput = false;
        }
    }
}
