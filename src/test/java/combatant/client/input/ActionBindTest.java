/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.input;

import combatant.client.config.model.LoadResult;
import combatant.client.config.model.MutationResult;
import combatant.client.config.values.ActionBind;
import combatant.client.config.values.BindMode;
import combatant.client.config.values.KeyBindValue;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ActionBindTest {
    private static final InputFocus.Snapshot GAME = new InputFocus.Snapshot(false, false);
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

    private void key(String name, InputAction action) {
        InputKey key = InputKeyCatalog.fromName(name);
        if (state.apply(key, action)) registry.onStateChanged(key, GAME);
        else registry.onFocusChanged(GAME);
    }

    @Test
    void ownershipCollisionIsRejectedBeforeCommitAndNeverReadsForeignRegistration() {
        ActionBind owner = new ActionBind(new KeyBindValue("owner_bind", "A"), BindMode.PRESS);
        assertEquals(MutationResult.Outcome.APPLIED, owner.attach(registry, "test:collision").outcome());
        ActionBind other = new ActionBind(new KeyBindValue("other_bind", "B"), BindMode.PRESS);
        assertEquals(MutationResult.Outcome.PROHIBITED, other.attach(registry, "test:collision").outcome());
        assertFalse(other.isAttached());

        key("A", InputAction.PRESS);
        assertTrue(owner.isHeld());
        assertFalse(other.isHeld());
        assertFalse(other.isHeldAllowScreen());
        assertFalse(other.isPressedOnce());
        assertFalse(other.isPressedAllowScreen());
        assertTrue(owner.isPressedOnce());
        key("A", InputAction.RELEASE);

        owner.detach();
        assertEquals(MutationResult.Outcome.APPLIED, other.attach(registry, "test:collision").outcome());
        assertEquals(MutationResult.Outcome.APPLIED, other.set(InputKeyCatalog.parseChord("C")).outcome());
        assertEquals("C", other.serialized());
        key("C", InputAction.PRESS);
        assertTrue(other.isPressedOnce());
        other.detach();
        key("C", InputAction.RELEASE);
    }

    @Test
    void deniedGateDiscardsQueuedPressesInBothScopes() {
        AtomicBoolean gate = new AtomicBoolean(false);
        ActionBind bind = new ActionBind(new KeyBindValue("gated_bind", "A"), BindMode.PRESS, gate::get);
        bind.attach(registry, "test:gated");

        key("A", InputAction.PRESS);
        assertFalse(bind.isHeld());
        assertFalse(bind.isHeldAllowScreen());
        assertFalse(bind.isPressedOnce());
        assertFalse(bind.isPressedAllowScreen());

        gate.set(true);
        assertTrue(bind.isHeld());
        assertFalse(bind.isPressedOnce());
        assertFalse(bind.isPressedAllowScreen());
        key("A", InputAction.RELEASE);

        key("A", InputAction.PRESS);
        assertTrue(bind.isPressedAllowScreen());
        assertTrue(bind.isPressedOnce());
        bind.detach();
        key("A", InputAction.RELEASE);
    }

    @Test
    void removalWhileHeldStopsQueriesAndQueuesNothing() {
        ActionBind bind = new ActionBind(new KeyBindValue("removable_bind", "A"), BindMode.PRESS);
        bind.attach(registry, "test:removable");

        key("A", InputAction.PRESS);
        assertTrue(bind.isHeld());
        bind.detach();
        assertFalse(bind.isHeld());
        assertFalse(bind.isHeldAllowScreen());
        assertFalse(bind.isPressedOnce());
        assertFalse(bind.isPressedAllowScreen());

        key("A", InputAction.RELEASE);
        key("A", InputAction.PRESS);
        assertFalse(bind.isPressedOnce());
        key("A", InputAction.RELEASE);
    }

    @Test
    void collisionLeavesSecondBindDetachedAndNonePreservesOwnershipAgainstLegacyApi() {
        KeyBindValue firstVal = new KeyBindValue("first_bind", "A");
        ActionBind first = new ActionBind(firstVal, BindMode.PRESS);
        ActionBind second = new ActionBind(new KeyBindValue("second_bind", "B"), BindMode.PRESS);

        assertEquals(MutationResult.Outcome.APPLIED, first.attach(registry, "test:shared").outcome());
        assertTrue(first.isAttached());
        assertEquals(MutationResult.Outcome.UNCHANGED, first.attach(registry, "test:shared").outcome());

        // Collision leaves second cleanly detached
        assertEquals(MutationResult.Outcome.PROHIBITED, second.attach(registry, "test:shared").outcome());
        assertFalse(second.isAttached());

        // Setting chord to NONE keeps ownership reserved; legacy bind/unbind cannot hijack or delete
        assertEquals(MutationResult.Outcome.APPLIED, first.set(InputChord.EMPTY).outcome());
        assertEquals(MutationResult.Outcome.PROHIBITED, second.attach(registry, "test:shared").outcome());
        registry.bind("test:shared", "C");
        registry.unbind("test:shared");
        assertEquals(MutationResult.Outcome.PROHIBITED, second.attach(registry, "test:shared").outcome());

        // Typed storage keeps one immutable canonical chord instance
        assertEquals(MutationResult.Outcome.APPLIED, first.set(InputKeyCatalog.parseChord("A")).outcome());
        assertTrue(firstVal.get() == firstVal.get());

        first.detach();
    }

    @Test
    void hudPhysicalHeldIsIndependentOfExecutionGateAndThrowingGateFailsClosed() {
        AtomicBoolean gate = new AtomicBoolean(false);
        KeyBindValue val = new KeyBindValue("hud_phys", "A");
        ActionBind bind = new ActionBind(val, BindMode.HOLD, gate::get);
        bind.attach(registry, "test:hud_phys");

        try {
            key("A", InputAction.PRESS);
            assertFalse(bind.isHeld());
            assertTrue(bind.isHeldForHud());
            key("A", InputAction.RELEASE);

            // Rebinding while key B is already held must not synthesize a press edge
            key("B", InputAction.PRESS);
            assertEquals(MutationResult.Outcome.APPLIED, bind.set(InputKeyCatalog.parseChord("B")).outcome());
            gate.set(true);
            assertFalse(bind.isPressedOnce());
            assertTrue(bind.isHeld());
            key("B", InputAction.RELEASE);

            // Throwing execution gate fails closed and reports failure incident
            bind.withExecutionGate(() -> { throw new IllegalStateException("gate boom"); });
            key("B", InputAction.PRESS);
            assertFalse(bind.isHeld());
            assertFalse(bind.isPressedOnce());
            assertNotNull(combatant.client.runtime.error.ErrorHandler.failure(val));
            key("B", InputAction.RELEASE);
        } finally {
            bind.detach();
            combatant.client.runtime.error.ErrorHandler.unregister(val);
        }
    }

    @Test
    void focusTransitionDropsGameScopeQueue() {
        ActionBind bind = new ActionBind(new KeyBindValue("focus_bind", "A"), BindMode.PRESS);
        bind.attach(registry, "test:focus_drop");
        try {
            key("A", InputAction.PRESS);
            // Opening a screen drops queued game-scope presses
            registry.onFocusChanged(new InputFocus.Snapshot(true, false));
            assertFalse(bind.isPressedOnce());
            assertTrue(bind.isPressedAllowScreen());
            key("A", InputAction.RELEASE);
        } finally {
            bind.detach();
        }
    }

    @Test
    void closedOwnedBindingHandleRemainsInertEvenAfterReclaim() {
        InputBindingRegistry.OwnedBinding first = registry.registerOwned(new Object(), "test:reclaim", InputKeyCatalog.parseChord("A"));
        assertNotNull(first);
        assertTrue(first.isAttached());

        first.close();
        assertFalse(first.isAttached());

        InputBindingRegistry.OwnedBinding second = registry.registerOwned(new Object(), "test:reclaim", InputKeyCatalog.parseChord("A"));
        assertNotNull(second);
        try {
            key("A", InputAction.PRESS);
            assertFalse(first.isAttached());
            assertFalse(first.isHeld(InputScope.GAME));
            assertFalse(first.isPhysicallyHeld());
            assertFalse(first.consumePress(InputScope.GAME));
            assertFalse(first.replace(InputKeyCatalog.parseChord("B")));

            assertTrue(second.isHeld(InputScope.GAME));
            assertTrue(second.consumePress(InputScope.GAME));
            key("A", InputAction.RELEASE);
        } finally {
            second.close();
        }
    }

    @Test
    void executionPolicyAllowsRuntimeControlDuringSoftPanicWhileBlockingNormal() {
        ActionBind normal = new ActionBind(new KeyBindValue("normal_bind", "A"), BindMode.PRESS)
                .withExecutionPolicy(ActionBind.ExecutionPolicy.NORMAL);
        ActionBind control = new ActionBind(new KeyBindValue("control_bind", "B"), BindMode.PRESS)
                .withExecutionPolicy(ActionBind.ExecutionPolicy.RUNTIME_CONTROL);
        normal.attach(registry, "test:policy_normal");
        control.attach(registry, "test:policy_control");
        try {
            combatant.client.runtime.ClientRuntime.markActive("policy test setup");
            combatant.client.runtime.ClientRuntime.enterSoftPanic("policy test");

            key("A", InputAction.PRESS);
            key("B", InputAction.PRESS);
            assertFalse(normal.isPressedOnce());
            assertFalse(normal.isHeld());
            assertTrue(control.isPressedOnce());
            assertTrue(control.isHeld());
            key("A", InputAction.RELEASE);
            key("B", InputAction.RELEASE);
        } finally {
            normal.detach();
            control.detach();
            combatant.client.runtime.ClientRuntime.markActive("policy test cleanup");
        }
    }
}
