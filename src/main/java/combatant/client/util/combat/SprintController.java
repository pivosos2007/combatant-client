/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.combat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.PacketEvent;
import combatant.client.events.impl.SprintControlEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.movement.Sprint;
import combatant.client.mixins.accessors.LocalPlayerAccessor;
import combatant.client.runtime.RuntimeGate;

/**
 * Shared sprint state/controller layer.
 * <p>
 * AutoSprint is applied only as PlayerInput.sprint through Source.INPUT.
 * Movement/network hooks may only force sprint false when vanilla would stop it
 * or when legit attack reset blocks sprint for a few ticks.
 */
public final class SprintController {

    public static final SprintController INSTANCE = new SprintController();
    private static final int MAX_LEGIT_BLOCK_TICKS = 3;
    private boolean serverSprinting;
    private int blockSprintUntilAge = Integer.MIN_VALUE;
    private int requestedSprintInputUntilAge = Integer.MIN_VALUE;
    private Object trackedPlayer;
    private int lastObservedTick = Integer.MIN_VALUE;

    private SprintController() {
    }

    public void resetSession() {
        reset();
    }

    void reset() {
        serverSprinting = false;
        blockSprintUntilAge = Integer.MIN_VALUE;
        requestedSprintInputUntilAge = Integer.MIN_VALUE;
        trackedPlayer = null;
        lastObservedTick = Integer.MIN_VALUE;
    }

    public void syncPlayerSession(Object playerIdentity, int tickCount) {
        if (playerIdentity == null) {
            reset();
            return;
        }
        if (playerIdentity != trackedPlayer || tickCount < lastObservedTick) {
            reset();
        }
        trackedPlayer = playerIdentity;
        lastObservedTick = tickCount;
    }

    void seedSprintBlockForTest(Object player, int tickCount, int blockTicks) {
        if (player == null) return;
        syncPlayerSession(player, tickCount);
        int safeBlockTicks = Math.max(1, Math.min(MAX_LEGIT_BLOCK_TICKS, blockTicks));
        serverSprinting = true;
        blockSprintUntilAge = Math.max(blockSprintUntilAge, tickCount + safeBlockTicks);
        requestedSprintInputUntilAge = tickCount + 1;
    }

    boolean isBlockActiveForSession(Object player, int tickCount) {
        syncPlayerSession(player, tickCount);
        return player != null && tickCount < blockSprintUntilAge;
    }

    boolean isInputRequestedForSession(Object player, int tickCount) {
        syncPlayerSession(player, tickCount);
        if (player == null || requestedSprintInputUntilAge == Integer.MIN_VALUE) {
            return false;
        }
        if (tickCount > requestedSprintInputUntilAge) {
            requestedSprintInputUntilAge = Integer.MIN_VALUE;
            return false;
        }
        return true;
    }

    boolean isServerSprintingFlag() {
        return serverSprinting;
    }

    public boolean isWireServerSprinting() {
        return serverSprinting;
    }

    public boolean shouldAllowSprintCommand(ServerboundPlayerCommandPacket.Action action, boolean sprintBlocked) {
        if (action == null) {
            return true;
        }
        return switch (action) {
            case START_SPRINTING -> !sprintBlocked && !serverSprinting;
            case STOP_SPRINTING -> serverSprinting;
            default -> true;
        };
    }

    public void noteSentPlayerCommand(ServerboundPlayerCommandPacket command) {
        if (command == null) {
            return;
        }
        noteSentPlayerCommandAction(command.getAction());
    }

    public void noteSentPlayerCommandAction(ServerboundPlayerCommandPacket.Action action) {
        if (action == null) {
            return;
        }
        switch (action) {
            case START_SPRINTING -> {
                serverSprinting = true;
                clearSprintBlock();
                syncLocalLastSprinting(true);
            }
            case STOP_SPRINTING -> {
                serverSprinting = false;
                syncLocalLastSprinting(false);
            }
            default -> {
            }
        }
    }

    private static void syncLocalLastSprinting(boolean sprinting) {
        if (!RuntimeGate.canRunClientLogic()) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc != null ? mc.player : null;
        if (player instanceof LocalPlayerAccessor accessor) {
            accessor.combatant$setLastSprinting(sprinting);
        }
    }

    public void requestLegitStop(Minecraft mc, LocalPlayer player, int blockTicks) {
        if (mc == null || player == null) {
            return;
        }
        syncPlayerSession(player, player.tickCount);

        int safeBlockTicks = Math.max(1, Math.min(MAX_LEGIT_BLOCK_TICKS, blockTicks));
        boolean wasServerSprinting = serverSprinting;

        blockSprintUntilAge = Math.max(blockSprintUntilAge, player.tickCount + safeBlockTicks);
        requestedSprintInputUntilAge = Integer.MIN_VALUE;

        player.setSprinting(false);
        if (wasServerSprinting) {
            if (mc.getConnection() == null) {
                serverSprinting = false;
                if (player instanceof LocalPlayerAccessor accessor) {
                    accessor.combatant$setLastSprinting(false);
                }
            } else {
                AttackUtil.sendStopSprinting(mc, player, false);
            }
        } else if (player instanceof LocalPlayerAccessor accessor) {
            accessor.combatant$setLastSprinting(false);
        }
    }

    public boolean prepareLegitAttack(Minecraft mc, LocalPlayer player, int blockTicks) {
        if (player == null) {
            return true;
        }

        boolean localSprinting = player.isSprinting();
        boolean remoteSprinting = isServerSprinting(player);

        if (!localSprinting && !remoteSprinting) {
            return true;
        }

        requestLegitStop(mc, player, blockTicks);
        return false;
    }

    public boolean isServerSprinting(LocalPlayer player) {
        if (player == null) {
            return false;
        }
        syncPlayerSession(player, player.tickCount);
        return serverSprinting
                && !player.isFallFlying()
                && !player.isInWater();
    }

    public void clearSprintBlock() {
        blockSprintUntilAge = Integer.MIN_VALUE;
    }

    public boolean isSprintBlocked() {
        return shouldBlockSprint();
    }

    private boolean hasFoodForSprint(LocalPlayer player) {
        return player.getFoodData().getFoodLevel() > 6.0F || player.getAbilities().mayfly;
    }
    private boolean hasMovementMotion(LocalPlayer player) {
        if (player == null || player.input == null) return false;
        if (player.input.hasForwardImpulse()) return true;
        if (player.input.keyPresses != null) {
            return player.input.keyPresses.forward()
                    || player.input.keyPresses.backward()
                    || player.input.keyPresses.left()
                    || player.input.keyPresses.right();
        }
        return player.input.getMoveVector().lengthSquared() > 1.0E-5f;
    }



    /**
     * Compatibility for old callers.
     * Does not call setSprinting(true). It requests sprint input instead.
     */
    public boolean requestStartSprinting(Minecraft mc, LocalPlayer player, boolean hasForwardMotion) {
        if (mc == null || player == null || !hasForwardMotion) {
            return false;
        }
        syncPlayerSession(player, player.tickCount);

        if (shouldBlockSprint()) {
            return false;
        }

        if (shouldStopSprintingForControl(player)) {
            return false;
        }

        if (player.input == null || !player.input.hasForwardImpulse()) {
            return false;
        }

        requestedSprintInputUntilAge = Math.max(requestedSprintInputUntilAge, player.tickCount + 1);
        return true;
    }

    public boolean requestStartSprinting(Minecraft mc,
                                         LocalPlayer player,
                                         boolean hasForwardMotion,
                                         int ticks) {
        if (mc == null || player == null || !hasForwardMotion) {
            return false;
        }
        syncPlayerSession(player, player.tickCount);

        if (shouldBlockSprint() || shouldStopSprintingForControl(player)) {
            return false;
        }

        if (player.input == null || !player.input.hasForwardImpulse()) {
            return false;
        }

        int safeTicks = Math.max(1, ticks);
        requestedSprintInputUntilAge = Math.max(requestedSprintInputUntilAge, player.tickCount + safeTicks);
        return true;
    }

    @EventHandler
    private void onSprintControl(SprintControlEvent event) {
        if (!RuntimeGate.canRunClientLogic()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;

        if (player == null || player.input == null) {
            return;
        }

        if (shouldBlockSprint() || shouldStopSprintingForControl(player)) {
            event.setSprint(false);
            return;
        }

        if (event.getSource() == SprintControlEvent.Source.INPUT) {
            if (shouldPressSprintInput(player, event.shouldSprint())) {
                event.setSprint(true);
            }
        }
    }

    private boolean shouldPressSprintInput(LocalPlayer player, boolean original) {
        if (player == null || player.input == null) {
            return original;
        }

        Sprint sprint = Modules.get(Sprint.class);
        if (sprint != null && sprint.isEnabled()) {
            if (sprint.shouldSuppressExternalVulcanSprintForControl()) {
                return false;
            }
            if (sprint.shouldAvoidForceSprintForSwimStart(player)) {
                return original;
            }
            if (player.input.hasForwardImpulse()) {
                return true;
            }
        }

        if (isSprintInputRequested(player) && player.input.hasForwardImpulse()) {
            return true;
        }

        return original;
    }

    private boolean isSprintInputRequested(LocalPlayer player) {
        if (player == null) {
            requestedSprintInputUntilAge = Integer.MIN_VALUE;
            return false;
        }
        return isInputRequestedForSession(player, player.tickCount);
    }

    public boolean shouldStopSprintingForControl(LocalPlayer player) {
        if (player == null) {
            return false;
        }

        if (shouldBlockSprint()) {
            return true;
        }

        LocalPlayerAccessor accessor = (LocalPlayerAccessor) player;
        boolean vanillaStop = player.isSwimming()
                ? accessor.combatant$shouldStopSwimSprinting()
                : accessor.combatant$shouldStopSprinting();
        if (!vanillaStop) {
            return false;
        }

        return !player.horizontalCollision || shouldStopAtHorizontalObstacle();
    }

    private boolean shouldStopAtHorizontalObstacle() {
        Sprint sprint = Modules.get(Sprint.class);
        return sprint == null || !sprint.isEnabled() || sprint.isLegitResetMode();
    }

    @EventHandler(priority = 3000)
    private void onPacketSend(PacketEvent.Send event) {
        if (!RuntimeGate.canRunClientLogic()) {
            return;
        }
        if (!(event.getPacket() instanceof ServerboundPlayerCommandPacket command)) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc != null ? mc.player : null;
        if (player != null) {
            syncPlayerSession(player, player.tickCount);
        }

        ServerboundPlayerCommandPacket.Action action = command.getAction();
        if ((action == ServerboundPlayerCommandPacket.Action.START_SPRINTING
                || action == ServerboundPlayerCommandPacket.Action.STOP_SPRINTING)
                && !shouldAllowSprintCommand(action, shouldBlockSprint())) {
            event.cancel();
            if (player instanceof LocalPlayerAccessor accessor) {
                accessor.combatant$setLastSprinting(serverSprinting);
            }
        }
    }

    @EventHandler
    private void onPacketSendPost(PacketEvent.SendPost event) {
        if (!(event.getPacket() instanceof ServerboundPlayerCommandPacket command)) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc != null ? mc.player : null;
        if (player == null) {
            reset();
            return;
        }
        syncPlayerSession(player, player.tickCount);
        noteSentPlayerCommand(command);
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        reset();
    }

    @EventHandler
    private void onGameTick(GameTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc != null ? mc.player : null;
        if (player == null || mc.level == null) {
            reset();
            return;
        }
        syncPlayerSession(player, player.tickCount);
    }

    private boolean shouldBlockSprint() {
        if (!RuntimeGate.canRunClientLogic()) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc != null ? mc.player : null;

        if (player == null) {
            syncPlayerSession(null, Integer.MIN_VALUE);
            return true;
        }

        return isBlockActiveForSession(player, player.tickCount);
    }
}
