/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import combatant.client.util.player.inventory.InventorySlotLocks;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.NonNullList;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class CreativeModeInventorySlotLockMixinTest {
    private static final Unsafe UNSAFE;
    private static final Field MINECRAFT_INSTANCE;
    private static final long PLAYER_INVENTORY_OFFSET;
    private static final long INVENTORY_ITEMS_OFFSET;
    private static final long SLOT_WIDGET_SLOT_OFFSET;
    private static final long DESTROY_ITEM_SLOT_OFFSET;
    private static final Method PROTECT_CREATIVE_METHOD;
    private static final Method CONTAINER_SCREEN_CLICK_METHOD;

    static {
        try {
            Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
            unsafeField.setAccessible(true);
            UNSAFE = (Unsafe) unsafeField.get(null);
            MINECRAFT_INSTANCE = Minecraft.class.getDeclaredField("instance");
            MINECRAFT_INSTANCE.setAccessible(true);
            PLAYER_INVENTORY_OFFSET = UNSAFE.objectFieldOffset(Player.class.getDeclaredField("inventory"));
            INVENTORY_ITEMS_OFFSET = UNSAFE.objectFieldOffset(Inventory.class.getDeclaredField("items"));
            SLOT_WIDGET_SLOT_OFFSET = UNSAFE.objectFieldOffset(SlotWidget.class.getDeclaredField("slot"));
            DESTROY_ITEM_SLOT_OFFSET = UNSAFE.objectFieldOffset(
                    CreativeModeInventorySlotLockMixin.class.getDeclaredField("destroyItemSlot"));
            PROTECT_CREATIVE_METHOD = CreativeModeInventorySlotLockMixin.class.getDeclaredMethod(
                    "combatant$protectCreativeInventory",
                    SlotWidget.class, int.class, int.class, ContainerInput.class, CallbackInfo.class);
            PROTECT_CREATIVE_METHOD.setAccessible(true);
            CONTAINER_SCREEN_CLICK_METHOD = AbstractContainerScreenMixin.class.getDeclaredMethod(
                    "combatant$lockedSlotClicked",
                    SlotWidget.class, int.class, int.class, ContainerInput.class, CallbackInfo.class);
            CONTAINER_SCREEN_CLICK_METHOD.setAccessible(true);
        } catch (ReflectiveOperationException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    private Minecraft previousMinecraft;
    private Minecraft fakeMinecraft;
    private LocalPlayer fakePlayer;
    private Inventory playerInventory;
    private CreativeModeInventorySlotLockMixin mixin;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void setUp() throws Exception {
        previousMinecraft = (Minecraft) MINECRAFT_INSTANCE.get(null);
        fakeMinecraft = (Minecraft) UNSAFE.allocateInstance(Minecraft.class);
        fakePlayer = (LocalPlayer) UNSAFE.allocateInstance(LocalPlayer.class);
        playerInventory = (Inventory) UNSAFE.allocateInstance(Inventory.class);
        UNSAFE.putObject(playerInventory, INVENTORY_ITEMS_OFFSET,
                NonNullList.withSize(Inventory.INVENTORY_SIZE, ItemStack.EMPTY));
        UNSAFE.putObject(fakePlayer, PLAYER_INVENTORY_OFFSET, playerInventory);
        fakeMinecraft.player = fakePlayer;
        MINECRAFT_INSTANCE.set(null, fakeMinecraft);
        mixin = new CreativeModeInventorySlotLockMixin() {};
    }

    @AfterEach
    void tearDown() throws Exception {
        if (fakeMinecraft != null) {
            fakeMinecraft.player = null;
            InventorySlotLocks.hasLockedPlayerSlot();
        }
        MINECRAFT_INSTANCE.set(null, previousMinecraft);
    }

    @Test
    void nullSlotWidgetClickOutsideDoesNotThrowOrBlock() {
        lockSlot(12);

        assertFalse(cancelled(null, -999, 0, ContainerInput.PICKUP));
        assertFalse(cancelled(null, -999, 0, ContainerInput.QUICK_MOVE),
                "null widget must not be treated as a null destroy slot");
    }

    @Test
    void nullSlotWidgetStillBlocksLockedSwapButtons() {
        lockSlot(3);
        lockSlot(InventorySlotLocks.OFFHAND);

        assertTrue(cancelled(null, -999, 3, ContainerInput.SWAP));
        assertTrue(cancelled(null, -999, InventorySlotLocks.OFFHAND, ContainerInput.SWAP));
        assertFalse(cancelled(null, -999, 4, ContainerInput.SWAP));
    }

    @Test
    void nullWidgetSlotIsHandledWithoutBreakingLocks() {
        lockSlot(12);
        lockSlot(3);
        SlotWidget widget = widgetFor(null);
        assertNull(widget.slot());

        assertFalse(cancelled(widget, 12, 0, ContainerInput.PICKUP));
        assertFalse(cancelled(widget, 12, 0, ContainerInput.QUICK_MOVE));
        assertFalse(cancelled(widget, 12, 0, ContainerInput.SWAP));
        assertTrue(cancelled(widget, -999, 3, ContainerInput.SWAP));
    }

    @Test
    void lockedPlayerAndDestroySlotClicksStayBlocked() {
        Slot destroySlot = new Slot(new SimpleContainer(1), 0, 0, 0, Slot.Section.CONTAINER);
        UNSAFE.putObject(mixin, DESTROY_ITEM_SLOT_OFFSET, destroySlot);
        SlotWidget destroyWidget = widgetFor(destroySlot);

        assertFalse(cancelled(destroyWidget, 0, 0, ContainerInput.QUICK_MOVE),
                "destroy slot shift-click stays allowed without locks");

        lockSlot(12);
        lockSlot(3);

        assertTrue(cancelled(widgetFor(playerSlot(12)), 12, 0, ContainerInput.PICKUP));
        assertFalse(cancelled(widgetFor(playerSlot(20)), 20, 0, ContainerInput.PICKUP));
        assertTrue(cancelled(widgetFor(playerSlot(20)), 20, 3, ContainerInput.SWAP));
        assertTrue(cancelled(destroyWidget, 0, 0, ContainerInput.QUICK_MOVE));
        assertFalse(cancelled(destroyWidget, 0, 0, ContainerInput.PICKUP));
        assertFalse(cancelled(null, 0, 0, ContainerInput.QUICK_MOVE));
    }

    @Test
    void containerScreenClickGuardHandlesNullWidgetAndOutsideSlot() throws Exception {
        lockSlot(12);
        CallbackInfo ci = new CallbackInfo("slotClicked", true);
        try {
            CONTAINER_SCREEN_CLICK_METHOD.invoke(new AbstractContainerScreenMixin() {}, null,
                    -999, 0, ContainerInput.PICKUP, ci);
        } catch (InvocationTargetException failure) {
            throw new AssertionError("container screen click guard threw", failure.getCause());
        }
        assertFalse(ci.isCancelled());
    }

    private void lockSlot(int slot) {
        InventorySlotLocks.claim(new Object(), slot, "test-" + slot);
        assertTrue(InventorySlotLocks.isLocked(slot));
    }

    private Slot playerSlot(int index) {
        return new Slot(playerInventory, index, 0, 0, Slot.Section.CONTAINER);
    }

    private static SlotWidget widgetFor(Slot slot) {
        SlotWidget widget;
        try {
            widget = (SlotWidget) UNSAFE.allocateInstance(SlotWidget.class);
        } catch (InstantiationException failure) {
            throw new AssertionError(failure);
        }
        UNSAFE.putObject(widget, SLOT_WIDGET_SLOT_OFFSET, slot);
        return widget;
    }

    private boolean cancelled(SlotWidget widget, int slotId, int button, ContainerInput input) {
        CallbackInfo ci = new CallbackInfo("slotClicked", true);
        try {
            PROTECT_CREATIVE_METHOD.invoke(mixin, widget, slotId, button, input, ci);
        } catch (InvocationTargetException failure) {
            throw new AssertionError("creative slot protection threw", failure.getCause());
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
        return ci.isCancelled();
    }
}
