/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.config.values.NumberValue;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding.Result.*;
import static org.junit.jupiter.api.Assertions.*;

class UiControlledDragTest {
    private static final String ACTION = "@mounted.edit";
    private static final UiPointerGesture.Policy THRESHOLD = new UiPointerGesture.Policy(4, 0, false, true);

    private static final class Fixture implements AutoCloseable {
        final UiRuntime runtime = new UiRuntime();
        final NumberValue<Integer> model = new NumberValue<>("size", 2, 0, 10);
        final AtomicBoolean writable = new AtomicBoolean(true);
        final UiNode node;
        final UiSettingBinding<Integer> binding;
        final UiControlledDrag<Integer> route;

        Fixture(UiPointerGesture.Policy policy, UiControlledDrag.Proposal<Integer> proposal) {
            runtime.setTree(new UiNodeSpec("@component:6:Editor:1:a:", UiNodeType.BUTTON, UiProps.EMPTY,
                    UiStyle.DEFAULT, "", Map.of("click", ACTION), Map.of(), List.of()));
            node = runtime.root();
            node.setBounds(new UiBounds(0, 0, 100, 100));
            var identity = node.componentIdentities().getFirst();
            binding = UiSettingBinding.open(identity.owner(), model, Integer.class, () -> true, writable::get);
            route = UiControlledDrag.mount(runtime, identity, "edit", binding, policy, proposal);
        }

        Fixture() { this(null, (initial, frame) -> new UiSettingEditCommand.Int32((int) (frame.x() / 10))); }
        boolean down(float x) { return runtime.input().pointerDown(node, new UiPointerEvent(x, 10, 0)); }
        void move(float x) { runtime.input().updateHover(node, x, 10); }
        boolean up(float x) { return runtime.input().pointerUp(node, new UiPointerEvent(x, 10, 0)); }
        @Override public void close() { runtime.releaseDocument(); }
    }

    @Test void finalReleaseCommitsOnceThroughModelNormalization() throws Exception {
        try (var f = new Fixture()) {
            var changes = new AtomicInteger();
            try (var subscription = f.model.subscribe(ignored -> changes.incrementAndGet())) {
                assertTrue(f.down(10));
                assertEquals(PREVIEWED, f.route.lastResult());
                assertEquals(2, f.model.get().intValue());
                assertEquals(1, f.binding.read().display().intValue());
                assertEquals(2L, f.binding.readCommands().acceptedThrough());
                f.move(45);
                assertEquals(4, f.binding.read().display().intValue());
                assertEquals(0, changes.get());
                assertTrue(f.up(150));
                assertEquals(COMMITTED, f.route.lastResult());
                assertEquals(10, f.model.get().intValue());
                assertEquals(1, changes.get());
                assertEquals(5L, f.binding.readCommands().acceptedThrough());
                assertFalse(f.binding.read().editing());
                assertFalse(f.up(150));
                assertEquals(1, changes.get());
            }
        }
    }

    @Test void repeatedProposalAndExactFinalPositionDoNotAdvancePreviewSequence() {
        try (var f = new Fixture()) {
            assertTrue(f.down(10));
            f.move(11);
            f.move(12);
            f.runtime.input().pumpControls();
            assertEquals(2L, f.binding.readCommands().acceptedThrough());
            assertTrue(f.up(12));
            assertEquals(3L, f.binding.readCommands().acceptedThrough());
            assertEquals(1, f.model.get().intValue());
        }
    }

    @Test void cancellationAbandonsOnlyOwnEditWithoutConsumingSequence() {
        try (var f = new Fixture()) {
            assertTrue(f.down(20));
            f.move(50);
            long sequence = f.binding.readCommands().acceptedThrough();
            f.runtime.input().cancelPointer();
            assertEquals(CANCELLED, f.route.lastResult());
            assertFalse(f.binding.read().editing());
            assertEquals(sequence, f.binding.readCommands().acceptedThrough());
            assertEquals(2, f.model.get().intValue());
        }
    }

    @Test void foreignNativeOrOrderedEditIsNotSuperseded() {
        try (var f = new Fixture()) {
            var foreign = f.binding.begin(0);
            assertNotNull(foreign);
            assertFalse(f.binding.idleForOrderedBegin(0));
            assertTrue(f.down(20));
            assertEquals(BUSY, f.route.lastResult());
            assertEquals(PREVIEWED, f.binding.preview(foreign, 7));
            assertEquals(7, f.binding.read().display().intValue());
            assertEquals(0L, f.binding.readCommands().acceptedThrough());
            assertEquals(CANCELLED, f.binding.cancel(foreign));
            f.runtime.input().pumpControls();
            var base = f.binding.readCommands();
            var begun = f.binding.execute(new UiSettingEditCommand.Begin(base.bindingId(), 1, 0));
            assertEquals(BEGUN, begun.result());
            assertTrue(f.down(20));
            assertEquals(BUSY, f.route.lastResult());
            assertEquals(1L, f.binding.readCommands().editId());
            assertEquals(1L, f.binding.readCommands().acceptedThrough());
        }
    }

    @Test void invalidFinalProposalCannotCommitAnOlderPreview() {
        try (var f = new Fixture(null, (initial, frame) ->
                frame.x() > 100 ? null : new UiSettingEditCommand.Int32((int) (frame.x() / 10)))) {
            assertTrue(f.down(20));
            f.move(80);
            assertEquals(8, f.binding.read().display().intValue());
            assertTrue(f.up(150));
            assertEquals(INVALID, f.route.lastResult());
            assertEquals(2, f.model.get().intValue());
            assertFalse(f.binding.read().editing());
        }
    }

    @Test void stationaryPermissionRevocationAndExternalAbaDoNotWrite() {
        try (var f = new Fixture()) {
            assertTrue(f.down(80));
            f.writable.set(false);
            f.runtime.input().pumpControls();
            assertEquals(READ_ONLY, f.route.lastResult());
            assertEquals(2, f.model.get().intValue());
            assertFalse(f.binding.read().editing());
        }
        try (var f = new Fixture()) {
            assertTrue(f.down(80));
            f.model.set(3);
            f.model.set(2);
            f.move(90);
            assertEquals(STALE, f.route.lastResult());
            assertEquals(2, f.model.get().intValue());
            assertEquals(2L, f.model.revision());
            assertFalse(f.binding.read().editing());
        }
    }

    @Test void sensitivityCanBeRevokedWithoutRevisionChangeWhileStationary() {
        try (var f = new Fixture()) {
            assertTrue(f.down(80));
            f.model.setSensitive(true);
            f.runtime.input().pumpControls();
            assertEquals(UNAVAILABLE, f.route.lastResult());
            assertNull(f.binding.read());
            assertEquals(0L, f.model.revision());
            f.model.setSensitive(false);
            assertFalse(f.binding.read().editing());
            assertEquals(2, f.model.get().intValue());
        }
    }

    @Test void proposalCallbackMayRevokeCaptureWithoutLeavingDraft() {
        var reference = new java.util.concurrent.atomic.AtomicReference<UiRuntime>();
        try (var f = new Fixture(null, (initial, frame) -> {
            reference.get().input().cancelPointer();
            return new UiSettingEditCommand.Int32(9);
        })) {
            reference.set(f.runtime);
            assertTrue(f.down(30));
            assertEquals(CANCELLED, f.route.lastResult());
            assertEquals(2, f.model.get().intValue());
            assertFalse(f.binding.read().editing());
            assertEquals(1L, f.binding.readCommands().acceptedThrough());
        }
    }

    @Test void mountedCommandsCannotBeInjectedWithoutAnAdmittedNativeEvent() {
        try (var f = new Fixture()) {
            var view = f.binding.readCommands();
            var capture = f.runtime.actions().capture(ACTION, f.node);
            assertNotNull(capture);
            assertNull(f.binding.dispatchMountedCommand(f.runtime.actions(), capture, f.node,
                    new UiSettingEditCommand.Begin(view.bindingId(), 1, 0)));
            assertEquals(0L, f.binding.readCommands().acceptedThrough());
        }
    }

    @Test void thresholdRecognizerUsesSameTransactionOnlyAfterSlop() {
        try (var f = new Fixture(THRESHOLD, (initial, frame) ->
                new UiSettingEditCommand.Int32((int) (frame.x() / 10)))) {
            assertTrue(f.down(10));
            f.move(14);
            f.runtime.input().pumpControls();
            assertEquals(0L, f.binding.readCommands().acceptedThrough());
            f.move(30);
            assertEquals(3, f.binding.read().display().intValue());
            assertEquals(2, f.model.get().intValue());
            assertTrue(f.up(90));
            assertEquals(COMMITTED, f.route.lastResult());
            assertEquals(9, f.model.get().intValue());
        }
    }

    @Test void synchronousSetterObserverCanCancelButCannotCauseRetryOrRollback() throws Exception {
        try (var f = new Fixture()) {
            var changes = new AtomicInteger();
            try (var subscription = f.model.subscribe(ignored -> {
                changes.incrementAndGet();
                f.runtime.input().cancelPointer();
            })) {
                assertTrue(f.down(30));
                assertTrue(f.up(80));
                assertEquals(COMMITTED, f.route.lastResult());
                assertEquals(8, f.model.get().intValue());
                assertEquals(1, changes.get());
                assertFalse(f.binding.read().editing());
            }
        }
    }

    @Test void thresholdFrameRetainsPhysicalPressAndFinalPosition() {
        var seen = new java.util.concurrent.atomic.AtomicReference<UiControlledDrag.Frame>();
        try (var f = new Fixture(THRESHOLD, (initial, frame) -> {
            seen.set(frame);
            return new UiSettingEditCommand.Int32((int) (frame.x() - frame.startX()));
        })) {
            assertTrue(f.down(10));
            f.move(20);
            assertEquals(10f, seen.get().startX());
            assertEquals(20f, seen.get().x());
            assertTrue(f.up(17));
            assertEquals(7, f.model.get().intValue());
        }
    }

    @Test void dropGuardIsRepeatedBeforeSetterAndCannotCommitStaleTarget() {
        var calls = new AtomicInteger();
        var proposal = new UiControlledDrag.Proposal<Integer>() {
            @Override public UiSettingEditCommand.Value at(UiSettingBinding.View<Integer> initial,
                                                              UiControlledDrag.Frame frame) {
                return new UiSettingEditCommand.Int32(8);
            }
            @Override public boolean allowsCommit(UiNode origin, UiSettingBinding.View<Integer> initial,
                    UiControlledDrag.Frame frame, UiSettingEditCommand.Value operand) {
                return calls.incrementAndGet() == 1;
            }
        };
        try (var f = new Fixture(null, proposal)) {
            assertTrue(f.down(10));
            assertEquals(8, f.binding.read().display().intValue());
            f.up(20);
            assertEquals(2, calls.get());
            assertEquals(2, f.model.get().intValue());
            assertEquals(CANCELLED, f.route.lastResult());
            assertFalse(f.binding.read().editing());
        }
    }

}
