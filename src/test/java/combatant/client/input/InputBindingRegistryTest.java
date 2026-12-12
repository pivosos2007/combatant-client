/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.input;

import combatant.client.config.MutationPolicy;
import combatant.client.config.MutationResult;
import combatant.client.config.values.BindMode;
import combatant.client.config.values.KeyBindValue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class InputBindingRegistryTest {
    private static final InputFocus.Snapshot GAME = new InputFocus.Snapshot(false, false);
    private static final InputFocus.Snapshot SCREEN = new InputFocus.Snapshot(true, false);
    private InputState state;
    private InputBindingRegistry registry;

    @BeforeEach
    void setUp() {
        CombatantInput.focus().clear();
        state = new InputState();
        registry = new InputBindingRegistry(state);
    }

    @AfterEach
    void tearDown() {
        CombatantInput.focus().clear();
    }

    private void key(String name, InputAction action, InputFocus.Snapshot focus) {
        InputKey key = InputKeyCatalog.fromName(name);
        if (state.apply(key, action)) registry.onStateChanged(key, focus);
        else registry.onFocusChanged(focus);
    }

    @Test
    void unrelatedKeysAndRepeatsNeverQueueChordPresses() {
        InputBindingRegistry.BindingHandle handle = registry.register("action", InputChord.parse("LEFT_CTRL+A"));
        key("B", InputAction.PRESS, GAME);
        key("A", InputAction.PRESS, GAME);
        key("A", InputAction.REPEAT, GAME);
        assertFalse(registry.hasPendingGamePress());
        key("LEFT_CTRL", InputAction.PRESS, GAME);
        assertTrue(registry.hasPendingGamePress());
        assertTrue(handle.consumePress(InputScope.GAME));
        assertFalse(registry.hasPendingGamePress());
        assertFalse(handle.consumePress(InputScope.GAME));
        key("A", InputAction.REPEAT, GAME);
        assertFalse(registry.hasPendingGamePress());
    }

    @Test
    void overlappingChordsDoNotProduceDuplicateEdges() {
        InputBindingRegistry.BindingHandle handle = registry.register("action", InputChord.parse("A+B"));
        handle.addChord(InputChord.parse("B+C"));
        key("A", InputAction.PRESS, GAME);
        key("B", InputAction.PRESS, GAME);
        assertTrue(handle.consumePress(InputScope.GAME));
        key("C", InputAction.PRESS, GAME);
        key("A", InputAction.RELEASE, GAME);
        assertFalse(registry.hasPendingGamePress());
        key("B", InputAction.RELEASE, GAME);
        key("B", InputAction.PRESS, GAME);
        assertTrue(handle.consumePress(InputScope.GAME));
    }

    @Test
    void screenFocusDropsGameQueueButPreservesGlobalQueue() {
        InputBindingRegistry.BindingHandle handle = registry.register("action", InputChord.parse("A"));
        key("A", InputAction.PRESS, GAME);
        assertTrue(registry.hasPendingGamePress());
        registry.onFocusChanged(SCREEN);
        assertFalse(registry.hasPendingGamePress());
        assertFalse(handle.consumePress(InputScope.GAME));
        assertTrue(handle.consumePress(InputScope.GLOBAL));
        registry.onFocusChanged(GAME);
        assertFalse(registry.hasPendingGamePress());
        key("A", InputAction.RELEASE, GAME);
        key("A", InputAction.PRESS, GAME);
        assertTrue(handle.consumePress(InputScope.GAME));
    }

    @Test
    void closingOneHandleRemovesOnlyThatBindingAndItsPendingCount() {
        InputBindingRegistry.BindingHandle first = registry.register("same_name", InputChord.parse("A"));
        InputBindingRegistry.BindingHandle second = registry.register("same_name", InputChord.parse("A"));
        key("A", InputAction.PRESS, GAME);
        first.close();
        assertTrue(registry.hasPendingGamePress());
        assertTrue(second.consumePress(InputScope.GAME));
        assertFalse(registry.hasPendingGamePress());
        assertFalse(first.consumePress(InputScope.GLOBAL));
        key("A", InputAction.RELEASE, GAME);
        key("A", InputAction.PRESS, GAME);
        assertTrue(second.consumePress(InputScope.GAME));
    }

    @Test
    void rebindingWhileHeldDoesNotSynthesizeAnInputEdge() {
        key("A", InputAction.PRESS, GAME);
        InputBindingRegistry.BindingHandle handle = registry.register("action", InputChord.parse("A"));
        assertFalse(registry.hasPendingGamePress());
        key("A", InputAction.RELEASE, GAME);
        key("A", InputAction.PRESS, GAME);
        assertTrue(handle.consumePress(InputScope.GAME));
        registry.clearState();
        assertFalse(registry.hasPendingGamePress());
    }

    @Test
    void mouseAndKeyboardKeysNeverAlias() {
        InputBindingRegistry.BindingHandle mouse = registry.register("mouse", InputChord.parse("MOUSE_LEFT"));
        InputBindingRegistry.BindingHandle keyboard = registry.register("key", InputChord.parse("A"));
        key("MOUSE_LEFT", InputAction.PRESS, GAME);
        assertTrue(mouse.consumePress(InputScope.GAME));
        assertFalse(keyboard.consumePress(InputScope.GAME));
    }

    @Test
    void actionBindingSyncsAutomaticallyWithKeyBindValueAndActiveGating() {
        KeyBindValue value = new KeyBindValue("test_bind", "A");
        ActionBinding binding = ActionBinding.of("test_bind", value, BindMode.PRESS, registry);

        assertEquals(InputChord.parse("A"), value.chord());
        key("A", InputAction.PRESS, GAME);
        assertTrue(binding.isPressed());
        key("A", InputAction.RELEASE, GAME);

        // Mutating KeyBindValue (e.g. config load or GUI capture) atomically rebinds the handle.
        value.fromJson("LEFT_SHIFT+B");
        assertEquals("LEFT_SHIFT+B", value.get());
        key("A", InputAction.PRESS, GAME);
        assertFalse(binding.isPressed());
        key("A", InputAction.RELEASE, GAME);

        key("LEFT_SHIFT", InputAction.PRESS, GAME);
        key("B", InputAction.PRESS, GAME);
        assertTrue(binding.isPressed());
        key("B", InputAction.RELEASE, GAME);
        key("LEFT_SHIFT", InputAction.RELEASE, GAME);

        // Invalid chord mutation is rejected without clobbering the current binding.
        MutationResult invalid = value.set("NOT_A_REAL_KEY", MutationPolicy.INTERACTIVE);
        assertEquals(MutationResult.Status.INVALID, invalid.status());
        assertEquals("LEFT_SHIFT+B", value.get());

        // Deactivating suppresses presses without losing the configured chord.
        binding.setActive(false);
        key("LEFT_SHIFT", InputAction.PRESS, GAME);
        key("B", InputAction.PRESS, GAME);
        assertFalse(binding.isPressed());
        assertEquals("LEFT_SHIFT+B", binding.get());

        binding.close();
    }
}
