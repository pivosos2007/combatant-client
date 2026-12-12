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

import static org.junit.jupiter.api.Assertions.*;

class UiDropTargetTest {
    private static UiNodeSpec node(String key, UiNodeSpec... children) {
        return new UiNodeSpec(key, UiNodeType.PANEL, UiProps.EMPTY, UiStyle.DEFAULT, "", List.of(children));
    }

    private static final class Fixture implements AutoCloseable {
        final UiRuntime runtime = new UiRuntime();
        final UiNode root, container, target, sibling, cover;
        Fixture() {
            runtime.setTree(node("root", node("container", node("target"), node("sibling")), node("cover")));
            root = runtime.root(); container = root.children().get(0); cover = root.children().get(1);
            target = container.children().get(0); sibling = container.children().get(1);
            root.setBounds(new UiBounds(0, 0, 200, 100));
            container.setBounds(new UiBounds(0, 0, 100, 100));
            target.setBounds(new UiBounds(0, 0, 50, 100));
            sibling.setBounds(new UiBounds(50, 0, 50, 100));
            cover.setBounds(new UiBounds(150, 0, 50, 100));
        }
        UiControlledDrag.Frame frame(float x, float y) {
            return new UiControlledDrag.Frame(container.bounds(), container.bounds(), 10, 10, x, y);
        }
        @Override public void close() { runtime.releaseDocument(); }
    }

    @Test void onlyExactSubtreeAndActualReleaseHitAreAdmitted() {
        try (var f = new Fixture()) {
            assertNull(UiDropTarget.capture(f.runtime, f.container, f.cover));
            var drop = UiDropTarget.capture(f.runtime, f.container, f.target);
            assertNotNull(drop);
            assertTrue(drop.accepts(f.runtime, f.container, f.frame(10, 10)));
            assertFalse(drop.accepts(f.runtime, f.container, f.frame(75, 10)));
            assertFalse(drop.accepts(f.runtime, f.sibling, f.frame(10, 10)));
            assertFalse(drop.accepts(f.runtime, f.container, f.frame(Float.NaN, 0)));
        }
    }

    @Test void topmostCoverAndDisabledTargetBlockDrop() {
        try (var f = new Fixture()) {
            var drop = UiDropTarget.capture(f.runtime, f.container, f.target);
            f.cover.setBounds(new UiBounds(0, 0, 50, 100));
            f.cover.state().setDisabled(true);
            assertFalse(drop.accepts(f.runtime, f.container, f.frame(10, 10)));
            f.cover.setBounds(new UiBounds(150, 0, 50, 100));
            f.target.state().setDisabled(true);
            assertFalse(drop.accepts(f.runtime, f.container, f.frame(10, 10)));
        }
    }

    @Test void replacementOfTargetDoesNotRetargetAnOldToken() {
        try (var f = new Fixture()) {
            var drop = UiDropTarget.capture(f.runtime, f.container, f.target);
            f.runtime.setTree(node("root", node("container", node("replacement"), node("sibling")), node("cover")));
            assertFalse(drop.accepts(f.runtime, f.container, f.frame(10, 10)));
        }
    }

    private static final class Mounted implements AutoCloseable {
        final UiRuntime runtime = new UiRuntime();
        final UiNode origin, target;
        final NumberValue<Integer> model = new NumberValue<>("drop", 2, 0, 10);
        final UiSettingBinding<Integer> binding;
        final UiControlledDrag<Integer> route;
        Mounted() {
            runtime.setTree(new UiNodeSpec("@component:6:Editor:1:a:", UiNodeType.PANEL, UiProps.EMPTY,
                    UiStyle.DEFAULT, "", Map.of("click", "@mounted.edit"), Map.of(), List.of(node("zone"))));
            origin = runtime.root(); target = origin.children().getFirst();
            origin.setBounds(new UiBounds(0, 0, 100, 100));
            target.setBounds(new UiBounds(20, 0, 40, 100));
            var identity = origin.componentIdentities().getFirst();
            binding = UiSettingBinding.open(identity.owner(), model, Integer.class, () -> true, () -> true);
            route = UiControlledDrag.mountDrop(runtime, identity, "edit", binding,
                    new UiPointerGesture.Policy(0, 0, false, true, true), (source, initial, frame) -> {
                        var zone = UiDropTarget.capture(runtime, source, target);
                        return zone == null ? null : new UiControlledDrag.DropSample(
                                new UiSettingEditCommand.Int32((int) (frame.x() / 10)), zone);
                    });
        }
        boolean down(float x) { return runtime.input().pointerDown(origin, new UiPointerEvent(x, 10, 0)); }
        void move(float x) { runtime.input().updateHover(origin, x, 10); }
        boolean up(float x) { return runtime.input().pointerUp(origin, new UiPointerEvent(x, 10, 0)); }
        @Override public void close() { runtime.releaseDocument(); }
    }

    @Test void missClearsPreviewOnceAndReturningToZoneCanCommit() {
        try (var f = new Mounted()) {
            assertTrue(f.down(10));
            f.move(30);
            assertTrue(f.binding.read().editing());
            assertEquals(3, f.binding.read().display().intValue());
            f.move(80);
            assertTrue(f.binding.read().editing());
            assertEquals(2, f.binding.read().display().intValue());
            assertEquals(UiSettingBinding.Result.NO_PREVIEW, f.route.lastResult());
            long sequence = f.binding.readCommands().acceptedThrough();
            f.move(90);
            assertEquals(sequence, f.binding.readCommands().acceptedThrough());
            f.move(50);
            assertEquals(5, f.binding.read().display().intValue());
            assertEquals(2, f.model.get().intValue());
            assertTrue(f.up(50));
            assertEquals(5, f.model.get().intValue());
            assertFalse(f.binding.read().editing());
        }
    }

    @Test void releaseOutsideZoneDoesNotCommitLastValidPreview() {
        try (var f = new Mounted()) {
            assertTrue(f.down(10));
            f.move(30);
            assertEquals(3, f.binding.read().display().intValue());
            assertTrue(f.up(80));
            assertEquals(2, f.model.get().intValue());
            assertEquals(UiSettingBinding.Result.NO_PREVIEW, f.route.lastResult());
            assertFalse(f.binding.read().editing());
        }
    }

    @Test void stationaryDropTargetGeometryChangeRevokesPreview() {
        try (var f = new Mounted()) {
            assertTrue(f.down(10));
            f.move(30);
            f.target.setBounds(new UiBounds(50, 0, 40, 100));
            f.runtime.input().pumpControls();
            assertEquals(2, f.binding.read().display().intValue());
            assertTrue(f.binding.read().editing());
            assertEquals(UiSettingBinding.Result.NO_PREVIEW, f.route.lastResult());
            f.move(60);
            assertTrue(f.up(60));
            assertEquals(6, f.model.get().intValue());
        }
    }

}
