/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player.offhand;

import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPickItemFromBlockPacket;
import net.minecraft.network.protocol.game.ServerboundPickItemFromEntityPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.entity.player.Input;

/**
 * Tracks the outgoing packet-order window that decides whether Offhand may cancel/stop an active item use.
 * <p>
 * Grim resets its packet-order flags when a movement packet (or, on a tick without movement, the client tick end
 * packet) arrives. An action packet sent after that tick boundary opens a new conflict window, and an action sent
 * after movement in the same tick stays conflicting until the next tick packet: cancelling a use in either window
 * would fail PacketOrderI (release while rightClicking/attacking/digging/picking) or Post.
 */
public final class OffhandPacketOrder {
    private boolean actionInWindow;
    private boolean movementSentBeforeTickEnd;

    public void reset() {
        actionInWindow = false;
        movementSentBeforeTickEnd = false;
    }

    public void onOutgoingPacket(Object packet) {
        if (packet instanceof ServerboundMovePlayerPacket) {
            onMovement();
        } else if (packet instanceof ServerboundClientTickEndPacket) {
            onTickEnd();
        } else if (packet instanceof ServerboundPlayerInputPacket(Input input)) {
            if (input.shift()) onAction();
        } else if (isReleaseConflict(packet)) {
            onAction();
        }
    }

    void onMovement() {
        actionInWindow = false;
        movementSentBeforeTickEnd = true;
    }

    void onTickEnd() {
        // Grim ignores the tick-end packet when a movement packet already closed this tick's window.
        if (!movementSentBeforeTickEnd) actionInWindow = false;
        movementSentBeforeTickEnd = false;
    }

    void onAction() {
        actionInWindow = true;
    }

    boolean isActionInWindow() {
        return actionInWindow;
    }

    /**
     * Cancelling/stopping a use is legal only at a pre-move tick window without any conflicting action, and never
     * in the same client tick that emitted the use packet.
     */
    public boolean canRelease(boolean usingItem, int currentTick, int useStartedTick, boolean postMovement) {
        if (!usingItem || postMovement || actionInWindow) return false;
        return useStartedTick < 0 || currentTick > useStartedTick;
    }

    static boolean isReleaseConflict(Object packet) {
        if (packet == null) return false;
        return packet instanceof ServerboundUseItemPacket
                || packet instanceof ServerboundUseItemOnPacket
                || packet instanceof ServerboundInteractPacket
                || packet instanceof ServerboundAttackPacket
                || packet instanceof ServerboundPlayerCommandPacket
                || packet instanceof ServerboundPlayerActionPacket
                || packet instanceof ServerboundPickItemFromBlockPacket
                || packet instanceof ServerboundPickItemFromEntityPacket;
    }
}
