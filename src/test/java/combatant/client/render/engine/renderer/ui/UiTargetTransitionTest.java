/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.renderer.ui.UiSurfaceCompositor.Destination;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.GpuMeshHandle;
import combatant.client.render.engine.rhi.RhiGraphicsCommand;
import combatant.client.render.engine.rhi.RhiStats;
import combatant.client.render.engine.rhi.scissor.GlobalScissorState;
import combatant.client.render.engine.ui.effect.UiCompositeSpec.AlphaEncoding;
import combatant.client.render.helpers.ScissorFunction;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Headless target-transition contract for main, replay, offscreen and isolated UI layers. */
final class UiTargetTransitionTest {
    @Test
    void mainReplayOffscreenAndIsolatedTargetsKeepIndependentAdmission() {
        var main = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        var mainAlias = view(main.texture(), 0, 320, 180, false);
        var replay = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        var isolated = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);

        var primary = new Destination(main, AlphaEncoding.OPAQUE);
        var replayDestination = new Destination(replay, AlphaEncoding.PREMULTIPLIED);
        var isolatedDestination = new Destination(isolated, AlphaEncoding.PREMULTIPLIED);
        var alias = new Destination(mainAlias, AlphaEncoding.OPAQUE);

        assertSame(replayDestination, UiSurfaceCompositor.validateDestinations(primary, replayDestination));
        assertNull(UiSurfaceCompositor.validateDestinations(primary, alias));
        assertNull(UiSurfaceCompositor.validateDestinations(isolatedDestination, null));
        assertThrows(IllegalArgumentException.class,
                () -> UiSurfaceCompositor.validateDestinations(primary,
                        new Destination(mainAlias, AlphaEncoding.PREMULTIPLIED)));
        assertThrows(IllegalArgumentException.class,
                () -> UiSurfaceCompositor.validateDestinations(isolatedDestination,
                        new Destination(view(texture(GpuFormat.RGBA8_UNORM), 0, 160, 90, false),
                                AlphaEncoding.PREMULTIPLIED)));
        assertDoesNotThrow(() -> UiSurfaceCompositor.validateSource(isolated, primary, replayDestination));
        assertThrows(IllegalArgumentException.class,
                () -> UiSurfaceCompositor.validateSource(mainAlias, primary, replayDestination));
        assertThrows(IllegalArgumentException.class,
                () -> UiSurfaceCompositor.validateSource(replay, primary, replayDestination));
        // An offscreen/isolated target cannot feed its own composition source.
        assertThrows(IllegalArgumentException.class,
                () -> UiSurfaceCompositor.validateSource(isolated, isolatedDestination, null));
    }

    @Test
    void isolatedLayerLeaseProtectsMainAndReplayAcrossNestedTransitionsAndFailure() {
        var stack = new UiIsolatedSourceStack();
        var main = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        var replay = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        var isolated = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        var child = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        var isolatedDestination = new Destination(isolated, AlphaEncoding.PREMULTIPLIED);

        try (var root = stack.enter()) {
            root.bind(isolated, main, replay);
            root.protectDestinations(new Destination(main, AlphaEncoding.OPAQUE),
                    new Destination(replay, AlphaEncoding.PREMULTIPLIED));
            assertTrue(stack.isCurrent(isolated));
            assertTrue(stack.protects(isolated));
            assertTrue(stack.protects(main));
            assertTrue(stack.protects(replay));
            assertTrue(stack.directWritable(isolatedDestination));
            assertThrows(IllegalArgumentException.class, () -> {
                try (var childLease = stack.enter()) {
                    childLease.bind(main, isolated, null);
                }
            });
            assertTrue(stack.isCurrent(isolated), "failed child source must restore root lease");
            assertTrue(stack.protects(main));
            assertTrue(stack.protects(replay));

            String rootKey = root.descriptor(320, 180).logicalKey();
            String childKey;
            try (var layer = stack.enter()) {
                childKey = layer.descriptor(320, 180).logicalKey();
                layer.bind(child, isolated, replay);
                assertNotEquals(rootKey, childKey);
                assertFalse(stack.isCurrent(isolated));
                assertTrue(stack.isCurrent(child));
                assertTrue(stack.protects(isolated));
                assertTrue(stack.directWritable(new Destination(child, AlphaEncoding.PREMULTIPLIED)));
                assertThrows(IllegalArgumentException.class, () -> {
                    try (var nested = stack.enter()) {
                        nested.bind(main, child, null);
                    }
                });
                assertTrue(stack.isCurrent(child), "nested failure must restore parent isolated layer");
            }
            assertTrue(stack.isCurrent(isolated), "closing isolated layer must restore main composition source");
            assertTrue(stack.protects(main));
            assertTrue(stack.protects(replay));
            try (var sibling = stack.enter()) {
                assertEquals(childKey, sibling.descriptor(320, 180).logicalKey());
            }
            assertTrue(stack.isCurrent(isolated));
        }
        assertFalse(stack.protects(isolated));
        assertFalse(stack.protects(main));
        assertFalse(stack.protects(replay));
        assertFalse(stack.isCurrent(isolated));
    }

    @Test
    void isolatedLayerFailureRestoresMainScissorAndClipParents() {
        ScissorFunction.withReplayScope(() -> {
            GlobalScissorState.push(10, 20, 300, 180);
            var mainScissor = GlobalScissorState.snapshot();
            assertThrows(IllegalStateException.class, () -> UiSpatialClip.unclipped(() -> {
                assertNull(GlobalScissorState.snapshot());
                GlobalScissorState.push(1, 2, 3, 4);
                assertEquals(new GlobalScissorState.Snapshot(1, 2, 3, 4), GlobalScissorState.snapshot());
                throw new IllegalStateException("isolated layer failure");
            }));
            assertEquals(mainScissor, GlobalScissorState.snapshot());
        });
    }

    @Test
    void planExecutorKeepsMainReplayOffscreenAndIsolatedLayerTransitionsInOrder() {
        var mainPrimary = new DrawToken("main:shape");
        var mainReplay = new DrawToken("replay:shape");
        var offscreenLayer = new DrawToken("offscreen:isolated-layer");
        var afterLayer = new DrawToken("main:after-layer");
        var afterReplay = new DrawToken("replay:after-layer");
        var events = new ArrayList<String>();
        var submissions = new ArrayList<List<RhiGraphicsCommand>>();

        var mainBefore = new UiBatchPlan.Pass("Ui.RhiDrawSequence", 1,
                List.of(mainPrimary, mainReplay), List.of(),
                UiBatchPlan.TargetAcquisition.EAGER, 1, (frame, rhi) -> events.add("work:main-before"));
        var isolated = new UiBatchPlan.Pass(UiCompositeSubmission.PASS_LABEL, 1,
                List.of(offscreenLayer), List.of(),
                UiBatchPlan.TargetAcquisition.EAGER, 1, (frame, rhi) -> events.add("work:isolated-layer"));
        var mainAfter = new UiBatchPlan.Pass("Ui.RhiDrawSequence", 1,
                List.of(afterLayer, afterReplay), List.of(),
                UiBatchPlan.TargetAcquisition.EAGER, 1, (frame, rhi) -> events.add("work:main-after"));
        var plan = new UiBatchPlan(List.of(mainBefore, isolated, mainAfter),
                0, 0, 0, 0, 0, 0, 3, 0, 0);

        var primary = new ArrayList<RhiGraphicsCommand>();
        var replay = new ArrayList<RhiGraphicsCommand>();
        UiPassCompiler.appendPassDraws(mainBefore, primary, replay);
        UiPassCompiler.appendPassDraws(isolated, primary, replay);
        UiPassCompiler.appendPassDraws(mainAfter, primary, replay);
        assertEquals(List.of(mainPrimary, offscreenLayer, afterLayer), primary);
        assertEquals(List.of(mainReplay, afterReplay), replay);

        CombatantRhi rhi = recordingBackend(submissions, events);
        new UiPassExecutor().execute(plan, null, rhi);
        assertEquals(List.of(
                List.of(mainPrimary, mainReplay),
                List.of(offscreenLayer),
                List.of(afterLayer, afterReplay)), submissions);
        assertEquals(List.of(
                "draw:main:shape", "draw:replay:shape", "work:main-before",
                "draw:offscreen:isolated-layer", "work:isolated-layer",
                "draw:main:after-layer", "draw:replay:after-layer", "work:main-after"), events);
        assertTrue(plan.passes().isEmpty());
    }

    private static CombatantRhi recordingBackend(List<List<RhiGraphicsCommand>> submissions, List<String> events) {
        var stats = new RhiStats();
        return (CombatantRhi) Proxy.newProxyInstance(CombatantRhi.class.getClassLoader(),
                new Class<?>[]{CombatantRhi.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "stats" -> stats;
                    case "drawMeshes" -> {
                        @SuppressWarnings("unchecked")
                        List<RhiGraphicsCommand> submitted = List.copyOf((List<RhiGraphicsCommand>) args[0]);
                        submissions.add(submitted);
                        for (RhiGraphicsCommand command : submitted) {
                            events.add("draw:" + ((DrawToken) command).name());
                        }
                        yield null;
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private static GpuTexture texture(GpuFormat format) {
        return (GpuTexture) Proxy.newProxyInstance(GpuTexture.class.getClassLoader(),
                new Class<?>[]{GpuTexture.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getFormat" -> format;
                    case "isClosed" -> false;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private static GpuTextureView view(GpuTexture texture, int mip, int width, int height, boolean closed) {
        return (GpuTextureView) Proxy.newProxyInstance(GpuTextureView.class.getClassLoader(),
                new Class<?>[]{GpuTextureView.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "texture" -> texture;
                    case "isClosed" -> closed;
                    case "baseMipLevel" -> mip;
                    case "getWidth" -> width;
                    case "getHeight" -> height;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private record DrawToken(String name) implements RhiGraphicsCommand {
        @Override public GpuMeshHandle mesh() { return null; }
    }
}
