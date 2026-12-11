/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.input.minecraft;

import combatant.client.input.InputAction;
import combatant.client.input.InputBindingRegistry;
import combatant.client.input.InputBindingRegistryTestAccessor;
import combatant.client.input.InputFocus;
import combatant.client.input.InputKeyCatalog;
import combatant.client.input.InputScope;
import combatant.client.input.InputState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class MinecraftInputFocusTest {

    @AfterEach
    void resetPlatformOwner() {
        InputState state = new InputState();
        InputFocus focus = new InputFocus();
        InputBindingRegistry bindings = InputBindingRegistryTestAccessor.create(state, focus);
        MinecraftInputAdapter.syncFocus(focus, bindings, null, null, false);
    }

    @Test
    void samePlatformTextOwnerIsReclaimedAfterFocusClearAndDropsGameBindings() {
        InputState state = new InputState();
        InputFocus focus = new InputFocus();
        InputBindingRegistry bindings = InputBindingRegistryTestAccessor.create(state, focus);
        bindings.bind("toggle", "A");

        Object screen = new Object();
        Object editBox = new Object();

        // Initially claims editBox.
        MinecraftInputAdapter.syncFocus(focus, bindings, screen, editBox, false);
        assertTrue(focus.snapshot().textFocused());
        assertTrue(focus.isTextOwnedBy(editBox));

        // Simulate alt-tab calling focus.clear() while platformTextOwner remains editBox.
        focus.clear();
        assertFalse(focus.hasTextOwner());

        // Queue a game press artificially while screen/focus cleared, then syncFocus with same editBox.
        var keyA = InputKeyCatalog.fromName("A");
        state.apply(keyA, InputAction.PRESS);
        InputBindingRegistryTestAccessor.onStateChanged(bindings, keyA, new InputFocus.Snapshot(false, false));
        assertTrue(bindings.hasPendingGamePress());

        // Returning focus to the game with the same editBox still focused must re-claim text focus.
        MinecraftInputAdapter.syncFocus(focus, bindings, screen, editBox, false);
        assertTrue(focus.snapshot().textFocused());
        assertTrue(focus.isTextOwnedBy(editBox));
        assertFalse(bindings.hasPendingGamePress());
        assertFalse(bindings.consumePress("toggle", InputScope.GAME));
    }

    @Test
    void bridgeOwnerPreventsPlatformReclaimUntilBridgeReleases() {
        InputState state = new InputState();
        InputFocus focus = new InputFocus();
        InputBindingRegistry bindings = InputBindingRegistryTestAccessor.create(state, focus);

        Object screen = new Object();
        Object editBox = new Object();
        Object bridgeWidget = new Object();

        // Bridge owns text focus while platform EditBox is focused underneath.
        focus.claimText(bridgeWidget);
        MinecraftInputAdapter.syncFocus(focus, bindings, screen, editBox, true);
        assertTrue(focus.isTextOwnedBy(bridgeWidget));

        // Even if focus was cleared while bridgeHasOwner is true, syncFocus does not steal it for editBox.
        focus.releaseText(bridgeWidget);
        MinecraftInputAdapter.syncFocus(focus, bindings, screen, editBox, true);
        assertFalse(focus.hasTextOwner());

        // Once bridge releases (bridgeHasOwner == false), syncFocus re-claims editBox.
        MinecraftInputAdapter.syncFocus(focus, bindings, screen, editBox, false);
        assertTrue(focus.isTextOwnedBy(editBox));
        assertTrue(focus.snapshot().textFocused());
    }
}
