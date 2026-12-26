/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player.inventory;

import combatant.client.events.EventHandler;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.MovementInputEvent;
import combatant.client.events.impl.PacketEvent;
import combatant.client.events.impl.SprintControlEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.movement.InventoryMove;
import combatant.client.features.module.modules.player.XCarry;
import combatant.client.mixins.accessors.MultiPlayerGameModeAccessor;
import combatant.client.mixins.accessors.PlayerInventoryAccessor;
import combatant.client.util.network.BlinkManager;
import combatant.client.util.screen.ClientScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import combatant.client.util.logging.DebugLog;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Single entry point for held-slot changes, silent item use and owner-scoped inventory operations.
 * Queued window actions and leases are bound to the exact player identity, level and tick domain;
 * player/world replacement or per-action cancellation discards stale work. Local click checks and
 * slot confirmation observe the client prediction and emitted packet, never server acceptance.
 */
public final class InventorySwap {
    public static final InventorySwap INSTANCE = new InventorySwap();

    private static final int OFFHAND_SWAP_BUTTON = 40;

    /** Safe bounds shared with the settings UI; all tick settings are clamped to these ranges. */
    public static final int MIN_POLICY_TICKS = 1;
    public static final int MAX_POLICY_TICKS = 10;
    public static final int MIN_QUEUE_DELAY_TICKS = 0;
    public static final int MAX_QUEUE_DELAY_TICKS = 10;
    public static final int MIN_QUEUE_CAPACITY = 0;
    public static final int MAX_QUEUE_CAPACITY = 16;
    public static final int MIN_ACTION_TIMEOUT_TICKS = 10;
    public static final int MAX_ACTION_TIMEOUT_TICKS = 60;
    public static final int DEFAULT_LEGIT_WAIT_TICKS = 2;
    public static final int DEFAULT_STRICT_INVENTORY_WAIT_TICKS = 2;
    public static final int DEFAULT_STRICT_MOVEMENT_LOCK_TICKS = 2;
    public static final int DEFAULT_QUEUE_MIN_TICKS = 1;
    public static final int DEFAULT_QUEUE_MAX_TICKS = 3;
    public static final int DEFAULT_QUEUE_CAPACITY = 8;
    public static final int DEFAULT_ACTION_TIMEOUT_TICKS = 30;

    private Minecraft mc = Minecraft.getInstance();
    private final PacketWindow window = PacketWindow.INSTANCE;

    // Serialized, owner-scoped window-click queue. No module implements its own tick jitter.
    private final Deque<QueuedAction> queue = new ArrayDeque<>();
    private InventorySwapPolicy defaultPolicy = InventorySwapPolicy.NONE;
    private InventorySearchScope defaultScope = InventorySearchScope.FULL;
    private InventorySwapVisibility defaultVisibility = InventorySwapVisibility.SILENT;
    private boolean restoreByDefault = true;
    private boolean preferHotbar = true;
    private boolean multitask = false;
    private int legitWaitTicks = DEFAULT_LEGIT_WAIT_TICKS;
    private int strictInventoryWaitTicks = DEFAULT_STRICT_INVENTORY_WAIT_TICKS;
    private int strictMovementLockTicks = DEFAULT_STRICT_MOVEMENT_LOCK_TICKS;
    private int lastPolicyActionTick = Integer.MIN_VALUE;
    private int queuedMinTicks = DEFAULT_QUEUE_MIN_TICKS;
    private int queuedMaxTicks = DEFAULT_QUEUE_MAX_TICKS;
    private int maxQueuedActions = DEFAULT_QUEUE_CAPACITY;
    private int actionTimeoutTicks = DEFAULT_ACTION_TIMEOUT_TICKS;
    private UUID queuedPlayerUuid;
    private LocalPlayer queuedPlayer;
    private ClientLevel queuedLevel;

    /** Carried slot the server holds, from our own packets and the server's held-slot updates; -1 unknown. */
    private int lastServerSelectedSlot = -1;
    /** Last outgoing selection for diagnostics. A server correction takes precedence. */
    private int lastOutgoingCarriedSlot = -1;
    /** Slot held for the duration of a one-shot use; reconcile restores the server slot once it clears. */
    private int silentSlot = -1;
    /** The server slot is off the desired slot because the restore was not allowed yet (sent at the next safe point). */
    private boolean restorePending;
    private int clientRestoreSlot = -1;
    /** Raw client slot expected while a deferred restore waits; a different value means the player scrolled manually. */
    private int restoreExpectedClientSlot = -1;
    /** Slot requested by {@link #selectHotbar} while the packet window was closed; sent at the next legal tick start. */
    private int pendingSelectSlot = -1;
    /** Client slot observed when the deferred request was queued, to detect a manual scroll. */
    private int pendingSelectClientSlot = -1;
    /** True once the deferred slot reached the server; the client slot follows on confirmation or next tick start. */
    private boolean pendingSelectSent;
    private int pendingSelectSentSerial = Integer.MIN_VALUE;
    /** Original slot of a deferred select committed this tick, so callers can still restore their previous slot. */
    private int lastDeferredSelectTarget = -1;
    private int lastDeferredSelectOrigin = -1;
    private int lastDeferredSelectSerial = Integer.MIN_VALUE;
    private int clientTickSerial;
    /** Test-only slot transport; null in production so the live player and connection are used. */
    private SlotIo slotIo;
    private int oneShotDepth;
    private int internalSwapDepth;
    private int clientViewDepth;
    private HotbarLease hotbarLease;
    private InventoryLease inventoryLease;
    private Object inventoryActionOwner;
    private int movementLockTicks;
    private boolean sendingLockedInput;
    private long sentWindowClicks;
    private long manualInputRevision;
    private int trackedContainerId;
    private int lastContainerStateId;
    private int playerInventoryStateId;
    private boolean syntheticInventoryOpen;
    private boolean screenOpenOverrideForTest;
    private boolean screenOpenForTest;

    private InventorySwap() {
    }

    void setMinecraftForTest(Minecraft testMc) {
        this.mc = testMc != null ? testMc : Minecraft.getInstance();
    }

    interface SlotIo {
        boolean available();

        int clientSlot();

        void setClientSlot(int slot);

        void sendCarriedItem(int slot);

        void syncGameModeSlot(int slot);
    }

    void installSlotIoForTest(SlotIo io) {
        this.slotIo = io;
    }

    int pendingSelectSlotForTest() {
        return pendingSelectSlot;
    }

    boolean pendingSelectSentForTest() {
        return pendingSelectSent;
    }

    boolean itemUseAvailableForTest() {
        return itemUseAvailable(null);
    }

    void beginClientTickForTest() {
        clientTickSerial++;
        tick();
    }

    boolean runHotbarUseForTest(int slot, Runnable action, boolean silent, boolean restore) {
        Object previousOwner = inventoryActionOwner;
        inventoryActionOwner = null;
        beginInternalSwap();
        try {
            return runHotbarUse(slot, action, silent, restore);
        } finally {
            endInternalSwap();
            inventoryActionOwner = previousOwner;
        }
    }

    int trackedContainerId() {
        return trackedContainerId;
    }

    int lastContainerStateId() {
        return lastContainerStateId;
    }

    int playerInventoryStateId() {
        return playerInventoryStateId;
    }

    void setScreenOpenForTest(boolean open) {
        this.screenOpenOverrideForTest = true;
        this.screenOpenForTest = open;
    }

    void clearScreenOpenOverrideForTest() {
        this.screenOpenOverrideForTest = false;
        this.screenOpenForTest = false;
    }

    void setLeaseOrSilentForTest(int slot, boolean restore) {
        this.silentSlot = slot;
        this.restorePending = restore;
    }

    boolean shouldUseEffectiveSelectedSlotForTest() {
        return shouldUseEffectiveSelectedSlot();
    }

    boolean isServerSyncedMenuForTest(AbstractContainerMenu handler, LocalPlayer player) {
        return isServerSyncedMenu(handler, player);
    }

    boolean isSyntheticInventoryOpen() {
        return syntheticInventoryOpen;
    }

    boolean isRestorePending() {
        return restorePending;
    }

    int lastServerSelectedSlot() {
        return lastServerSelectedSlot;
    }

    int lastOutgoingCarriedSlot() {
        return lastOutgoingCarriedSlot;
    }

    void resetForTest() {
        resetSessionState();
        clientTickSerial = 0;
        movementLockTicks = 0;
        sendingLockedInput = false;
        sentWindowClicks = 0L;
        oneShotDepth = 0;
        internalSwapDepth = 0;
        clientViewDepth = 0;
        inventoryActionOwner = null;
        defaultPolicy = InventorySwapPolicy.NONE;
        defaultScope = InventorySearchScope.FULL;
        defaultVisibility = InventorySwapVisibility.SILENT;
        restoreByDefault = true;
        preferHotbar = true;
        multitask = false;
        legitWaitTicks = DEFAULT_LEGIT_WAIT_TICKS;
        strictInventoryWaitTicks = DEFAULT_STRICT_INVENTORY_WAIT_TICKS;
        strictMovementLockTicks = DEFAULT_STRICT_MOVEMENT_LOCK_TICKS;
        queuedMinTicks = DEFAULT_QUEUE_MIN_TICKS;
        queuedMaxTicks = DEFAULT_QUEUE_MAX_TICKS;
        maxQueuedActions = DEFAULT_QUEUE_CAPACITY;
        actionTimeoutTicks = DEFAULT_ACTION_TIMEOUT_TICKS;
        lastPolicyActionTick = Integer.MIN_VALUE;
    }

    int movementLockTicksForTest() {
        return movementLockTicks;
    }

    int legitWaitTicks() {
        return legitWaitTicks;
    }

    int strictInventoryWaitTicks() {
        return strictInventoryWaitTicks;
    }

    int strictMovementLockTicks() {
        return strictMovementLockTicks;
    }

    int queuedActionCount() {
        return queue.size();
    }

    void requestPolicyMovementLockForTest() {
        requestPolicyMovementLock();
    }

    void ageAndExpireQueueForTest() {
        expireTimedOutActions();
    }

    void guardOutgoingCarriedSlotForTest(PacketEvent.Send event) {
        guardOutgoingCarriedSlot(event);
    }

    void onCarriedSlotSendForTest(PacketEvent.Send event) {
        onCarriedSlotSend(event);
    }

    void handleIncomingPacketSyncForTest(Object packet) {
        if (packet instanceof ClientboundSetHeldSlotPacket(int slot)) {
            acceptServerSelection(slot);
        } else if (packet instanceof ClientboundLoginPacket || packet instanceof ClientboundRespawnPacket) {
            resetSessionState();
        } else if (packet instanceof ClientboundOpenScreenPacket open) {
            trackedContainerId = open.getContainerId();
            lastContainerStateId = 0;
            syntheticInventoryOpen = false;
        } else if (packet instanceof ClientboundContainerClosePacket close) {
            if (close.getContainerId() == trackedContainerId) {
                trackedContainerId = 0;
                lastContainerStateId = playerInventoryStateId;
                syntheticInventoryOpen = false;
            } else if (close.getContainerId() == 0) {
                syntheticInventoryOpen = false;
            }
        } else if (packet instanceof ClientboundContainerSetContentPacket content) {
            if (content.containerId() == 0) {
                playerInventoryStateId = content.stateId();
            }
            if (content.containerId() == trackedContainerId) {
                lastContainerStateId = content.stateId();
            }
        } else if (packet instanceof ClientboundContainerSetSlotPacket slotPacket) {
            if (slotPacket.getContainerId() == 0) {
                playerInventoryStateId = slotPacket.getStateId();
            }
            if (slotPacket.getContainerId() == trackedContainerId) {
                lastContainerStateId = slotPacket.getStateId();
            }
        }
    }

    void noteInternalClickSentForTest(int containerId, boolean screenOpen) {
        sentWindowClicks++;
        if (containerId == 0 && !screenOpen) {
            syntheticInventoryOpen = true;
        }
    }

    boolean maybeCloseSyntheticInventoryForTest(boolean screenOpen, boolean xcarryEnabled, boolean clickAllowed,
                                                Consumer<ServerboundContainerClosePacket> sender) {
        if (!syntheticInventoryOpen) return false;
        if (screenOpen) {
            syntheticInventoryOpen = false;
            return false;
        }
        if (hasQueuedPlayerInventoryClick()) return false;
        if (xcarryEnabled || !clickAllowed) return false;
        sender.accept(new ServerboundContainerClosePacket(0));
        syntheticInventoryOpen = false;
        return true;
    }

    boolean enqueueForTest(Object owner, InventoryActionKind kind, int expectedContainerId,
                           BooleanSupplier valid, Runnable action, Runnable onCancel) {
        if (!hasQueueCapacity()) return false;
        queue.addLast(new QueuedAction(owner, kind, false, valid, action, onCancel, 0, expectedContainerId));
        return true;
    }

    void resetSessionStateForTest() {
        resetSessionState();
    }

    static boolean sessionMatches(UUID boundUuid, Object boundPlayer, Object boundLevel,
                                  UUID currentUuid, Object currentPlayer, Object currentLevel) {
        return boundUuid != null && boundUuid.equals(currentUuid)
                && boundPlayer == currentPlayer && boundLevel == currentLevel;
    }

    boolean tickSingleQueuedForTest(int currentContainerId, boolean deadOrDying, boolean clickAllowed) {
        if (deadOrDying) {
            clearQueue();
            return false;
        }
        QueuedAction queued = queue.peekFirst();
        if (queued == null) return false;
        if (!queued.isValid() || (isWindowKind(queued.kind) && currentContainerId != queued.expectedContainerId)) {
            queue.removeFirst();
            queued.cancel();
            return false;
        }
        if (isWindowKind(queued.kind) && !clickAllowed) return false;
        queue.removeFirst();
        runGuarded(queued.owner, queued.action);
        return true;
    }

    boolean verifySingleClickForTest(AbstractContainerMenu handler, boolean requireEmptyCarried,
                                     Runnable clickAction) {
        if (handler == null) return false;
        if (requireEmptyCarried && !handler.getCarried().isEmpty()) return false;
        long sentBefore = sentWindowClicks;
        clickAction.run();
        return sentWindowClicks == sentBefore + 1 && (!requireEmptyCarried || handler.getCarried().isEmpty());
    }

    boolean verifyPickupSwapWithRecoveryForTest(AbstractContainerMenu handler, int slotA, int slotB,
                                                Runnable click1, Runnable click2, Runnable click3,
                                                Consumer<Integer> recoveryClick) {
        if (handler == null || !handler.getCarried().isEmpty()) return false;
        long sentBefore = sentWindowClicks;
        click1.run();
        if (sentWindowClicks != sentBefore + 1) {
            if (!handler.getCarried().isEmpty()) recoveryClick.accept(slotA);
            return false;
        }
        click2.run();
        if (sentWindowClicks != sentBefore + 2) {
            if (!handler.getCarried().isEmpty()) recoveryClick.accept(slotA);
            return false;
        }
        click3.run();
        boolean ok = sentWindowClicks == sentBefore + 3 && handler.getCarried().isEmpty();
        if (!ok && !handler.getCarried().isEmpty()) {
            recoveryClick.accept(slotA);
        }
        return ok;
    }

    static boolean prefersClickSwapForEndpoints(int firstInvIndex, int secondInvIndex) {
        return isHotbarSlot(firstInvIndex) || isHotbarSlot(secondInvIndex)
                || firstInvIndex == OFFHAND_SWAP_BUTTON || secondInvIndex == OFFHAND_SWAP_BUTTON;
    }

    private void resetSessionState() {
        lastServerSelectedSlot = -1;
        lastOutgoingCarriedSlot = -1;
        lastPolicyActionTick = Integer.MIN_VALUE;
        silentSlot = -1;
        restorePending = false;
        clientRestoreSlot = -1;
        restoreExpectedClientSlot = -1;
        clearPendingSelect();
        clearDeferredSelectOrigin();
        hotbarLease = null;
        inventoryLease = null;
        syntheticInventoryOpen = false;
        trackedContainerId = 0;
        lastContainerStateId = 0;
        playerInventoryStateId = 0;
        movementLockTicks = 0;
        sendingLockedInput = false;
        screenOpenOverrideForTest = false;
        screenOpenForTest = false;
        clearQueue();
    }

    public static int mapInventoryToScreenSlot(int inventorySlot) {
        LocalPlayer player = INSTANCE.mc.player;
        AbstractContainerMenu handler = player != null ? player.containerMenu : null;
        Container inventory = player != null ? player.getInventory() : null;
        return mapInventoryToScreenSlot(handler, inventory, inventorySlot);
    }

    public static int mapInventoryToScreenSlot(AbstractContainerMenu handler, Container playerInventory, int inventorySlot) {
        if (inventorySlot < 0 || inventorySlot >= 41) return -1;
        return InventoryComponentMap.menuSlotFor(handler, playerInventory, inventorySlot);
    }

    public static int mapHotbarToScreenSlot(int hotbarSlot) {
        if (!isHotbarSlot(hotbarSlot)) return -1;
        return mapInventoryToScreenSlot(hotbarSlot);
    }

    public static int playerInventoryStart(AbstractContainerMenu handler) {
        if (handler == null) return -1;
        LocalPlayer player = INSTANCE.mc.player;
        if (player == null) return -1;
        int min = Integer.MAX_VALUE;
        for (int id = 0; id < handler.slots.size(); id++) {
            int inventoryIndex = InventoryComponentMap.playerInventoryIndex(handler, id, player);
            if (inventoryIndex >= 9 && inventoryIndex < 36) min = Math.min(min, id);
        }
        return min == Integer.MAX_VALUE ? -1 : min;
    }

    public static int hotbarStart(AbstractContainerMenu handler) {
        if (handler == null) return -1;
        LocalPlayer player = INSTANCE.mc.player;
        if (player == null) return -1;
        int min = Integer.MAX_VALUE;
        for (int id = 0; id < handler.slots.size(); id++) {
            int inventoryIndex = InventoryComponentMap.playerInventoryIndex(handler, id, player);
            if (inventoryIndex >= 0 && inventoryIndex < 9) min = Math.min(min, id);
        }
        return min == Integer.MAX_VALUE ? -1 : min;
    }

    private static boolean isHotbarSlot(int slot) {
        return slot >= 0 && slot <= 8;
    }

    private static boolean isSwapButton(int button) {
        return isHotbarSlot(button) || button == OFFHAND_SWAP_BUTTON;
    }

    private static boolean isWindowKind(InventoryActionKind kind) {
        return kind == InventoryActionKind.INVENTORY_CLICK || kind == InventoryActionKind.INVENTORY_CLOSE;
    }

    @EventHandler
    private void onPacketSend(PacketEvent.Send event) {
        if (event.isCancelled()) return;
        Object packet = event.getPacket();
        if (packet instanceof ServerboundPlayerInputPacket(Input input)) {
            if (isMovementLocked() && !sendingLockedInput && PacketWindow.isMovingOrSneaking(input)
                    && mc.getConnection() != null) {
                event.cancel();
                sendingLockedInput = true;
                try {
                    mc.getConnection().send(new ServerboundPlayerInputPacket(
                            new Input(false, false, false, false, false, false, false)
                    ));
                } finally {
                    sendingLockedInput = false;
                }
            }
        }
    }

    @EventHandler(priority = 20000)
    private void guardOutgoingCarriedSlot(PacketEvent.Send event) {
        if (event.isCancelled() || !(event.getPacket() instanceof ServerboundSetCarriedItemPacket packet)) return;
        if (isHotbarSlot(packet.getSlot()) && packet.getSlot() != lastServerSelectedSlot
                && carriedSlotAllowed()) return;
        event.cancel();

        if (isHotbarSlot(packet.getSlot()) && packet.getSlot() != lastServerSelectedSlot) {
            if (restorePending && isHotbarSlot(clientRestoreSlot)
                    && clientSelectedSlot() != restoreExpectedClientSlot) {
                clientRestoreSlot = -1;
                restoreExpectedClientSlot = -1;
            }
            restorePending = true;
        }
    }

    @EventHandler(priority = -20001)
    private void onCarriedSlotSend(PacketEvent.Send event) {
        if (event.getPacket() instanceof ServerboundContainerClickPacket click && DebugLog.isEnabled()) {
            DebugLog.debug("[Inventory] click menu={} state={} slot={} button={} input={} actor={} cancelled={}",
                    click.containerId(), click.stateId(), click.slotNum(), click.buttonNum(), click.containerInput(),
                    !isInternalSwap() ? "manual" : inventoryActionOwner == null ? "internal" :
                            inventoryActionOwner.getClass().getSimpleName(), event.isCancelled());
        }
        if (event.isCancelled()) return;
        if (event.getPacket() instanceof ServerboundSetCarriedItemPacket packet) {
            lastServerSelectedSlot = packet.getSlot();
            lastOutgoingCarriedSlot = packet.getSlot();
            if (packet.getSlot() != lastDeferredSelectTarget) clearDeferredSelectOrigin();
            if (pendingSelectSent && isHotbarSlot(pendingSelectSlot)
                    && packet.getSlot() != pendingSelectSlot) {
                clearPendingSelect();
            }
        } else if (event.getPacket() instanceof ServerboundContainerClickPacket click) {
            sentWindowClicks++;
            if (click.containerId() == 0) {
                if (isInternalSwap() && !isAnyScreenOpen()) {
                    syntheticInventoryOpen = true;
                } else {
                    syntheticInventoryOpen = false;
                }
            }
        } else if (event.getPacket() instanceof ServerboundContainerClosePacket close) {
            if (close.getContainerId() == 0) {
                syntheticInventoryOpen = false;
            }
            if (close.getContainerId() == trackedContainerId) {
                trackedContainerId = 0;
                lastContainerStateId = playerInventoryStateId;
            }
        }
    }

    @EventHandler(priority = Integer.MAX_VALUE)
    private void onWorldChange(WorldChangeEvent event) {
        resetSessionState();
        InventorySlotLocks.clearAll();
    }

    @EventHandler
    private void onPacketReceive(PacketEvent.Receive event) {
        Object packet = event.getPacket();
        // The server moves the held slot itself on join, respawn and pick-block (server-side since 1.21.4).
        // Without tracking it, a swap to that slot is skipped as "already selected" and uses the wrong item.
        // Receive fires on the netty thread, so hop to the client thread before touching swap state.
        if (packet instanceof ClientboundSetHeldSlotPacket(int slot)) {
            mc.execute(() -> acceptServerSelection(slot));
        } else if (packet instanceof ClientboundLoginPacket || packet instanceof ClientboundRespawnPacket) {
            mc.execute(() -> {
                resetSessionState();
                InventorySlotLocks.clearAll();
            });
        } else if (packet instanceof ClientboundOpenScreenPacket open) {
            int cid = open.getContainerId();
            mc.execute(() -> {
                trackedContainerId = cid;
                lastContainerStateId = 0;
                syntheticInventoryOpen = false;
            });
        } else if (packet instanceof ClientboundContainerClosePacket close) {
            int cid = close.getContainerId();
            mc.execute(() -> {
                if (cid == trackedContainerId) {
                    trackedContainerId = 0;
                    lastContainerStateId = playerInventoryStateId;
                    syntheticInventoryOpen = false;
                } else if (cid == 0) {
                    syntheticInventoryOpen = false;
                }
            });
        } else if (packet instanceof ClientboundContainerSetContentPacket content) {
            int cid = content.containerId();
            int sid = content.stateId();
            if (DebugLog.isEnabled()) DebugLog.debug("[Inventory] full sync menu={} state={}", cid, sid);
            mc.execute(() -> {
                if (cid == 0) {
                    playerInventoryStateId = sid;
                }
                if (cid == trackedContainerId) {
                    lastContainerStateId = sid;
                }
            });
        } else if (packet instanceof ClientboundContainerSetSlotPacket slotPacket) {
            int cid = slotPacket.getContainerId();
            int sid = slotPacket.getStateId();
            if (DebugLog.isEnabled()) DebugLog.debug("[Inventory] slot sync menu={} state={} slot={}", cid, sid, slotPacket.getSlot());
            mc.execute(() -> {
                if (cid == 0) {
                    playerInventoryStateId = sid;
                }
                if (cid == trackedContainerId) {
                    lastContainerStateId = sid;
                }
            });
        }
    }

    /** Retries restores at tick start; the packet window also checks the preceding movement timestamp. */
    @EventHandler(priority = Integer.MAX_VALUE - 1)
    private void onGameTick(GameTickEvent event) {
        clientTickSerial++;
        tick();
        if (movementLockTicks > 0) {
            movementLockTicks--;
        }
        tickQueue();
    }

    @EventHandler(priority = -10000)
    private void onMovementInput(MovementInputEvent event) {
        if (!isMovementLocked()) return;

        event.setForward(false);
        event.setBackward(false);
        event.setLeft(false);
        event.setRight(false);
        event.setJump(false);
        event.setSneak(false);
        event.setSprint(false);
    }

    @EventHandler(priority = -10000)
    private void onSprintControl(SprintControlEvent event) {
        if (isMovementLocked()) {
            event.setSprint(false);
        }
    }

    /** Expires leases and sends any pending held-slot restore that is allowed right now. Safe to call every tick. */
    public void tick() {
        // tickQueue drops a dead player's pending work later in this tick, after reconciliation would send it.
        if (mc != null && mc.player != null && (mc.isPaused() || mc.player.isDeadOrDying())) return;
        activeLease();
        activeInventoryLease();
        reconcileServerSlot();
    }

    /**
     * True while the game draws or animates what the player sees (hand, hotbar, item name popup)
     * or reads the scroll wheel. Those paths get the real client slot, so a hotbar lease or silent
     * swap stays server-side instead of flashing the tool in hand.
     */
    public boolean isClientView() {
        return clientViewDepth > 0;
    }

    public void beginClientView() {
        clientViewDepth++;
    }

    public void endClientView() {
        if (clientViewDepth > 0) clientViewDepth--;
    }

    public boolean isInternalSwap() {
        return internalSwapDepth > 0;
    }

    /** Owner identity is set only while an inventory action is actually executing. */
    public Object executingActionOwner() {
        return internalSwapDepth > 0 ? inventoryActionOwner : null;
    }

    public boolean hasPendingActions() {
        return !queue.isEmpty();
    }

    /** A queued transaction is executed at most once and only while its owner still needs it. */
    public boolean enqueueInventoryAction(Object owner, InventoryActionKind kind, boolean priority,
                                          BooleanSupplier valid, Runnable action, Runnable onCancel) {
        if (owner == null || action == null) return false;
        if (!inventoryAccessAllowed(owner)) return false;
        if (isWindowKind(kind) && (mc == null || mc.player == null || !isServerSyncedMenu(mc.player.containerMenu, mc.player))) {
            return false;
        }
        if (hasQueuedInventoryAction(owner, kind)) return false;
        if (!hasQueueCapacity()) return false;
        return enqueue(new QueuedAction(owner, kind, priority, valid, action, onCancel, randomQueuedDelay(),
                captureExpectedContainerId(kind)));
    }

    public boolean hasQueuedInventoryAction(Object owner, InventoryActionKind kind) {
        for (QueuedAction action : queue) {
            if (action.owner == owner && (kind == null || action.kind == kind)) return true;
        }
        return false;
    }

    public long manualInputRevision() {
        return manualInputRevision;
    }

    public void onManualContainerInput(int containerId) {
        manualInputRevision++;
        if (queue.isEmpty()) return;
        // A manual edit invalidates slot snapshots even when the menu ID stays the same.
        List<QueuedAction> cancelled = null;
        for (Iterator<QueuedAction> it = queue.iterator(); it.hasNext();) {
            QueuedAction pending = it.next();
            if (pending.expectedContainerId == containerId && isWindowKind(pending.kind)) {
                it.remove();
                if (cancelled == null) cancelled = new ArrayList<>();
                cancelled.add(pending);
            }
        }
        cancelAllSafely(cancelled);
    }

    public void cancelQueuedInventoryActions(Object owner) {
        cancelQueuedInventoryActions(owner, null);
    }

    public void cancelQueuedInventoryActions(Object owner, InventoryActionKind kind) {
        if (owner == null || queue.isEmpty()) return;
        List<QueuedAction> cancelled = null;
        for (Iterator<QueuedAction> it = queue.iterator(); it.hasNext();) {
            QueuedAction pending = it.next();
            if (pending.owner != owner || kind != null && pending.kind != kind) continue;
            it.remove();
            if (cancelled == null) cancelled = new ArrayList<>();
            cancelled.add(pending);
        }
        cancelAllSafely(cancelled);
    }

    public void setDefaultPolicy(InventorySwapPolicy policy) {
        InventorySwapPolicy next = policy != null ? policy : InventorySwapPolicy.NONE;
        if (next != defaultPolicy) {
            // A new policy must not inherit the previous policy's pacing deadline.
            lastPolicyActionTick = Integer.MIN_VALUE;
        }
        defaultPolicy = next;
    }

    public void setDefaultScope(InventorySearchScope scope) {
        defaultScope = scope != null ? scope : InventorySearchScope.FULL;
    }

    public void setDefaultVisibility(InventorySwapVisibility visibility) {
        defaultVisibility = visibility != null ? visibility : InventorySwapVisibility.SILENT;
    }

    public void setRestoreByDefault(boolean restore) {
        restoreByDefault = restore;
    }

    public void setPreferHotbar(boolean prefer) {
        preferHotbar = prefer;
    }

    public void setMultitask(boolean enabled) {
        multitask = enabled;
    }

    public boolean isMultitask() {
        return multitask;
    }

    public void setLegitWaitTicks(int ticks) {
        legitWaitTicks = clamp(ticks, MIN_POLICY_TICKS, MAX_POLICY_TICKS);
    }

    public void setStrictInventoryWaitTicks(int ticks) {
        strictInventoryWaitTicks = clamp(ticks, MIN_POLICY_TICKS, MAX_POLICY_TICKS);
    }

    public void setStrictMovementLockTicks(int ticks) {
        strictMovementLockTicks = clamp(ticks, MIN_POLICY_TICKS, MAX_POLICY_TICKS);
    }

    public void setMaxQueuedActions(int max) {
        maxQueuedActions = clamp(max, MIN_QUEUE_CAPACITY, MAX_QUEUE_CAPACITY);
    }

    public int maxQueuedActions() {
        return maxQueuedActions;
    }

    public void setActionTimeoutTicks(int ticks) {
        actionTimeoutTicks = clamp(ticks, MIN_ACTION_TIMEOUT_TICKS, MAX_ACTION_TIMEOUT_TICKS);
    }

    public int actionTimeoutTicks() {
        return actionTimeoutTicks;
    }

    public int queuedMinTicks() {
        return queuedMinTicks;
    }

    public String diagnosticState() {
        LocalPlayer player = mc != null ? mc.player : null;
        return "policy=" + defaultPolicy + " scope=" + defaultScope + " preferHotbar=" + preferHotbar
                + " visibility=" + defaultVisibility + " restoreDefault=" + restoreByDefault
                + " legitWaitTicks=" + legitWaitTicks + " strictInventoryWaitTicks=" + strictInventoryWaitTicks
                + " strictMovementLockTicks=" + strictMovementLockTicks
                + " queueRange=" + queuedMinTicks + "-" + queuedMaxTicks + " queueLimit=" + maxQueuedActions
                + " queueTimeout=" + actionTimeoutTicks + " multitask=" + multitask
                + " clientSlot=" + clientSelectedSlot() + " serverSlot=" + lastServerSelectedSlot
                + " silentSlot=" + silentSlot + " restorePending=" + restorePending
                + " inventoryLease=" + (activeInventoryLease() != null) + " hotbarLease=" + (activeLease() != null)
                + " queued=" + queue.size() + " movementLock=" + movementLockTicks
                + " policyReady=" + policyReady() + " slotAllowed=" + carriedSlotAllowed()
                + " postMovement=" + window.isPostMovement() + " oneShot=" + oneShotDepth
                + " container=" + (player == null || player.containerMenu == null ? -1 : player.containerMenu.containerId);
    }

    public int combatSearchEnd() {
        return combatHotbarOnly() ? 9 : 36;
    }

    public boolean combatHotbarOnly() {
        return defaultPolicy == InventorySwapPolicy.GRIM_STRICT;
    }

    /**
     * Only NONE skips the packet-window movement gate. VULCAN uses the same stationary/movement lock gate
     * as LEGIT and GRIM_STRICT but applies no extra inter-action delay.
     */
    public boolean allowsDirectCombatSwap() {
        return defaultPolicy == InventorySwapPolicy.NONE;
    }

    private boolean windowClickAllowed() {
        InventoryMove invMove = Modules.get(InventoryMove.class);
        if (invMove != null && invMove.isEnabled() && invMove.hasHeldClicks()) return false;
        return allowsDirectCombatSwap() || window.windowClickAllowed(isMovementLocked());
    }

    private int captureExpectedContainerId(InventoryActionKind kind) {
        if (!isWindowKind(kind)) return -1;
        LocalPlayer player = mc.player;
        return player != null && player.containerMenu != null ? player.containerMenu.containerId : 0;
    }

    private boolean hasQueuedPlayerInventoryClick() {
        for (QueuedAction action : queue) {
            if (action.kind == InventoryActionKind.INVENTORY_CLICK && action.expectedContainerId == 0) {
                return true;
            }
        }
        return false;
    }

    private void maybeCloseSyntheticInventory() {
        if (!syntheticInventoryOpen) return;
        if (mc == null || mc.player == null || mc.getConnection() == null) return;
        if (isAnyScreenOpen()
                || mc.player.containerMenu != mc.player.inventoryMenu
                || (mc.player.containerMenu != null && !mc.player.containerMenu.getCarried().isEmpty())) {
            syntheticInventoryOpen = false;
            return;
        }
        if (hasQueuedPlayerInventoryClick()) return;
        if (Modules.enabled(XCarry.class)) return;
        if (!windowClickAllowed()) return;
        mc.getConnection().send(new ServerboundContainerClosePacket(0));
        syntheticInventoryOpen = false;
    }

    private boolean isAnyScreenOpen() {
        if (screenOpenOverrideForTest) return screenOpenForTest;
        return ClientScreen.current(mc) != null;
    }

    private boolean isServerSyncedMenu(AbstractContainerMenu handler, LocalPlayer player) {
        if (handler == null || player == null) return false;
        if (ClientScreen.current(mc) instanceof CreativeModeInventoryScreen) return false;
        return handler.containerId != 0 || handler == player.inventoryMenu;
    }

    /** Routes {@code player.closeContainer()} through the serialized queue with containerId verification. */
    public boolean closeContainer(Object owner) {
        LocalPlayer player = mc.player;
        if (player == null || player.containerMenu == null) return false;
        int expectedId = player.containerMenu.containerId;
        return command(owner, InventoryActionKind.INVENTORY_CLOSE, () -> {
            LocalPlayer current = mc.player;
            if (current == null || current.containerMenu == null || current.containerMenu.containerId != expectedId) {
                return;
            }
            current.closeContainer();
            if (expectedId == 0) syntheticInventoryOpen = false;
        });
    }

    int policyWaitTicks() {
        return switch (defaultPolicy) {
            case NONE, VULCAN -> 0;
            case LEGIT -> legitWaitTicks;
            case GRIM_STRICT -> strictInventoryWaitTicks;
        };
    }

    private boolean policyReady() {
        LocalPlayer player = mc != null ? mc.player : null;
        if (player == null) return false;
        int delay = policyWaitTicks();
        if (lastPolicyActionTick > player.tickCount) lastPolicyActionTick = Integer.MIN_VALUE;
        return lastPolicyActionTick == Integer.MIN_VALUE || delay == 0
                || player.tickCount - lastPolicyActionTick >= delay;
    }

    private void notePolicyAction() {
        if (mc.player != null) lastPolicyActionTick = mc.player.tickCount;
    }

    public int queuedMaxTicks() {
        return queuedMaxTicks;
    }

    public void setQueuedDelayRange(int minimum, int maximum) {
        int low = clamp(Math.min(minimum, maximum), MIN_QUEUE_DELAY_TICKS, MAX_QUEUE_DELAY_TICKS);
        int high = clamp(Math.max(minimum, maximum), MIN_QUEUE_DELAY_TICKS, MAX_QUEUE_DELAY_TICKS);
        queuedMinTicks = low;
        queuedMaxTicks = Math.max(low, high);
    }

    int randomQueuedDelay() {
        return queuedMinTicks == queuedMaxTicks ? queuedMinTicks
                : ThreadLocalRandom.current().nextInt(queuedMinTicks, queuedMaxTicks + 1);
    }

    private boolean hasQueueCapacity() {
        return maxQueuedActions > 0 && queue.size() < maxQueuedActions;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private boolean enqueue(QueuedAction queued) {
        LocalPlayer player = mc.player;
        if (player == null || mc.getConnection() == null) return false;
        if (!hasQueueCapacity()) return false;
        UUID uuid = player.getUUID();
        if (queuedPlayerUuid != null
                && !sessionMatches(queuedPlayerUuid, queuedPlayer, queuedLevel, uuid, player, mc.level)) {
            clearQueue();
        }
        queuedPlayerUuid = uuid;
        queuedPlayer = player;
        queuedLevel = mc.level;
        if (queued.priority) {
            // Priority goes ahead of normal requests but never skips its sampled delay; FIFO among priority ones.
            Deque<QueuedAction> reordered = new ArrayDeque<>();
            while (!queue.isEmpty() && queue.peekFirst().priority) reordered.addLast(queue.removeFirst());
            reordered.addLast(queued);
            reordered.addAll(queue);
            queue.clear();
            queue.addAll(reordered);
        } else {
            queue.addLast(queued);
        }
        return true;
    }

    private void tickQueue() {
        LocalPlayer player = mc != null ? mc.player : null;
        if (player == null || mc.level == null || mc.getConnection() == null || mc.isPaused()
                || player.isDeadOrDying()
                || queuedPlayerUuid != null && !sessionMatches(queuedPlayerUuid, queuedPlayer, queuedLevel,
                        player.getUUID(), player, mc.level)) {
            if (player != null && player.isDeadOrDying()) {
                hotbarLease = null;
                inventoryLease = null;
                silentSlot = -1;
                restorePending = false;
                clientRestoreSlot = -1;
                restoreExpectedClientSlot = -1;
                clearPendingSelect();
                clearDeferredSelectOrigin();
                movementLockTicks = 0;
                syntheticInventoryOpen = false;
            }
            clearQueue();
            return;
        }
        expireTimedOutActions();
        QueuedAction queued = queue.peekFirst();
        if (queued == null) {
            maybeCloseSyntheticInventory();
            return;
        }
        if (!queued.isValid() || (isWindowKind(queued.kind)
                && (player.containerMenu == null || player.containerMenu.containerId != queued.expectedContainerId
                || !isServerSyncedMenu(player.containerMenu, player)))) {
            queue.removeFirst();
            queued.cancel();
            maybeCloseSyntheticInventory();
            return;
        }
        if (isWindowKind(queued.kind) && player.containerMenu != null && !player.containerMenu.getCarried().isEmpty()) {
            // Never run an automated click on top of a player's manual cursor stack.
            return;
        }
        if (queued.waitTicks > 0) {
            queued.waitTicks--;
            return;
        }
        if (!policyReady()) return;
        if (isWindowKind(queued.kind)) {
            if (!inventoryAccessAllowed(queued.owner)) return;
            if (!windowClickAllowed()) {
                requestPolicyMovementLock();
                return;
            }
        } else if (queued.kind == InventoryActionKind.USE_ITEM) {
            if (mc.gameMode == null || !queuedUseReady(queued.owner, player.isUsingItem(), mc.gameMode.isDestroying())) {
                return;
            }
        } else if (!window.actionAllowed(queued.kind)) {
            return;
        }
        queue.removeFirst();
        runGuarded(queued.owner, queued.action);
        notePolicyAction();
        maybeCloseSyntheticInventory();
    }

    /** A queued consume can outlive its original slot or lease. Wait for vanilla to finish a manual scroll. */
    boolean queuedUseReady(Object owner, boolean usingItem, boolean mining) {
        return window.canStartHandUse(usingItem, mining) && inventoryAccessAllowed(owner)
                && activeLease() == null && oneShotDepth == 0 && !restorePending
                && !isHotbarSlot(silentSlot) && !isHotbarSlot(pendingSelectSlot)
                && (isHotbarSlot(lastServerSelectedSlot)
                    ? lastServerSelectedSlot == clientSelectedSlot() : vanillaSlotSyncAllowed());
    }

    private void expireTimedOutActions() {
        if (queue.isEmpty()) return;
        List<QueuedAction> expired = null;
        for (Iterator<QueuedAction> it = queue.iterator(); it.hasNext();) {
            QueuedAction pending = it.next();
            pending.ageTicks++;
            if (actionTimeoutTicks > 0 && pending.ageTicks > actionTimeoutTicks) {
                it.remove();
                if (expired == null) expired = new ArrayList<>();
                expired.add(pending);
            }
        }
        cancelAllSafely(expired);
    }

    private void clearQueue() {
        List<QueuedAction> cancelled = queue.isEmpty() ? null : new ArrayList<>(queue);
        queue.clear();
        queuedPlayerUuid = null;
        queuedPlayer = null;
        queuedLevel = null;
        cancelAllSafely(cancelled);
    }

    private static void cancelAllSafely(List<QueuedAction> cancelled) {
        if (cancelled == null) return;
        for (QueuedAction pending : cancelled) {
            try {
                pending.cancel();
            } catch (RuntimeException ignored) {
                // Isolate callback failures so remaining actions are still cancelled.
            }
        }
    }

    /** Last transmitted or server-corrected selection, falling back to the client before the first update. */
    public int serverSelectedSlot() {
        if (isHotbarSlot(lastServerSelectedSlot)) return lastServerSelectedSlot;
        return clientSelectedSlot();
    }

    /**
     * True only when {@code PlayerInventoryMixin} / {@code ensureHasSentCarriedItem} should observe a spoofed
     * silent/leased slot rather than the real client selection. Manual UI screens outside an active internal or
     * one-shot swap must always observe the player's real selected slot.
     */
    public boolean shouldUseEffectiveSelectedSlot() {
        if (isClientView()) return false;
        if (isAnyScreenOpen() && !isInternalSwap() && oneShotDepth == 0) return false;
        return isHotbarSlot(silentSlot) || activeLease() != null || restorePending
                || pendingSelectSent && isHotbarSlot(pendingSelectSlot);
    }

    /**
     * Slot vanilla item logic must treat as selected: the slot the server holds while a silent hold, a lease or a
     * deferred restore keeps it off the client's slot, otherwise the client's own.
     */
    public int effectiveSelectedSlot() {
        if (isHotbarSlot(silentSlot)) return serverSelectedSlot();
        HotbarLease active = activeLease();
        if (active != null) return isHotbarSlot(lastServerSelectedSlot) ? lastServerSelectedSlot : active.slot;
        if (pendingSelectSent && isHotbarSlot(pendingSelectSlot)) {
            return isHotbarSlot(lastServerSelectedSlot) ? lastServerSelectedSlot : pendingSelectSlot;
        }
        if (restorePending && isHotbarSlot(lastServerSelectedSlot)) return lastServerSelectedSlot;
        return clientSelectedSlot();
    }

    public int clientSelectedSlot() {
        if (slotIo != null) return slotIo.clientSlot();
        LocalPlayer player = mc != null ? mc.player : null;
        if (player == null) return 0;
        return ((PlayerInventoryAccessor) player.getInventory()).combatant$getSelectedSlot();
    }

    private boolean slotSessionAvailable() {
        return slotIo != null ? slotIo.available()
                : mc != null && mc.player != null && mc.getConnection() != null;
    }

    private void clearPendingSelect() {
        pendingSelectSlot = -1;
        pendingSelectClientSlot = -1;
        pendingSelectSent = false;
        pendingSelectSentSerial = Integer.MIN_VALUE;
    }

    private void rememberDeferredSelectOrigin(int target, int origin) {
        if (isHotbarSlot(target) && isHotbarSlot(origin) && target != origin) {
            lastDeferredSelectTarget = target;
            lastDeferredSelectOrigin = origin;
            lastDeferredSelectSerial = clientTickSerial;
        } else {
            clearDeferredSelectOrigin();
        }
    }

    private void clearDeferredSelectOrigin() {
        lastDeferredSelectTarget = -1;
        lastDeferredSelectOrigin = -1;
        lastDeferredSelectSerial = Integer.MIN_VALUE;
    }

    private void queuePendingSelect(int slot) {
        pendingSelectSlot = slot;
        pendingSelectClientSlot = clientSelectedSlot();
        pendingSelectSent = false;
        pendingSelectSentSerial = Integer.MIN_VALUE;
    }

    private boolean canQueuePendingSelect() {
        return oneShotDepth == 0 && activeLease() == null
                && !isHotbarSlot(silentSlot) && !restorePending;
    }

    /** Cancels a deferred {@link #selectHotbar} request; returns whether one was pending. */
    public boolean cancelPendingSelectSlot() {
        boolean pending = isHotbarSlot(pendingSelectSlot);
        // The client still shows the origin during the confirmation tick. Keep vanilla on the
        // transmitted slot until reconciliation can safely sync the latest manual selection.
        if (pendingSelectSent && lastServerSelectedSlot == pendingSelectSlot && slotSessionAvailable()
                && clientSelectedSlot() != pendingSelectSlot) {
            restorePending = true;
            clientRestoreSlot = -1;
            restoreExpectedClientSlot = -1;
        }
        clearPendingSelect();
        return pending;
    }

    /** Slot a deferred {@link #selectHotbar} request is waiting to select, or -1. */
    public int pendingSelectSlot() {
        return pendingSelectSlot;
    }

    /** Cancels a deferred {@link #selectHotbar} request only when it targets {@code slot}. */
    public boolean cancelPendingSelectSlot(int slot) {
        return isHotbarSlot(slot) && pendingSelectSlot == slot && cancelPendingSelectSlot();
    }

    /**
     * Original client slot a deferred {@link #selectHotbar} for {@code slot} switched away from, available while
     * the server switch awaits confirmation and for the tick it is committed; -1 when none.
     */
    public int deferredSelectOriginSlot(int slot) {
        if (!isHotbarSlot(slot)) return -1;
        if (pendingSelectSent && isHotbarSlot(pendingSelectSlot) && pendingSelectSlot == slot
                && isHotbarSlot(pendingSelectClientSlot)) {
            return pendingSelectClientSlot;
        }
        if (lastDeferredSelectTarget == slot && lastDeferredSelectSerial == clientTickSerial
                && isHotbarSlot(lastDeferredSelectOrigin)) {
            return lastDeferredSelectOrigin;
        }
        return -1;
    }

    public boolean isHotbarLeased() {
        return activeLease() != null;
    }

    public boolean isHotbarLeasedBy(Object owner) {
        HotbarLease active = activeLease();
        return active != null && active.owner == owner;
    }

    /**
     * Reserves the server-held slot for {@code owner}. Returns {@code true} once the server actually holds
     * {@code slot}. When the change is not allowed right now the lease is kept and the slot is sent at the next
     * allowed point; {@code false} is returned until then.
     */
    public boolean leaseHotbar(Object owner, int slot, int ticksUntilReset) {
        if (mc == null) return false;
        LocalPlayer player = mc.player;
        if (player == null || mc.getConnection() == null || owner == null || !isHotbarSlot(slot)) return false;
        if (!inventoryAccessAllowed(owner) || oneShotDepth > 0) return false;

        // An unrelated mining/placement transaction cannot replace another owner's active tool lease.
        HotbarLease active = activeLease();
        if (isHotbarSlot(silentSlot) || restorePending) return false;
        if (active != null && active.owner != owner) return false;
        clearPendingSelect();

        int raw = clientSelectedSlot();
        int restoreSlot;
        if (active != null && active.slot == slot) {
            restoreSlot = active.restoreClientSlot;
            // A manual scroll while the lease is pending or held becomes the slot to restore on release.
            if (raw != slot && raw != restoreSlot) restoreSlot = raw;
        } else if (active != null) {
            // Switching leases keeps the player's original slot when the previous lease was applied.
            restoreSlot = raw == active.slot ? active.restoreClientSlot : raw;
        } else {
            restoreSlot = raw;
        }
        if (!isHotbarSlot(restoreSlot)) restoreSlot = raw;

        int resetAfterAge = player.tickCount + Math.max(0, ticksUntilReset) + 1;
        hotbarLease = new HotbarLease(player.getUUID(), player, mc.level, owner, slot,
                restoreSlot, player.tickCount, resetAfterAge);
        silentSlot = -1;
        restorePending = false;
        clientRestoreSlot = -1;
        restoreExpectedClientSlot = -1;
        if (lastServerSelectedSlot == slot) {
            if (raw != slot) setClientSelectedSlot(slot);
            return true;
        }
        if (!carriedSlotAllowed()) return false;
        if (!sendCarriedSlot(slot)) return false;
        // The visible hotbar selection follows the leased held item.
        setClientSelectedSlot(slot);
        return true;
    }

    public void releaseHotbar(Object owner) {
        HotbarLease active = activeLease();
        if (active != null && active.owner == owner) {
            clearLease();
        }
    }

    public boolean leaseInventory(Object owner, int ticksUntilReset) {
        LocalPlayer player = mc.player;
        if (player == null || owner == null || oneShotDepth > 0) return false;

        InventoryLease active = activeInventoryLease();
        if (active != null && active.owner != owner) return false;

        int resetAfterAge = player.tickCount + Math.max(1, ticksUntilReset) + 1;
        inventoryLease = new InventoryLease(player.getUUID(), player, mc.level, owner,
                player.tickCount, resetAfterAge);
        return true;
    }

    public boolean isInventoryLeased() {
        return activeInventoryLease() != null;
    }

    public boolean isInventoryLeasedBy(Object owner) {
        InventoryLease active = activeInventoryLease();
        return active != null && active.owner == owner;
    }

    public void releaseInventory(Object owner) {
        InventoryLease active = activeInventoryLease();
        if (active != null && active.owner == owner) inventoryLease = null;
    }

    /**
     * Selects {@code slot} on the client and the server so an action may use it right now. Returns {@code false}
     * when the server cannot be told yet (conflicting action in the Grim window, after this tick's movement
     * packet, inside the movement gap, or a lease/silent hold elsewhere); the request is then queued and sent at
     * the start of the next legal tick, and the caller retries on a later tick. To go back to a slot afterwards
     * use {@link #restoreHotbar}.
     */
    public boolean selectHotbar(int slot) {
        if (!slotSessionAvailable() || !isHotbarSlot(slot)) return false;
        if (!inventoryAccessAllowed(inventoryActionOwner)) return false;
        if (oneShotDepth > 0 || restorePending || isHotbarSlot(silentSlot)) return false;
        HotbarLease lease = activeLease();
        if (lease != null && lease.owner != inventoryActionOwner) return false;

        if (lastServerSelectedSlot != slot) {
            if (activeLease() != null || isHotbarSlot(silentSlot)) return false;
            if (!carriedSlotAllowed()) {
                queuePendingSelect(slot);
                return false;
            }
            if (!sendCarriedSlot(slot)) {
                queuePendingSelect(slot);
                return false;
            }
        }
        int deferredOrigin = pendingSelectSent && isHotbarSlot(pendingSelectSlot) && pendingSelectSlot == slot
                ? pendingSelectClientSlot : -1;
        clearPendingSelect();
        if (deferredOrigin >= 0) rememberDeferredSelectOrigin(slot, deferredOrigin);
        setClientSelectedSlot(slot);
        restorePending = false;
        return true;
    }

    public boolean selectHotbar(int slot, Object owner) {
        boolean[] selected = {false};
        runGuarded(owner, () -> selected[0] = selectHotbar(slot));
        return selected[0];
    }

    /**
     * Puts the player's own selection back on {@code slot}. Both the visible client selection and the server follow
     * immediately when the packet window allows it; otherwise they move together at the next legal tick start so
     * the hotbar never displays a slot the server is not holding.
     */
    public void restoreHotbar(int slot) {
        if (!slotSessionAvailable() || !isHotbarSlot(slot)) return;

        clearPendingSelect();
        clearDeferredSelectOrigin();
        if (hotbarLease != null) {
            // An explicit restore supersedes a leased slot.
            hotbarLease = null;
        }
        if (oneShotDepth == 0) silentSlot = -1;
        int raw = clientSelectedSlot();
        if (lastServerSelectedSlot == slot) {
            restorePending = false;
            clientRestoreSlot = -1;
            restoreExpectedClientSlot = -1;
            if (raw != slot) setClientSelectedSlot(slot);
            return;
        }
        if (carriedSlotAllowed() && sendCarriedSlot(slot)) {
            restorePending = false;
            clientRestoreSlot = -1;
            restoreExpectedClientSlot = -1;
            if (raw != slot) setClientSelectedSlot(slot);
            return;
        }
        // Keep the visible selection on the currently synced slot until the restore packet can legally leave;
        // otherwise the hotbar would show one slot while the server still uses another.
        restorePending = true;
        clientRestoreSlot = slot;
        restoreExpectedClientSlot = raw;
    }

    private void setClientSelectedSlot(int slot) {
        if (slotIo != null) {
            if (slotIo.clientSlot() != slot) slotIo.setClientSlot(slot);
            return;
        }
        LocalPlayer player = mc != null ? mc.player : null;
        if (player != null && clientSelectedSlot() != slot) {
            ((PlayerInventoryAccessor) player.getInventory()).combatant$setSelectedSlot(slot);
        }
    }

    /** Sends the carried slot (deduplicated: Grim BadPacketsA flags the same slot twice in a row). */
    private boolean sendCarriedSlot(int slot) {
        LocalPlayer player = mc != null ? mc.player : null;
        boolean changed = lastServerSelectedSlot != slot;
        if (changed) {
            if (slotIo != null) {
                slotIo.sendCarriedItem(slot);
            } else {
                mc.getConnection().send(new ServerboundSetCarriedItemPacket(slot));
            }
            if (lastServerSelectedSlot != slot) return false;
        }
        syncInteractionManagerSlot(slot);
        // Vanilla servers stop main-hand item use whenever the carried slot changes. Mirror that locally,
        // otherwise the client keeps "eating" an item the server already cancelled. A held use key restarts it.
        if (changed && player != null && player.isUsingItem() && player.getUsedItemHand() == InteractionHand.MAIN_HAND) {
            player.stopUsingItem();
        }
        return true;
    }

    private void acceptServerSelection(int slot) {
        if (!isHotbarSlot(slot)) return;
        lastServerSelectedSlot = slot;
        // A delayed restore must not undo the authoritative selection.
        clientRestoreSlot = -1;
        restoreExpectedClientSlot = -1;
        silentSlot = -1;
        restorePending = false;
        clearPendingSelect();
        clearDeferredSelectOrigin();
        hotbarLease = null;
        setClientSelectedSlot(slot);
        syncInteractionManagerSlot(slot);
    }

    private void syncInteractionManagerSlot(int slot) {
        if (slotIo != null) {
            slotIo.syncGameModeSlot(slot);
            return;
        }
        if (mc != null && mc.gameMode instanceof MultiPlayerGameModeAccessor accessor) {
            accessor.combatant$setLastSelectedSlot(slot);
        }
    }

    private boolean carriedSlotAllowed() {
        return window.slotChangeAllowed() && !BlinkManager.INSTANCE.hasQueuedOutgoingMovement();
    }

    /** Called by the vanilla selected-slot sync before it can emit a held-item packet. */
    public boolean vanillaSlotSyncAllowed() {
        if (!slotSessionAvailable()) return false;
        // Server corrections also update vanilla's cache. A scroll back to the last outgoing
        // slot is a real change after a correction, subject to the ordinary packet window.
        int targetSlot = shouldUseEffectiveSelectedSlot() ? effectiveSelectedSlot() : clientSelectedSlot();
        if (mc != null && mc.gameMode instanceof MultiPlayerGameModeAccessor accessor
                && accessor.combatant$getLastSelectedSlot() == targetSlot) return true;
        if (isAnyScreenOpen() && !isInternalSwap() && oneShotDepth == 0
                && !isHotbarSlot(silentSlot) && activeLease() == null) {
            return true;
        }
        return carriedSlotAllowed();
    }

    /**
     * Puts the server back on the slot it should hold (lease slot, else the client's) once whatever kept it elsewhere
     * (silent hold, expired lease, deferred select) is over and the change is allowed. Never fires on a plain
     * scroll: a client slot the server has not been told about yet is vanilla's to sync.
     */
    private void reconcileServerSlot() {
        if (oneShotDepth > 0 || !slotSessionAvailable()) return;

        if (isHotbarSlot(pendingSelectSlot)) {
            int raw = clientSelectedSlot();
            if (raw == pendingSelectSlot) {
                clearPendingSelect();
                if (isHotbarSlot(lastServerSelectedSlot) && lastServerSelectedSlot != raw) {
                    // The visible slot is already the requested one; make sure the server still follows it.
                    restorePending = true;
                    clientRestoreSlot = -1;
                    restoreExpectedClientSlot = -1;
                }
            } else if (raw != pendingSelectClientSlot) {
                // The player selected another slot while the request was pending; the manual selection wins.
                clearPendingSelect();
                if (isHotbarSlot(lastServerSelectedSlot) && lastServerSelectedSlot != raw) {
                    restorePending = true;
                    clientRestoreSlot = -1;
                    restoreExpectedClientSlot = -1;
                }
            } else if (pendingSelectSent) {
                if (lastServerSelectedSlot != pendingSelectSlot) {
                    clearPendingSelect();
                } else if (clientTickSerial != pendingSelectSentSerial) {
                    // The caller had a full tick to confirm; commit the deferred switch to the raw client slot.
                    int target = pendingSelectSlot;
                    int origin = pendingSelectClientSlot;
                    clearPendingSelect();
                    rememberDeferredSelectOrigin(target, origin);
                    setClientSelectedSlot(target);
                }
            }
        }
        if (hotbarLease != null) clearPendingSelect();

        int raw = clientSelectedSlot();
        // A manual scroll during a deferred restore wins over the automatic restore target.
        if (restorePending && isHotbarSlot(clientRestoreSlot) && raw != restoreExpectedClientSlot) {
            clientRestoreSlot = -1;
            restoreExpectedClientSlot = -1;
        }

        HotbarLease lease = hotbarLease;
        boolean pending = isHotbarSlot(pendingSelectSlot);
        boolean managed = isHotbarSlot(silentSlot) || restorePending || lease != null || pending;
        if (!managed) return;

        if (lease != null) {
            int desired = lease.slot;
            if (lastServerSelectedSlot == desired) {
                silentSlot = -1;
                restorePending = false;
                clientRestoreSlot = -1;
                restoreExpectedClientSlot = -1;
                return;
            }
            if (!carriedSlotAllowed()) return;
            int restoreSlot = lease.restoreClientSlot;
            if (raw != desired && raw != restoreSlot) {
                // Keep a manual selection made while the lease was pending or applied as the restore target.
                restoreSlot = raw;
                hotbarLease = lease = new HotbarLease(lease.playerUuid, lease.player, lease.level, lease.owner,
                        lease.slot, restoreSlot, lease.grantedTick, lease.resetAfterAge);
            }
            if (!sendCarriedSlot(desired)) return;
            silentSlot = -1;
            restorePending = false;
            clientRestoreSlot = -1;
            restoreExpectedClientSlot = -1;
            setClientSelectedSlot(desired);
            return;
        }

        int desired;
        boolean visibleRestore;
        if (pending) {
            desired = pendingSelectSlot;
            visibleRestore = false;
        } else if (restorePending) {
            if (isHotbarSlot(clientRestoreSlot)) {
                desired = clientRestoreSlot;
                visibleRestore = true;
            } else {
                desired = raw;
                visibleRestore = false;
            }
        } else {
            // Legacy silent hold: the server returns to the visible client slot.
            desired = raw;
            visibleRestore = false;
        }

        if (lastServerSelectedSlot == desired
                || lastServerSelectedSlot < 0 && !pending) {
            silentSlot = -1;
            if (pending) {
                if (raw == pendingSelectSlot) {
                    clearPendingSelect();
                } else {
                    pendingSelectSent = true;
                    pendingSelectSentSerial = clientTickSerial;
                }
                restorePending = false;
                clientRestoreSlot = -1;
                restoreExpectedClientSlot = -1;
                return;
            }
            if (restorePending) {
                if (visibleRestore && raw == restoreExpectedClientSlot) {
                    setClientSelectedSlot(desired);
                }
                restorePending = false;
                clientRestoreSlot = -1;
                restoreExpectedClientSlot = -1;
            }
            return;
        }
        if (!carriedSlotAllowed()) return;
        if (!sendCarriedSlot(desired)) return;
        silentSlot = -1;
        if (pending) {
            if (raw == pendingSelectSlot) {
                clearPendingSelect();
            } else {
                pendingSelectSent = true;
                pendingSelectSentSerial = clientTickSerial;
            }
            restorePending = false;
            clientRestoreSlot = -1;
            restoreExpectedClientSlot = -1;
            return;
        }
        if (restorePending && visibleRestore && raw == restoreExpectedClientSlot) {
            setClientSelectedSlot(desired);
        }
        restorePending = false;
        clientRestoreSlot = -1;
        restoreExpectedClientSlot = -1;
    }

    private HotbarLease activeLease() {
        HotbarLease current = hotbarLease;
        if (current == null) return null;

        LocalPlayer player = mc != null ? mc.player : null;
        if (player == null) {
            hotbarLease = null;
            return null;
        }

        if (!sessionMatches(current.playerUuid, current.player, current.level,
                player.getUUID(), player, mc.level) || player.tickCount < current.grantedTick) {
            hotbarLease = null;
            silentSlot = -1;
            restorePending = false;
            clientRestoreSlot = -1;
            restoreExpectedClientSlot = -1;
            return null;
        }
        if (player.tickCount >= current.resetAfterAge) {
            clearLease();
            return null;
        }
        return current;
    }

    private void clearLease() {
        HotbarLease lease = hotbarLease;
        hotbarLease = null;
        if (lease == null) return;
        int raw = clientSelectedSlot();
        int desired;
        if (raw != lease.slot) {
            // A manual selection during the lease wins; a lease that never reached the server keeps the raw slot.
            desired = raw;
        } else {
            desired = isHotbarSlot(lease.restoreClientSlot) ? lease.restoreClientSlot : raw;
        }
        if (desired != raw) {
            restorePending = true;
            clientRestoreSlot = desired;
            restoreExpectedClientSlot = raw;
        } else if (isHotbarSlot(lastServerSelectedSlot) && lastServerSelectedSlot != raw) {
            restorePending = true;
            clientRestoreSlot = -1;
            restoreExpectedClientSlot = -1;
        } else {
            restorePending = false;
            clientRestoreSlot = -1;
            restoreExpectedClientSlot = -1;
        }
        if (restorePending) reconcileServerSlot();
    }

    private InventoryLease activeInventoryLease() {
        InventoryLease current = inventoryLease;
        if (current == null) return null;

        LocalPlayer player = mc != null ? mc.player : null;
        if (player == null
                || !sessionMatches(current.playerUuid, current.player, current.level,
                        player.getUUID(), player, mc.level)
                || player.tickCount < current.grantedTick
                || player.tickCount >= current.resetAfterAge) {
            inventoryLease = null;
            return null;
        }
        return current;
    }

    public boolean clickSwap(int containerSlot) {
        return clickSwap(containerSlot, clientSelectedSlot());
    }

    /** Sends one SWAP click and verifies the local prediction and emitted packet; not server acknowledgement. */
    public boolean clickSwap(int containerSlot, int hotbarButton) {
        if (mc == null || mc.player == null || mc.isPaused() || !mc.player.isAlive() || mc.player.isDeadOrDying()) {
            return false;
        }
        if (!inventoryAccessAllowed(inventoryActionOwner)) return false;
        LocalPlayer player = mc.player;
        MultiPlayerGameMode interaction = mc.gameMode;
        AbstractContainerMenu handler = player != null ? player.containerMenu : null;
        if (player == null || interaction == null || !isServerSyncedMenu(handler, player)) return false;
        if (!handler.getCarried().isEmpty()) return false;
        if (!isSwapButton(hotbarButton) || containerSlot < 0 || containerSlot >= handler.slots.size()) return false;
        // Either endpoint may be the offhand. Recheck at execution even for direct-policy clicks.
        if ((hotbarButton == OFFHAND_SWAP_BUTTON
                || InventoryComponentMap.playerInventoryIndex(handler, containerSlot, player) == OFFHAND_SWAP_BUTTON)
                && !window.handActionAllowed(player.isUsingItem(), interaction.isDestroying())) return false;
        if (InventorySlotLocks.blocks(handler, containerSlot, hotbarButton,
                ContainerInput.SWAP, player, executingActionOwner())) return false;

        beginInternalSwap();
        try {
            long sentBefore = sentWindowClicks;
            ItemStack source = handler.getSlot(containerSlot).getItem().copy();
            ItemStack destination = player.getInventory().getItem(hotbarButton).copy();

            interaction.handleContainerInput(handler.containerId, containerSlot, hotbarButton, ContainerInput.SWAP, player);
            return sentWindowClicks == sentBefore + 1
                    && handler.getCarried().isEmpty()
                    && ItemStack.matches(source, player.getInventory().getItem(hotbarButton))
                    && ItemStack.matches(destination, handler.getSlot(containerSlot).getItem());
        } finally {
            endInternalSwap();
        }
    }

    public boolean pickupSwap(int slotA, int slotB) {
        if (!inventoryAccessAllowed(inventoryActionOwner)) return false;
        LocalPlayer player = mc.player;
        MultiPlayerGameMode interaction = mc.gameMode;
        AbstractContainerMenu handler = player != null ? player.containerMenu : null;
        if (player == null || interaction == null || !isServerSyncedMenu(handler, player)) return false;
        if (slotA < 0 || slotB < 0 || slotA == slotB) return false;
        if (slotA >= handler.slots.size() || slotB >= handler.slots.size() || !handler.getCarried().isEmpty()) return false;
        Slot first = handler.getSlot(slotA);
        Slot second = handler.getSlot(slotB);
        if (!first.mayPickup(player) || !second.mayPickup(player)
                || !first.getItem().isEmpty() && !second.mayPlace(first.getItem())
                || !second.getItem().isEmpty() && !first.mayPlace(second.getItem())) return false;
        if (InventorySlotLocks.blocks(handler, slotA, 0, ContainerInput.PICKUP,
                player, executingActionOwner()) || InventorySlotLocks.blocks(handler, slotB,
                0, ContainerInput.PICKUP, player, executingActionOwner())) return false;

        beginInternalSwap();
        try {
            long sentBefore = sentWindowClicks;

            interaction.handleContainerInput(handler.containerId, slotA, 0, ContainerInput.PICKUP, player);
            if (sentWindowClicks != sentBefore + 1) {
                if (!handler.getCarried().isEmpty()) recoverCarriedItem(handler, slotA);
                return false;
            }
            interaction.handleContainerInput(handler.containerId, slotB, 0, ContainerInput.PICKUP, player);
            if (sentWindowClicks != sentBefore + 2) {
                if (!handler.getCarried().isEmpty()) recoverCarriedItem(handler, slotA);
                return false;
            }
            interaction.handleContainerInput(handler.containerId, slotA, 0, ContainerInput.PICKUP, player);
            boolean ok = sentWindowClicks == sentBefore + 3 && handler.getCarried().isEmpty();
            if (!ok && !handler.getCarried().isEmpty()) {
                recoverCarriedItem(handler, slotA);
            }
            return ok;
        } finally {
            endInternalSwap();
        }
    }

    private void recoverCarriedItem(AbstractContainerMenu handler, int preferredSlot) {
        LocalPlayer player = mc.player;
        MultiPlayerGameMode interaction = mc.gameMode;
        if (player == null || interaction == null || handler == null || handler.getCarried().isEmpty()) return;
        if (preferredSlot >= 0 && preferredSlot < handler.slots.size()) {
            Slot preferred = handler.getSlot(preferredSlot);
            if (preferred.getItem().isEmpty() && preferred.mayPlace(handler.getCarried())) {
                interaction.handleContainerInput(handler.containerId, preferredSlot, 0, ContainerInput.PICKUP, player);
                if (handler.getCarried().isEmpty()) return;
            }
        }
        for (int i = 0; i < handler.slots.size(); i++) {
            int invIdx = InventoryComponentMap.playerInventoryIndex(handler, i, player);
            if (invIdx < 0 || invIdx >= 36) continue;
            Slot slot = handler.getSlot(i);
            if (slot.getItem().isEmpty() && slot.mayPlace(handler.getCarried())) {
                interaction.handleContainerInput(handler.containerId, i, 0, ContainerInput.PICKUP, player);
                if (handler.getCarried().isEmpty()) return;
            }
        }
    }

    /** Throws the whole stack of a container screen slot out (Ctrl+Q); must run inside {@link #command}. */
    public boolean throwSlot(int slotId) {
        if (!inventoryAccessAllowed(inventoryActionOwner)) return false;
        LocalPlayer player = mc.player;
        MultiPlayerGameMode interaction = mc.gameMode;
        AbstractContainerMenu handler = player != null ? player.containerMenu : null;
        if (player == null || interaction == null || !isServerSyncedMenu(handler, player)) return false;
        if (!handler.getCarried().isEmpty()) return false;
        if (slotId < 0 || slotId >= handler.slots.size()) return false;
        if (InventorySlotLocks.blocks(handler, slotId, 1, ContainerInput.THROW,
                player, executingActionOwner())) return false;

        beginInternalSwap();
        try {
            long sentBefore = sentWindowClicks;
            interaction.handleContainerInput(handler.containerId, slotId, 1, ContainerInput.THROW, player);
            return sentWindowClicks == sentBefore + 1 && handler.getCarried().isEmpty();
        } finally {
            endInternalSwap();
        }
    }

    /** Shift-clicks a container screen slot (QUICK_MOVE); must run inside {@link #command}. */
    public boolean quickMove(int slotId) {
        if (!inventoryAccessAllowed(inventoryActionOwner)) return false;
        LocalPlayer player = mc.player;
        MultiPlayerGameMode interaction = mc.gameMode;
        AbstractContainerMenu handler = player != null ? player.containerMenu : null;
        if (player == null || interaction == null || !isServerSyncedMenu(handler, player)) return false;
        if (!handler.getCarried().isEmpty()) return false;
        if (slotId < 0 || slotId >= handler.slots.size()) return false;
        if (InventorySlotLocks.blocks(handler, slotId, 0, ContainerInput.QUICK_MOVE,
                player, executingActionOwner())) return false;

        beginInternalSwap();
        try {
            long sentBefore = sentWindowClicks;
            interaction.handleContainerInput(handler.containerId, slotId, 0, ContainerInput.QUICK_MOVE, player);
            return sentWindowClicks == sentBefore + 1 && handler.getCarried().isEmpty();
        } finally {
            endInternalSwap();
        }
    }

    /** Shift-clicks a container screen slot through the serialized click queue. */
    public boolean quickMoveSlot(int slotId, Object owner) {
        return command(owner, InventoryActionKind.INVENTORY_CLICK, () -> quickMove(slotId));
    }

    /** One PICKUP click (button 0 = whole stack, 1 = half / one item) on a screen slot; must run inside {@link #command}. */
    public boolean pickupClick(int slotId, int button) {
        return pickupClick(slotId, button, false);
    }

    /** One PICKUP click with optional empty-cursor guard; must run inside {@link #command}. */
    public boolean pickupClick(int slotId, int button, boolean requireEmptyCarried) {
        if (!inventoryAccessAllowed(inventoryActionOwner)) return false;
        LocalPlayer player = mc.player;
        MultiPlayerGameMode interaction = mc.gameMode;
        AbstractContainerMenu handler = player != null ? player.containerMenu : null;
        if (player == null || interaction == null || !isServerSyncedMenu(handler, player)) return false;
        if (requireEmptyCarried && !handler.getCarried().isEmpty()) return false;
        if (slotId < 0 || slotId >= handler.slots.size() || (button != 0 && button != 1)) return false;
        if (InventorySlotLocks.blocks(handler, slotId, button, ContainerInput.PICKUP,
                player, executingActionOwner())) return false;

        beginInternalSwap();
        try {
            long sentBefore = sentWindowClicks;
            interaction.handleContainerInput(handler.containerId, slotId, button, ContainerInput.PICKUP, player);
            return sentWindowClicks == sentBefore + 1;
        } finally {
            endInternalSwap();
        }
    }

    public boolean swapScreenSlotsNow(int slotA, int slotB) {
        LocalPlayer player = mc.player;
        if (player == null) return false;
        AbstractContainerMenu menu = player.containerMenu;
        if (menu == null || !menu.getCarried().isEmpty()) return false;
        if (slotA < 0 || slotB < 0 || slotA == slotB || slotA >= menu.slots.size() || slotB >= menu.slots.size()) return false;
        Slot first = menu.getSlot(slotA);
        Slot second = menu.getSlot(slotB);
        if (!first.mayPickup(player) || !second.mayPickup(player)
                || !first.getItem().isEmpty() && !second.mayPlace(first.getItem())
                || !second.getItem().isEmpty() && !first.mayPlace(second.getItem())) return false;
        int firstIndex = InventoryComponentMap.playerInventoryIndex(menu, slotA, player);
        int secondIndex = InventoryComponentMap.playerInventoryIndex(menu, slotB, player);
        if (isHotbarSlot(firstIndex)) return clickSwap(slotB, firstIndex);
        if (isHotbarSlot(secondIndex)) return clickSwap(slotA, secondIndex);
        if (firstIndex == OFFHAND_SWAP_BUTTON) return clickSwap(slotB, OFFHAND_SWAP_BUTTON);
        if (secondIndex == OFFHAND_SWAP_BUTTON) return clickSwap(slotA, OFFHAND_SWAP_BUTTON);
        return pickupSwap(slotA, slotB);
    }

    public boolean swapScreenSlots(int slotA, int slotB) {
        return swapScreenSlots(slotA, slotB, null);
    }

    public boolean swapScreenSlots(int slotA, int slotB, Object owner) {
        return command(owner, InventoryActionKind.INVENTORY_CLICK, () -> swapScreenSlotsNow(slotA, slotB));
    }

    /**
     * Captures the menu and both stacks. Completion runs on the client thread after execution and local
     * slot verification, or with false on cancellation. Acceptance is not completion or a server acknowledgement.
     */
    public boolean swapScreenSlots(int slotA, int slotB, Object owner, BooleanSupplier valid,
                                   Consumer<Boolean> completion) {
        LocalPlayer player = mc.player;
        if (player == null || owner == null || completion == null || !inventoryAccessAllowed(owner)) return false;
        AbstractContainerMenu menu = player.containerMenu;
        if (!isServerSyncedMenu(menu, player) || !menu.getCarried().isEmpty()
                || slotA < 0 || slotB < 0 || slotA == slotB
                || slotA >= menu.slots.size() || slotB >= menu.slots.size()) return false;
        ItemStack first = menu.getSlot(slotA).getItem().copy();
        ItemStack second = menu.getSlot(slotB).getItem().copy();
        BooleanSupplier stillValid = () -> mc.player == player && player.containerMenu == menu
                && menu.getCarried().isEmpty() && valid.getAsBoolean()
                && ItemStack.matches(first, menu.getSlot(slotA).getItem())
                && ItemStack.matches(second, menu.getSlot(slotB).getItem());
        Runnable action = () -> completion.accept(stillValid.getAsBoolean() && swapScreenSlotsNow(slotA, slotB)
                && menu.getCarried().isEmpty()
                && ItemStack.matches(second, menu.getSlot(slotA).getItem())
                && ItemStack.matches(first, menu.getSlot(slotB).getItem()));
        if (hasQueuedInventoryAction(owner, InventoryActionKind.INVENTORY_CLICK)) return false;
        if (queue.isEmpty() && policyReady() && windowClickAllowed()) {
            runGuarded(owner, action);
            notePolicyAction();
            return true;
        }
        if (!hasQueueCapacity()) return false;
        requestPolicyMovementLock();
        return enqueue(new QueuedAction(owner, InventoryActionKind.INVENTORY_CLICK, false, stillValid,
                action, () -> completion.accept(false), randomQueuedDelay(), menu.containerId));
    }

    public boolean swapInventoryToHotbar(int inventorySlot, int hotbarSlot) {
        if (!isHotbarSlot(hotbarSlot) || inventorySlot < 0 || inventorySlot >= 36) return false;
        if (inventorySlot == hotbarSlot) return selectHotbar(hotbarSlot);

        return command(null, InventoryActionKind.INVENTORY_CLICK, () -> {
            int sourceScreenSlot = mapInventoryToScreenSlot(inventorySlot);
            if (sourceScreenSlot < 0) return;
            if (!clickSwap(sourceScreenSlot, hotbarSlot)) return;
            selectHotbar(hotbarSlot);
        });
    }

    public boolean swapInventoryToOffhand(int inventorySlot) {
        return swapInventoryToOffhand(inventorySlot, null, null);
    }

    public boolean swapInventoryToOffhand(int inventorySlot, Object owner, Runnable afterSwap) {
        if (inventorySlot < 0 || inventorySlot >= 36 ||
                InventorySlotLocks.blocks(InventorySlotLocks.OFFHAND, owner)) return false;
        return command(owner, InventoryActionKind.INVENTORY_CLICK, () -> {
            int sourceScreenSlot = mapInventoryToScreenSlot(inventorySlot);
            if (sourceScreenSlot < 0) return;
            if (!clickSwap(sourceScreenSlot, OFFHAND_SWAP_BUTTON)) return;
            if (afterSwap != null) afterSwap.run();
        });
    }

    public boolean dropStack(Slot slot) {
        LocalPlayer player = mc.player;
        AbstractContainerMenu handler = player != null ? player.containerMenu : null;
        if (handler == null || slot == null) return false;
        int slotId = slot.index;
        if (slotId < 0 || slotId >= handler.slots.size()) return false;
        return command(null, InventoryActionKind.INVENTORY_CLICK, () -> throwSlot(slotId));
    }

    public int quickMoveMatchingFromContainer(Set<String> itemIds) {
        LocalPlayer player = mc.player;
        MultiPlayerGameMode interaction = mc.gameMode;
        AbstractContainerMenu handler = player != null ? player.containerMenu : null;
        if (player == null || interaction == null || handler == null || itemIds == null || itemIds.isEmpty()) return 0;

        int moved = 0;
        int playerStart = playerInventoryStart(handler);
        if (playerStart < 0) return 0;
        for (int slotId = 0; slotId < playerStart; slotId++) {
            Slot slot = handler.slots.get(slotId);
            if (slot == null || !slot.hasItem()) continue;

            String itemId = BuiltInRegistries.ITEM.getKey(slot.getItem().getItem()).toString().toLowerCase();
            if (!itemIds.contains(itemId)) continue;

            int finalSlotId = slotId;
            if (command(null, InventoryActionKind.INVENTORY_CLICK, () -> quickMove(finalSlotId))) {
                moved++;
            }
        }
        return moved;
    }

    /**
     * Atomically executes {@code action} with {@code hotbarSlot} selected via {@link #runHotbarUse}, deferring
     * slot restoration to the next safe packet window instead of issuing a second same-tick slot change.
     */
    public boolean withOneShotHotbar(Object owner, int hotbarSlot, InventoryActionKind actionKind,
                                     boolean silent, boolean restore, Runnable action) {
        if (mc == null) return false;
        LocalPlayer player = mc.player;
        if (player == null || mc.getConnection() == null || action == null || !isHotbarSlot(hotbarSlot)) return false;
        if (!window.actionAllowed(actionKind) || !policyReady() || !itemUseAvailable(owner)) return false;
        boolean[] result = {false};
        runGuarded(owner, () -> result[0] = runHotbarUse(hotbarSlot, action, silent, restore));
        if (result[0]) notePolicyAction();
        return result[0];
    }

    /**
     * Enqueues a single serialized {@code INVENTORY_CLICK} that re-resolves {@code inventorySlot} at execution time,
     * swaps it into {@code targetHotbar} with 1-click {@link #clickSwap}, runs {@code action} via
     * {@link #runHotbarUse} ONLY if the swap succeeded, and optionally swaps the slot back in {@code finally}.
     */
    public boolean executeAfterInventorySwap(Object owner, int inventorySlot, int targetHotbar,
                                             boolean restoreSwap, boolean restoreSlot,
                                             Predicate<ItemStack> stillValid, Runnable action) {
        if (owner == null || action == null || !isHotbarSlot(targetHotbar)
                || inventorySlot < 0 || inventorySlot >= 36) return false;
        return command(owner, InventoryActionKind.INVENTORY_CLICK, () -> {
            LocalPlayer player = mc.player;
            if (player == null || player.containerMenu == null || !player.containerMenu.getCarried().isEmpty()) return;
            if (!itemUseAvailable(owner)) return;
            if (lastServerSelectedSlot != targetHotbar && !carriedSlotAllowed()) return;
            ItemStack stack = player.getInventory().getItem(inventorySlot);
            if (stack.isEmpty() || (stillValid != null && !stillValid.test(stack))) return;
            int screenSlot = mapInventoryToScreenSlot(inventorySlot);
            if (screenSlot < 0) return;
            if (!clickSwap(screenSlot, targetHotbar)) return;
            boolean ran = false;
            try {
                ran = runHotbarUse(targetHotbar, action, true, restoreSlot);
            } finally {
                if (!ran && pendingSelectSlot == targetHotbar) clearPendingSelect();
                if (restoreSwap || !ran) {
                    clickSwap(screenSlot, targetHotbar);
                }
            }
        });
    }

    /**
     * Runs a raw action that needs the Grim safety gate. Window clicks and closes run now when the server sees a
     * stationary player and nothing is queued ahead, otherwise they are queued (movement is paused until they can
     * go) and {@code true} is returned. Any other kind runs now or returns {@code false} so the caller can retry.
     */
    public boolean command(Object owner, InventoryActionKind actionKind, Runnable action) {
        if (action == null || mc == null || mc.player == null || mc.getConnection() == null) return false;
        if (mc.isPaused() || !mc.player.isAlive() || mc.player.isDeadOrDying()) return false;
        InventoryActionKind kind = actionKind != null ? actionKind : InventoryActionKind.GENERIC;
        if (!isWindowKind(kind)) {
            if (!window.actionAllowed(kind) || !policyReady()) return false;
            runGuarded(owner, action);
            notePolicyAction();
            return true;
        }

        if (!inventoryAccessAllowed(owner)) return false;
        if (isWindowKind(kind) && !isServerSyncedMenu(mc.player.containerMenu, mc.player)) return false;
        if (queue.isEmpty() && policyReady() && windowClickAllowed()
                && (mc.player.containerMenu == null || mc.player.containerMenu.getCarried().isEmpty())) {
            runGuarded(owner, action);
            notePolicyAction();
            return true;
        }
        if (!hasQueueCapacity()) return false;
        requestPolicyMovementLock();
        return enqueue(new QueuedAction(owner, kind, false, null, action, null, randomQueuedDelay(),
                captureExpectedContainerId(kind)));
    }

    /**
     * Runs the action only after selecting its item. Returns false if the caller must retry. Held-slot restores
     * wait for an allowed packet window; inventory swaps restore in the same serialized action when requested.
     */
    public boolean execute(InventorySwapRequest request) {
        return execute(request, null);
    }

    public boolean execute(InventorySwapRequest request, Object owner) {
        boolean[] result = {false};
        runGuarded(owner, () -> result[0] = executeOwned(request, owner));
        return result[0];
    }

    private boolean executeOwned(InventorySwapRequest request, Object owner) {
        LocalPlayer player = mc.player;
        if (request == null || player == null || mc.getConnection() == null || mc.gameMode == null) return false;
        if (window.isPostMovement()) return false;
        if (!window.actionAllowed(request.actionKind()) || !policyReady()) {

            return false;
        }
        if (!itemUseAvailable(owner)) {

            return false;
        }

        InventorySearchScope scope = request.scope() != null ? request.scope() : defaultScope;
        SlotResult found = find(request.predicate(), scope);
        if (!found.found()) {

            return false;
        }

        InventorySwapVisibility visibility = request.visibility() != null ? request.visibility() : defaultVisibility;
        boolean silent = visibility == InventorySwapVisibility.SILENT;
        boolean restore = request.restore(restoreByDefault);
        beginInternalSwap();
        try {
            boolean result;
            if (found.isHotbar()) {
                result = runHotbarUse(found.slot(), request.action(), silent, restore);
            } else {
                result = runInventoryUse(found.slot(), request.action(), restore);
            }
            if (result) notePolicyAction();
            return result;
        } finally {
            endInternalSwap();
        }
    }

    public InteractionResult useItem(InteractionHand hand) {
        LocalPlayer player = mc != null ? mc.player : null;
        MultiPlayerGameMode interaction = mc != null ? mc.gameMode : null;
        if (player == null || interaction == null || hand == null || window.isPostMovement()) {
            return InteractionResult.FAIL;
        }
        return interaction.useItem(player, hand);
    }

    /** Swings {@code hand}; {@code false} if the swing is not allowed right now (using an item). */
    public boolean swingHand(InteractionHand hand) {
        LocalPlayer player = mc != null ? mc.player : null;
        if (player == null || hand == null || window.isPostMovement()
                || !window.actionAllowed(InventoryActionKind.SWING)) return false;
        runGuarded(null, () -> player.swing(hand, player.getItemInHand(hand).getInteractAnimation(), false));
        return true;
    }

    /** First match in the hotbar; {@link SlotResult#slot()} is the player-inventory index (0-8). */
    public SlotResult findHotbar(Predicate<ItemStack> predicate) {
        return findRange(predicate, 0, 9);
    }

    /** First match in the main inventory; {@link SlotResult#slot()} is the player-inventory index (9-35). */
    public SlotResult findInventory(Predicate<ItemStack> predicate) {
        return findRange(predicate, 9, 36);
    }

    /** Hotbar first, then main inventory, as far as {@code scope} allows; slots are player-inventory indices. */
    public SlotResult find(Predicate<ItemStack> predicate, InventorySearchScope scope) {
        if (predicate == null) return SlotResult.empty();
        InventorySearchScope safeScope = scope != null ? scope : InventorySearchScope.FULL;
        return switch (safeScope) {
            case HOTBAR -> findHotbar(predicate);
            case INVENTORY -> findInventory(predicate);
            case FULL -> {
                SlotResult preferred = preferHotbar ? findHotbar(predicate) : findInventory(predicate);
                yield preferred.found() ? preferred : preferHotbar
                        ? findInventory(predicate) : findHotbar(predicate);
            }
        };
    }

    private SlotResult findRange(Predicate<ItemStack> predicate, int from, int to) {
        LocalPlayer player = mc.player;
        if (player == null || predicate == null) return SlotResult.empty();

        for (int slot = from; slot < to; slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (!stack.isEmpty() && predicate.test(stack)) {
                return new SlotResult(slot, true, stack);
            }
        }
        return SlotResult.empty();
    }

    private boolean runHotbarUse(int slot, Runnable action, boolean silent, boolean restore) {
        if (!slotSessionAvailable() || !isHotbarSlot(slot)) return false;
        if (window.isPostMovement()) {
            if (lastServerSelectedSlot != slot && canQueuePendingSelect()) queuePendingSelect(slot);
            return false;
        }
        if (lastServerSelectedSlot != slot && !carriedSlotAllowed()) {
            if (canQueuePendingSelect()) queuePendingSelect(slot);
            return false;
        }

        int previousClientSlot = clientSelectedSlot();
        int origin = previousClientSlot == slot ? deferredSelectOriginSlot(slot) : previousClientSlot;
        if (!sendCarriedSlot(slot)) {
            if (lastServerSelectedSlot != slot && canQueuePendingSelect()) queuePendingSelect(slot);
            return false;
        }
        clearPendingSelect();
        clearDeferredSelectOrigin();
        // The raw client slot moves too: setItemInHand writes through Inventory.selected, so a bucket fill or
        // similar result stack must land in the swapped slot, not the one the player is looking at. The visible
        // hotbar follows every switch, including silent ones, and the restore is applied at the next legal window.
        oneShotDepth++;
        silentSlot = slot;
        setClientSelectedSlot(slot);
        try {
            action.run();
            return true;
        } finally {
            oneShotDepth--;
            // A server correction or session reset during the callback revokes the one-shot hold.
            boolean stillHeld = silentSlot == slot;
            silentSlot = -1;
            if (stillHeld && restore && isHotbarSlot(origin) && origin != slot) {
                restorePending = true;
                clientRestoreSlot = origin;
                restoreExpectedClientSlot = slot;
            }
        }
    }

    private boolean runInventoryUse(int inventorySlot, Runnable action, boolean restore) {
        if (mc.player == null || !isServerSyncedMenu(mc.player.containerMenu, mc.player)) return false;
        if (!inventoryClickReady()) return false;
        if (!selectHotbar(clientSelectedSlot())) return false;
        int screenSlot = mapInventoryToScreenSlot(inventorySlot);
        if (screenSlot < 0) return false;
        // Swap into the slot the server is actually holding (lease or silent hold), not the one on screen.
        int hotbarButton = effectiveSelectedSlot();
        if (!clickSwap(screenSlot, hotbarButton)) return false;

        Object owner = inventoryActionOwner;
        boolean deferRestore = false;
        oneShotDepth++;
        try {
            action.run();
            deferRestore = restore && (mc.player == null
                    || !window.handActionAllowed(mc.player.isUsingItem(),
                            mc.gameMode != null && mc.gameMode.isDestroying()));
            return true;
        } finally {
            oneShotDepth--;
            if (restore) {
                if (deferRestore) {
                    // Defer restore SWAP to the next safe tick instead of swapping in the same tick as a hand/use action.
                    int restoreScreenSlot = screenSlot;
                    int restoreHotbarButton = hotbarButton;
                    requestPolicyMovementLock();
                    enqueue(new QueuedAction(owner, InventoryActionKind.INVENTORY_CLICK, false, null,
                            () -> clickSwap(restoreScreenSlot, restoreHotbarButton), null,
                            Math.max(1, randomQueuedDelay()),
                            captureExpectedContainerId(InventoryActionKind.INVENTORY_CLICK)));
                } else {
                    clickSwap(screenSlot, hotbarButton);
                }
            }
        }
    }

    private boolean inventoryClickReady() {
        if (!inventoryAccessAllowed(inventoryActionOwner)) return false;
        if (!queue.isEmpty()) return false;
        if (windowClickAllowed()) return true;
        requestPolicyMovementLock();
        return false;
    }

    public boolean itemUseAvailable() {
        return itemUseAvailable(null);
    }

    private boolean itemUseAvailable(Object owner) {
        return oneShotDepth == 0 && activeLease() == null && inventoryAccessAllowed(owner) && queue.isEmpty()
                && !isHotbarSlot(silentSlot) && !restorePending && !window.isPostMovement();
    }

    public boolean attackSlotReady() {
        if (window.isPostMovement()) return false;
        HotbarLease lease = activeLease();
        return (oneShotDepth > 0 || !isHotbarSlot(silentSlot)) && !restorePending
                && (lease == null || lastServerSelectedSlot == lease.slot)
                && (!isHotbarSlot(lastServerSelectedSlot)
                    ? vanillaSlotSyncAllowed() : lastServerSelectedSlot == effectiveSelectedSlot());
    }

    /** Uses an already held item without allowing vanilla to synchronize an unrelated client selection. */
    public boolean withHeldItem(InteractionHand hand, Runnable action) {
        if (mc == null || mc.player == null || hand == null || action == null || !itemUseAvailable()
                || !window.actionAllowed(InventoryActionKind.USE_ITEM)) return false;
        return withOneShotHotbar(null, effectiveSelectedSlot(), InventoryActionKind.USE_ITEM, false, false, action);
    }

    private void runGuarded(Object owner, Runnable action) {
        Object previousOwner = inventoryActionOwner;
        inventoryActionOwner = owner;
        beginInternalSwap();
        try {
            action.run();
        } finally {
            endInternalSwap();
            inventoryActionOwner = previousOwner;
        }
    }

    private boolean inventoryAccessAllowed(Object owner) {
        InventoryLease active = activeInventoryLease();
        return active == null || active.owner == owner;
    }

    /**
     * Pauses movement for a blocked window action so the packet window can open. Multitask keeps movement
     * unlocked and lets the queued action wait for the player to stand still (or time out) instead.
     */
    private void requestPolicyMovementLock() {
        if (multitask || allowsDirectCombatSwap()) return;
        requestMovementLock(strictMovementLockTicks);
    }

    private void requestMovementLock(int ticks) {
        movementLockTicks = Math.max(movementLockTicks, Math.max(0, ticks));
        if (mc != null && mc.player != null && mc.player.isSprinting()) {
            mc.player.setSprinting(false);
        }
    }

    private boolean isMovementLocked() {
        return movementLockTicks > 0;
    }

    private void beginInternalSwap() {
        internalSwapDepth++;
    }

    private void endInternalSwap() {
        if (internalSwapDepth > 0) internalSwapDepth--;
    }

    private record HotbarLease(UUID playerUuid, LocalPlayer player, ClientLevel level, Object owner, int slot,
                               int restoreClientSlot, int grantedTick, int resetAfterAge) {
    }

    private record InventoryLease(UUID playerUuid, LocalPlayer player, ClientLevel level, Object owner,
                                  int grantedTick, int resetAfterAge) {
    }

    private static final class QueuedAction {
        private final Object owner;
        private final InventoryActionKind kind;
        private final boolean priority;
        private final BooleanSupplier valid;
        private final Runnable action;
        private final Runnable onCancel;
        private final int expectedContainerId;
        private int waitTicks;
        private int ageTicks;

        private QueuedAction(Object owner, InventoryActionKind kind, boolean priority, BooleanSupplier valid,
                             Runnable action, Runnable onCancel, int waitTicks, int expectedContainerId) {
            this.owner = owner;
            this.kind = kind != null ? kind : InventoryActionKind.GENERIC;
            this.priority = priority;
            this.valid = valid != null ? valid : () -> true;
            this.action = action;
            this.onCancel = onCancel;
            this.waitTicks = Math.max(0, waitTicks);
            this.expectedContainerId = expectedContainerId;
        }

        private boolean isValid() {
            try {
                return valid.getAsBoolean();
            } catch (RuntimeException ignored) {
                return false;
            }
        }

        private void cancel() {
            if (onCancel != null) onCancel.run();
        }
    }
}
