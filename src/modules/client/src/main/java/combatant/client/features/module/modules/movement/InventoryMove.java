/*
 * This file is part of the Combatant Client distribution.
 * Combatant modifications copyright (c) 2026 pivosos2007.
 *
 * Portions of this file are based on InvMove
 * (https://github.com/PieKing1215/InvMove).
 * Copyright (c) PieKing1215 and contributors.
 *
 * Original portions remain under LGPLv3.
 * Combatant modifications are licensed under GPLv3.
 * See THIRD_PARTY_NOTICES.md for details.
 */

package combatant.client.features.module.modules.movement;

import combatant.client.config.SettingPicker;
import combatant.client.config.SettingId;
import combatant.client.config.values.PickerMode;

import combatant.client.util.screen.ClientScreen;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.*;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ClientboundMountScreenOpenPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.world.entity.player.Input;
import combatant.client.config.values.NumberValue;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.player.XCarry;
import combatant.client.util.player.inventory.InventorySwap;
import combatant.client.util.player.inventory.PacketWindow;
import net.minecraft.world.inventory.InventoryMenu;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.BooleanGroupValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.SetValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.MovementInputEvent;
import combatant.client.events.impl.PacketEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.gui.clickgui.ClickGuiEditorScreen;
import combatant.client.features.gui.clickgui.ClickGuiPickerScreen;
import combatant.client.features.gui.clickgui.ClickGuiRenderer;
import combatant.client.features.gui.clickgui.ClickGuiScreen;
import combatant.client.features.gui.clickgui.layout.screen.settings.implement.relations.RelationsComponent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.mixins.accessors.InputAccessor;
import combatant.client.util.screen.ScreenCatalog;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Inventory movement and per-screen policy system for Combatant.
 * <p>
 * Credit:
 * Behavior design and feature scope were adapted from the InvMove mod by pieking1215.
 */
@ModuleInfo(
        id = "inventorymove",
        displayName = "InventoryMove",
        category = ModuleCategory.MOVEMENT, subcategory = ModuleSubcategory.BASIC,
        description = "module.inventorymove.description")
public class InventoryMove extends Module {

    private static final long STOP_TIMEOUT_MS = 100L;
    private static final long RESUME_DELAY_MS = 40L;
    private static final int MAX_HELD_CLICKS = 32;
    private static final BooleanGroupValue.Member TOGGLE_JUMP = BooleanGroupValue.Member.of("Jump", true);
    private static final BooleanGroupValue.Member TOGGLE_SNEAK = BooleanGroupValue.Member.of("Sneak", true);
    private static final BooleanGroupValue.Member TOGGLE_SPRINT = BooleanGroupValue.Member.of("Sprint", true);
    private static final BooleanGroupValue.Member SECTION_MODULES = BooleanGroupValue.Member.of("Modules", true);
    private static final BooleanGroupValue.Member SECTION_SETTINGS = BooleanGroupValue.Member.of("Settings", true);
    private static final BooleanGroupValue.Member SECTION_MAP = BooleanGroupValue.Member.of("Map", false);
    private static final BooleanGroupValue.Member SECTION_SCHEMATICS = BooleanGroupValue.Member.of("Schematics", false);
    private static final BooleanGroupValue.Member SECTION_LITEMATICA = BooleanGroupValue.Member.of("Litematica", false);
    private Minecraft mc = Minecraft.getInstance();
    @SettingId("mode") private final EnumValue<Mode> mode = new EnumValue<>("mode", Mode.GRIM, Mode.values());
    @SettingId private final BooleanValue cancelServerClose =
            new BooleanValue("cancel_server_close", false).visibleWhen(() -> mode.get() == Mode.GRIM);
    @SettingId private final BooleanValue textFieldDisablesMovement = new BooleanValue("text_fields_disable", true);
    @SettingId private final BooleanGroupValue movementToggles = new BooleanGroupValue("movement_toggles", defaultMovementToggles());
    // A false section entry disables movement; Map and Schematics default to false.
    @SettingId private final BooleanGroupValue clickGuiSections = new BooleanGroupValue("clickgui_sections", defaultClickGuiSections());
    @SettingId("allowed_screens") @SettingPicker(PickerMode.SCREENS_WITHOUT_CLICK_GUI) private final SetValue allowedScreens =
            new SetValue("allowed_screens", defaultAllowedScreens());
    @SettingId("blocked_screens") @SettingPicker(PickerMode.SCREENS_WITHOUT_CLICK_GUI) private final SetValue blockedScreens =
            new SetValue("blocked_screens", defaultBlockedScreens());
    @SettingId("screen_slowdown") private final NumberValue<Integer> screenSlowdown = new NumberValue<Integer>("screen_slowdown", 0, 0, 90);
    private final List<ServerboundContainerClickPacket> heldPackets = new ArrayList<>();
    private GrimPhase grimPhase = GrimPhase.IDLE;
    private long phaseStartedAt = 0L;
    private int pendingCloseSyncId = -1;
    private boolean flushingPackets = false;
    private boolean allowClosePacket = false;
    private boolean movementBlocked = false;
    private boolean closeOnMove = false;
    private boolean suppressedServerClose = false;

    /**
     * Movement multiplier applied while a screen that allows movement is open (1.0 = untouched). Vanilla slows
     * movement while using items; this is the same idea for open screens, as a percentage of speed removed.
     */
    public float screenMovementScale() {
        int percent = screenSlowdown.get();
        if (percent <= 0 || mc.player == null || ClientScreen.current() == null) return 1.0F;
        return isMovementAllowed(ClientScreen.current()) ? 1.0F - percent / 100.0F : 1.0F;
    }

    private static Set<String> defaultAllowedScreens() {
        LinkedHashSet<String> screens = new LinkedHashSet<>();
        screens.add(AbstractContainerScreen.class.getName());
        screens.add(PauseScreen.class.getName());
        screens.add(CreativeModeInventoryScreen.class.getName());
        screens.add(InventoryScreen.class.getName());
        screens.add(ContainerScreen.class.getName());
        return screens;
    }

    private static java.util.List<BooleanGroupValue.Member> defaultClickGuiSections() {
        return java.util.List.of(
                SECTION_MODULES,
                SECTION_SETTINGS,
                SECTION_MAP,
                SECTION_SCHEMATICS,
                SECTION_LITEMATICA);
    }

    private static java.util.List<BooleanGroupValue.Member> defaultMovementToggles() {
        return java.util.List.of(
                TOGGLE_JUMP,
                TOGGLE_SNEAK,
                TOGGLE_SPRINT);
    }

    private static Set<String> defaultBlockedScreens() {
        return new LinkedHashSet<>(Set.of(
                AbstractSignEditScreen.class.getName(),
                AbstractCommandBlockEditScreen.class.getName(),
                StructureBlockEditScreen.class.getName(),
                AnvilScreen.class.getName(),
                BookEditScreen.class.getName(),
                BookSignScreen.class.getName()
        ));
    }

    @Override
    public void onEnable() {
        resetGrimState();
        syncMovementKeysFromPhysical();
    }

    @Override
    public void onDisable() {
        flushHeldPackets();
        resetGrimState();
        syncMovementKeysFromPhysical();
    }

    @EventHandler(priority = Integer.MAX_VALUE)
    private void onWorldChange(WorldChangeEvent event) {
        heldPackets.clear();
        resetGrimState();
    }

    @Override
    public void onTick() {
        if (ClientScreen.current() != null) {
            ScreenCatalog.registerSeen(ClientScreen.current());
        }

        if (mc.player == null) {
            // Nothing to replay into; a stale click flushed after a rejoin is rejected by the server
            // after the client already applied it, so drop the session state instead of holding it.
            heldPackets.clear();
            resetGrimState();
            return;
        }

        if (ClientScreen.current() == null) {
            suppressedServerClose = false;
        }

        if (!bufferedMode()) {
            if (grimPhase != GrimPhase.IDLE || !heldPackets.isEmpty()) resetGrimState();
            tickNormal();
            return;
        }

        tickGrim();
    }

    @EventHandler
    public void onMovementInput(MovementInputEvent event) {
        if (mc.player == null || ClientScreen.current() == null) {
            return;
        }

        if (!bufferedMode()) {
            applyMovementToEvent(event, isMovementAllowed(ClientScreen.current()));
            return;
        }

        if (movementBlocked || isBlockingGrimPhase()) {
            clearMovementEvent(event);
            return;
        }

        applyMovementToEvent(event, isMovementAllowed(ClientScreen.current()));
    }

    private boolean isBlockingGrimPhase() {
        return grimPhase == GrimPhase.STOPPING
                || grimPhase == GrimPhase.FLUSHING
                || grimPhase == GrimPhase.CLOSING;
    }

    private void applyMovementToEvent(MovementInputEvent event, boolean canMove) {
        if (!canMove || mc.getWindow() == null) {
            clearMovementEvent(event);
            return;
        }

        event.setForward(isPhysicallyPressed(mc.options.keyUp));
        event.setBackward(isPhysicallyPressed(mc.options.keyDown));
        event.setLeft(isPhysicallyPressed(mc.options.keyLeft));
        event.setRight(isPhysicallyPressed(mc.options.keyRight));
        event.setJump(movementToggles.get(TOGGLE_JUMP) && isPhysicallyPressed(mc.options.keyJump));
        event.setSneak(movementToggles.get(TOGGLE_SNEAK) && isPhysicallyPressed(mc.options.keyShift));
        event.setSprint(movementToggles.get(TOGGLE_SPRINT) && isPhysicallyPressed(mc.options.keySprint));
    }

    private void clearMovementEvent(MovementInputEvent event) {
        event.setForward(false);
        event.setBackward(false);
        event.setLeft(false);
        event.setRight(false);
        event.setJump(false);
        event.setSprint(false);
        event.setSneak(false);

        if (mc.player != null && mc.player.input != null) {
            ((InputAccessor) mc.player.input).setPlayerInput(new Input(false, false, false, false, false, false, false));
        }
    }

    @EventHandler
    public void onPacketSend(PacketEvent.Send event) {
        if (!bufferedMode() || mc == null || mc.player == null) return;

        Packet<?> packet = event.getPacket();
        if (packet instanceof ServerboundContainerClickPacket click) {
            if (flushingPackets) return;
            if (heldPackets.size() >= MAX_HELD_CLICKS) flushHeldPackets();
            if (shouldArmCloseOnMove(click)) {
                closeOnMove = true;
            }
            if (shouldBufferClickPacket(click)) {
                heldPackets.add(click);
                event.cancel();
            } else if (!heldPackets.isEmpty()) {
                // Never let an unbuffered click overtake earlier held clicks and desync stateId.
                flushHeldPackets();
            }
            return;
        }

        if (packet instanceof ServerboundContainerClosePacket close) {
            if (allowClosePacket) return;
            if (requestClose(close.getContainerId())) {
                event.cancel();
            }
        }
    }

    @EventHandler
    public void onPacketReceive(PacketEvent.Receive event) {
        if (event.isCancelled()) return;
        Packet<?> packet = event.getPacket();
        if (packet instanceof ClientboundOpenScreenPacket || packet instanceof ClientboundMountScreenOpenPacket
                || packet instanceof ClientboundContainerClosePacket) {
            boolean hadPendingClicks = !heldPackets.isEmpty();
            // A server menu transition ends the previous session, even if its ID is reused.
            // Do not flush old clicks or let a delayed local close affect the new menu.
            heldPackets.clear();
            resetGrimState();
            if (packet instanceof ClientboundContainerClosePacket close && close.getContainerId() == 0
                    && !hadPendingClicks && bufferedMode() && cancelServerClose.get()
                    && ClientScreen.current(mc) instanceof InventoryScreen) {
                event.cancel();
                suppressedServerClose = true;
            }
        }
    }

    public boolean shouldCancelHandledScreenClose(AbstractContainerScreen<?> screen) {
        return bufferedMode() && requestClose(syncId(screen));
    }

    public boolean shouldCancelCloseHandledScreen() {
        if (!bufferedMode() || mc == null || mc.player == null) return false;
        if (!(ClientScreen.current() instanceof AbstractContainerScreen<?>)) return false;
        return requestClose(mc.player.containerMenu.containerId);
    }

    private boolean bufferedMode() {
        return mode.get() == Mode.GRIM && !isSingleplayerLocal();
    }

    private void tickNormal() {
        applyMovementForCurrentScreen(isMovementAllowed(ClientScreen.current()));
    }

    private void tickGrim() {
        if (isSingleplayerLocal()) {
            if (!heldPackets.isEmpty()) flushHeldPackets();
            if (grimPhase != GrimPhase.IDLE) resetGrimState();
            movementBlocked = false;
            applyMovementForCurrentScreen(isMovementAllowed(ClientScreen.current()));
            return;
        }

        boolean carriedEmpty = mc.player == null || mc.player.containerMenu == null
                || mc.player.containerMenu.getCarried().isEmpty();
        if (closeOnMove && ClientScreen.current() instanceof InventoryScreen && carriedEmpty
                && hasGrimInventoryMovementRisk()) {
            requestClose(syncId(ClientScreen.current()));
            closeOnMove = false;
        } else if (!(ClientScreen.current() instanceof InventoryScreen)) {
            closeOnMove = false;
        }

        boolean grimManaged = shouldManageCurrentHandledScreen();

        if (grimManaged) {
            if (grimPhase == GrimPhase.IDLE) {
                grimPhase = GrimPhase.ACTIVE;
            }
            if (grimPhase == GrimPhase.ACTIVE) {
                movementBlocked = false;
                syncMovementKeysFromPhysical();
                if (!heldPackets.isEmpty() && !hasGrimInventoryMovementRisk()
                        && PacketWindow.INSTANCE.stationaryForClick()) {
                    flushHeldPackets();
                }
            }
        } else if (grimPhase == GrimPhase.ACTIVE) {
            if (mc.player != null && mc.player.containerMenu != null && mc.getConnection() != null
                    && !heldPackets.isEmpty()
                    && heldPackets.getFirst().containerId() == mc.player.containerMenu.containerId) {
                flushHeldPackets();
            } else {
                heldPackets.clear();
            }
            resetGrimState();
        }

        if (!grimManaged && grimPhase == GrimPhase.IDLE) {
            movementBlocked = false;
            applyMovementForCurrentScreen(isMovementAllowed(ClientScreen.current()));
            return;
        }

        long elapsed = System.currentTimeMillis() - phaseStartedAt;
        switch (grimPhase) {
            case STOPPING -> {
                movementBlocked = true;
                releaseMovementKeys();
                if (PacketWindow.INSTANCE.stationaryForClick() || elapsed >= STOP_TIMEOUT_MS) {
                    grimPhase = heldPackets.isEmpty() ? GrimPhase.CLOSING : GrimPhase.FLUSHING;
                    phaseStartedAt = System.currentTimeMillis();
                }
            }
            case FLUSHING -> {
                movementBlocked = true;
                releaseMovementKeys();
                flushHeldPackets();
                grimPhase = GrimPhase.CLOSING;
                phaseStartedAt = System.currentTimeMillis();
            }
            case CLOSING -> {
                movementBlocked = true;
                releaseMovementKeys();
                closeInventoryNow();
                grimPhase = GrimPhase.RESUMING;
                phaseStartedAt = System.currentTimeMillis();
            }
            case RESUMING -> {
                movementBlocked = false;
                syncMovementKeysFromPhysical();
                if (elapsed >= RESUME_DELAY_MS) {
                    resetGrimState();
                    if (shouldManageCurrentHandledScreen()) {
                        grimPhase = GrimPhase.ACTIVE;
                    } else {
                        applyMovementForCurrentScreen(isMovementAllowed(ClientScreen.current()));
                    }
                }
            }
            default -> {
            }
        }
    }

    private boolean requestClose(int syncId) {
        if (!shouldManageCurrentHandledScreen()) return false;
        if (syncId < 0) return false;
        if (heldPackets.isEmpty() && !hasGrimInventoryMovementRisk()) return false;
        if (grimPhase != GrimPhase.ACTIVE && grimPhase != GrimPhase.IDLE) return true;

        pendingCloseSyncId = syncId;
        movementBlocked = hasGrimInventoryMovementRisk();
        grimPhase = movementBlocked ? GrimPhase.STOPPING : (heldPackets.isEmpty() ? GrimPhase.CLOSING : GrimPhase.FLUSHING);
        phaseStartedAt = System.currentTimeMillis();
        return true;
    }

    private void flushHeldPackets() {
        if (heldPackets.isEmpty() || mc.getConnection() == null) return;
        flushingPackets = true;
        try {
            for (ServerboundContainerClickPacket packet : heldPackets) {
                if (mc.player != null && mc.player.containerMenu.containerId == packet.containerId()) {
                    mc.getConnection().send(packet);
                }
            }
        } finally {
            heldPackets.clear();
            flushingPackets = false;
        }
    }

    private void closeInventoryNow() {
        if (mc.player == null || mc.getConnection() == null) return;
        if (pendingCloseSyncId < 0 || mc.player.containerMenu.containerId != pendingCloseSyncId) return;
        // XCarry keeps the crafting grid and cursor: the server must never see a close, so none is sent.
        if (!(Modules.enabled(XCarry.class) && mc.player.containerMenu instanceof InventoryMenu)) {
            allowClosePacket = true;
            try {
                mc.getConnection().send(new ServerboundContainerClosePacket(pendingCloseSyncId));
            } finally {
                allowClosePacket = false;
            }
        }
        mc.player.clientSideCloseContainer();
        pendingCloseSyncId = -1;
    }

    private boolean shouldArmCloseOnMove(ServerboundContainerClickPacket packet) {
        if (isSingleplayerLocal()) return false;
        boolean carriedEmpty = mc.player == null || mc.player.containerMenu == null
                || mc.player.containerMenu.getCarried().isEmpty();
        return ClientScreen.current() instanceof InventoryScreen
                && carriedEmpty
                && shouldManageCurrentHandledScreen()
                && packet.containerId() == syncId(ClientScreen.current())
                && heldPackets.isEmpty()
                && !hasGrimInventoryMovementRisk()
                && grimPhase != GrimPhase.STOPPING
                && grimPhase != GrimPhase.FLUSHING
                && grimPhase != GrimPhase.CLOSING;
    }

    public boolean hasHeldClicks() {
        return !heldPackets.isEmpty();
    }

    private boolean shouldBufferClickPacket(ServerboundContainerClickPacket packet) {
        if (isSingleplayerLocal()) return false;
        // Never buffer automated InventorySwap clicks — doing so desyncs sentWindowClicks and causes ghost items.
        if (InventorySwap.INSTANCE.isInternalSwap()) return false;
        // Buffering is only safe while the server still owns this session and the replay stays
        // bounded; otherwise the click is sent so the server can reject it and resync the client.
        if (suppressedServerClose || heldPackets.size() >= MAX_HELD_CLICKS) return false;
        return shouldManageCurrentHandledScreen()
                && packet.containerId() == syncId(ClientScreen.current())
                && (!heldPackets.isEmpty() || hasGrimInventoryMovementRisk() || grimPhase == GrimPhase.STOPPING);
    }

    private boolean shouldManageCurrentHandledScreen() {
        Screen current = ClientScreen.current(mc);
        if (current instanceof CreativeModeInventoryScreen) return false;
        return syncId(current) >= 0 && isMovementAllowed(current);
    }

    private boolean isSingleplayerLocal() {
        return mc != null && mc.hasSingleplayerServer();
    }

    public void setMinecraftForTest(Minecraft testMc) {
        this.mc = testMc != null ? testMc : Minecraft.getInstance();
    }

    public void resetForTest() {
        heldPackets.clear();
        resetGrimState();
    }

    public boolean shouldBufferClickPacketForTest(ServerboundContainerClickPacket packet, boolean managedScreen,
                                                  int openSyncId, boolean movingRisk) {
        if (isSingleplayerLocal() || InventorySwap.INSTANCE.isInternalSwap()) return false;
        if (suppressedServerClose || heldPackets.size() >= MAX_HELD_CLICKS) return false;
        return managedScreen && packet.containerId() == openSyncId
                && (!heldPackets.isEmpty() || movingRisk || grimPhase == GrimPhase.STOPPING);
    }

    public boolean shouldArmCloseOnMoveForTest(boolean inventoryScreen, boolean carriedEmpty, boolean managedScreen,
                                               int openSyncId, ServerboundContainerClickPacket packet, boolean movingRisk) {
        if (isSingleplayerLocal()) return false;
        return inventoryScreen && carriedEmpty && managedScreen
                && packet.containerId() == openSyncId
                && heldPackets.isEmpty() && !movingRisk
                && grimPhase != GrimPhase.STOPPING
                && grimPhase != GrimPhase.FLUSHING
                && grimPhase != GrimPhase.CLOSING;
    }

    public int heldPacketCountForTest() {
        return heldPackets.size();
    }

    public void onWorldChangeForTest(WorldChangeEvent event) {
        onWorldChange(event);
    }

    private boolean isMovementAllowed(Screen screen) {
        if (screen == null || mc.player == null) return false;
        if (screen instanceof ClickGuiScreen) {
            if (isClickGuiTextInputActive(screen)) return false;
            BooleanGroupValue.Member section = switch (ClickGuiRenderer.activeSectionId()) {
                case "combatant:modules" -> SECTION_MODULES;
                case "combatant:settings" -> SECTION_SETTINGS;
                case "combatant:map" -> SECTION_MAP;
                case "combatant:schematics" -> SECTION_SCHEMATICS;
                default -> null; // Unknown or addon sections are locked by default.
            };
            return section != null && clickGuiSections.get(section);
        }
        // Key bind editing and color picking are modal, never movement-allowed.
        if (screen instanceof ClickGuiEditorScreen || screen instanceof ClickGuiPickerScreen) return false;
        if (isClickGuiTextInputActive(screen)) return false;
        if (textFieldDisablesMovement.get() && hasActiveTextField(screen)) return false;
        if (ScreenCatalog.matches(screen, blockedScreens.get())) return false;
        if (isSafeVanillaNonInventoryScreen(screen)) return true;
        return ScreenCatalog.matches(screen, allowedScreens.get());
    }

    private boolean isSafeVanillaNonInventoryScreen(Screen screen) {
        if (screen == null || screen instanceof AbstractContainerScreen<?>) return false;

        String name = screen.getClass().getName();
        return name.startsWith("net.minecraft.client.gui.screens.");
    }

    private boolean isClickGuiTextInputActive(Screen screen) {
        if (!(screen instanceof ClickGuiScreen
                || screen instanceof ClickGuiEditorScreen
                || screen instanceof ClickGuiPickerScreen)) {
            return false;
        }
        return ClickGuiRenderer.isBlockingModuleKeybinds()
                || ClickGuiRenderer.activeSectionBlocksMovement()
                || RelationsComponent.isMovementInputBlocked();
    }

    private boolean hasActiveTextField(Screen screen) {
        if (screen == null) return false;
        return screen.getFocused() instanceof EditBox field && field.canConsumeInput();
    }

    private int syncId(Screen screen) {
        if (!(screen instanceof AbstractContainerScreen<?> handled)) return -1;
        return handled.getMenu().containerId;
    }

    private void resetGrimState() {
        // Clicks in the buffer were already applied client-side; dropping them silently leaves
        // ghost items, so they are sent before the state is cleared.
        flushHeldPackets();
        heldPackets.clear();
        grimPhase = GrimPhase.IDLE;
        phaseStartedAt = 0L;
        pendingCloseSyncId = -1;
        flushingPackets = false;
        allowClosePacket = false;
        movementBlocked = false;
        closeOnMove = false;
        suppressedServerClose = false;
    }

    private void applyMovementForCurrentScreen(boolean canMove) {
        if (ClientScreen.current() == null) return;
        if (canMove) {
            syncMovementKeysFromPhysical();
        } else {
            releaseMovementKeys();
        }
    }

    private void syncMovementKeysFromPhysical() {
        if (mc.player == null || mc.getWindow() == null) return;
        syncKey(mc.options.keyUp, true);
        syncKey(mc.options.keyDown, true);
        syncKey(mc.options.keyLeft, true);
        syncKey(mc.options.keyRight, true);
        syncKey(mc.options.keyJump, movementToggles.get(TOGGLE_JUMP));
        syncKey(mc.options.keyShift, movementToggles.get(TOGGLE_SNEAK));
        syncKey(mc.options.keySprint, movementToggles.get(TOGGLE_SPRINT));
    }

    private void releaseMovementKeys() {
        mc.options.keyUp.setDown(false);
        mc.options.keyDown.setDown(false);
        mc.options.keyLeft.setDown(false);
        mc.options.keyRight.setDown(false);
        mc.options.keyJump.setDown(false);
        mc.options.keyShift.setDown(false);
        mc.options.keySprint.setDown(false);
    }

    private void syncKey(KeyMapping key, boolean allowed) {
        key.setDown(allowed && isPhysicallyPressed(key));
    }

    private boolean isPhysicallyPressed(KeyMapping key) {
        return combatant.client.input.minecraft.MinecraftInputAdapter.isPressed(key);
    }

    private boolean hasGrimInventoryMovementRisk() {
        if (mc.player == null) return false;
        if (mc.player.isSprinting() && (!mc.player.isSwimming() || !mc.player.onGround())) return true;
        if (hasPhysicalGrimMovingInput()) return true;
        if (mc.player.input == null || mc.player.input.keyPresses == null) return false;

        Input input = mc.player.input.keyPresses;
        return input.forward() || input.backward() || input.left() || input.right() || input.jump();
    }

    private boolean hasPhysicalGrimMovingInput() {
        return mc.getWindow() != null
                && (isPhysicallyPressed(mc.options.keyUp)
                || isPhysicallyPressed(mc.options.keyDown)
                || isPhysicallyPressed(mc.options.keyLeft)
                || isPhysicallyPressed(mc.options.keyRight)
                || (movementToggles.get(TOGGLE_JUMP) && isPhysicallyPressed(mc.options.keyJump)));
    }

    public enum Mode {
        NORMAL,
        GRIM
    }

    private enum GrimPhase {
        IDLE,
        ACTIVE,
        STOPPING,
        FLUSHING,
        CLOSING,
        RESUMING
    }
}
