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
import combatant.client.render.engine.renderer.ui.blend.UiBackdropBlendMode;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.clip.UiClipStack;
import combatant.client.render.engine.rhi.scissor.GlobalScissorState;
import combatant.client.render.engine.ui.effect.UiCompositeSpec;
import combatant.client.render.engine.ui.effect.UiCoverageFilter;
import combatant.client.render.engine.ui.effect.UiSpatialEffect;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.helpers.ClipFunction;
import combatant.client.render.helpers.ScissorFunction;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

final class UiCompositeRetainedScenarioTest {
    private static final UiCompositeSpec NORMAL = new UiCompositeSpec(
            new UiCompositeSpec.Blend(UiBackdropBlendMode.NORMAL, 1f), 1f);

    private static UiCompositeGroup group(List<? extends UiCompositeGroup.Entry> entries,
                                          List<UiSpatialEffect> spatial) {
        return new UiCompositeGroup(NORMAL, entries, spatial, null, null);
    }

    @Test
    void nestedRoundedClipChildRestoresParentScissorAndClipOnExitAndFailure() {
        var clipStack = new UiClipStack();
        var outerClip = clipStack.push(UiShape.roundedRect(0, 0, 100, 100, 12));
        var nestedClip = clipStack.push(UiShape.roundedRect(4, 4, 92, 92, 8));
        assertNotNull(outerClip);
        assertNotNull(nestedClip);
        assertEquals(2, nestedClip.primitives().size(), "nested rounded clip keeps both contours");
        assertEquals(92f, nestedClip.logicalBounds().width(), 1e-4f);
        assertEquals(92f, nestedClip.logicalBounds().height(), 1e-4f);

        var inner = group(List.of(new UiCompositeGroup.Direct(batcher -> fail("Recording must not run"))), List.of());
        var scissor = new GlobalScissorState.Snapshot(5, 6, 80, 70);
        var child = new UiCompositeGroup.Child(inner, nestedClip, scissor);
        ScissorFunction.withReplayScope(() -> {
            GlobalScissorState.push(1, 2, 200, 180);
            var parentScissor = GlobalScissorState.snapshot();
            var parentClipStack = new UiClipStack();
            var parentClip = parentClipStack.push(UiShape.roundedRect(10, 20, 150, 120, 16));
            assertNotNull(parentClip);
            ClipFunction.withCapturedSnapshot(parentClip, () -> {
                child.applyLocalScope(() -> {
                    assertEquals(scissor, GlobalScissorState.snapshot());
                    assertEquals(nestedClip, ClipFunction.currentSnapshot());
                    assertEquals(2, ClipFunction.currentSnapshot().primitives().size());
                });
                assertEquals(parentScissor, GlobalScissorState.snapshot());
                assertEquals(parentClip, ClipFunction.currentSnapshot());
                assertThrows(IllegalStateException.class,
                        () -> child.applyLocalScope(() -> { throw new IllegalStateException("child failed"); }));
                assertEquals(parentScissor, GlobalScissorState.snapshot());
                assertEquals(parentClip, ClipFunction.currentSnapshot());
            });
        });
    }

    @Test
    void emptyClippedChildIsCulledBeforePassOrEnergyAllocation() {
        var clipStack = new UiClipStack();
        var first = clipStack.push(UiShape.roundedRect(0, 0, 10, 10, 2));
        var empty = clipStack.push(UiShape.roundedRect(20, 20, 10, 10, 2));
        assertNotNull(first);
        assertNotNull(empty);
        assertTrue(empty.active());
        assertEquals(0f, empty.logicalBounds().width());
        assertEquals(0f, empty.logicalBounds().height());

        var glow = new UiSpatialEffect(UiSpatialEffect.Kind.GLOW, UiSpatialEffect.Placement.INNER,
                new UiCoverageFilter(2f, 0f), 0f, 0f, 0xFF00FF00, 1f);
        var emittingChild = group(List.of(new UiCompositeGroup.Direct(batcher -> {})), List.of(glow));
        var culled = new UiCompositeGroup.Child(emittingChild, empty, null);
        var parent = group(List.of(new UiCompositeGroup.Direct(batcher -> {}), culled), List.of());
        assertEquals(1, parent.entries().size(), "empty clipped child is culled before normalization");
        assertFalse(parent.transportSource());
        assertFalse(parent.emits());

        var onlyCulled = group(List.of(culled), List.of());
        assertTrue(onlyCulled.spec().identity());
        assertTrue(onlyCulled.entries().isEmpty());
        var compiler = new UiPassCompiler();
        var submission = UiCompositeSubmission.group(
                (frame, rhi) -> fail("Culled child resolved destinations"), onlyCulled);
        submission.enqueue(compiler);
        assertFalse(compiler.hasPendingWork(), "culled empty parent creates no composition pass");
    }

    @Test
    void emptyParentClipSkipsProducerBeforeScratchOrResourceAllocation() {
        var clipStack = new UiClipStack();
        var first = clipStack.push(UiShape.roundedRect(0, 0, 10, 10, 2));
        var empty = clipStack.push(UiShape.roundedRect(20, 20, 10, 10, 2));
        assertNotNull(first);
        assertNotNull(empty);
        assertEquals(0f, empty.logicalBounds().width());

        var primary = new UiSurfaceCompositor.Destination(
                view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false), UiCompositeSpec.AlphaEncoding.OPAQUE);
        var calls = new AtomicInteger();
        ClipFunction.withCapturedSnapshot(empty, () -> UiSurfaceCompositor.compositeScope(primary, null,
                new UiCompositeSpec(new UiCompositeSpec.Blend(UiBackdropBlendMode.NORMAL, 1f), .5f),
                source -> {
                    calls.incrementAndGet();
                    fail("Empty parent clip must not execute its producer");
                }));
        assertEquals(0, calls.get());
    }

    @Test
    void repeatedBackdropSubmissionEnqueuesIndependentOrderedBoundaries() {
        var group = group(List.of(new UiCompositeGroup.Direct(batcher -> {})), List.of());
        var resolutions = new AtomicInteger();
        var sentinel = new IllegalStateException("stop before GPU submission");
        var submission = UiCompositeSubmission.group((frame, rhi) -> {
            resolutions.incrementAndGet();
            throw sentinel;
        }, group);
        var compiler = new UiPassCompiler();
        submission.enqueue(compiler);
        var first = compiler.compile(null).passes().getFirst();
        submission.enqueue(compiler);
        var second = compiler.compile(null).passes().getFirst();
        assertNotSame(first, second);
        assertFalse(first.canCoalesceDirect());
        assertTrue(first.transientTargets().isEmpty(), "planning allocates no composition resources");
        assertSame(sentinel, assertThrows(IllegalStateException.class, () -> first.executeWork(null, null)));
        assertSame(sentinel, assertThrows(IllegalStateException.class, () -> second.executeWork(null, null)));
        assertEquals(2, resolutions.get(), "each repeated backdrop boundary resolves again");
    }

    @Test
    void hdrHudOuterLightAndUnpairedReplayFailBeforeRecording() {
        var spec = new UiCompositeSpec(new UiCompositeSpec.Blend(UiBackdropBlendMode.NORMAL, 1f), 1f);
        var glow = new UiSpatialEffect(UiSpatialEffect.Kind.GLOW, UiSpatialEffect.Placement.OUTER,
                new UiCoverageFilter(2f, 0f), 0f, 0f, 0x80FFFFFF, 1f)
                .resolve(320, 180, 320f, 180f);
        assertThrows(IllegalArgumentException.class,
                () -> UiSurfaceCompositor.validateEmissionContract(List.of(glow), false, spec));
        var color = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        var emission = view(texture(GpuFormat.RGBA16_FLOAT), 0, 320, 180, false);
        assertDoesNotThrow(() -> UiSurfaceCompositor.validateEmissionContract(List.of(glow), true, spec));
        var paired = new UiSurfaceCompositor.Destination(color, UiCompositeSpec.AlphaEncoding.PREMULTIPLIED, emission);
        var unpairedReplay = new UiSurfaceCompositor.Destination(color, UiCompositeSpec.AlphaEncoding.PREMULTIPLIED);
        assertThrows(IllegalArgumentException.class,
                () -> UiSurfaceCompositor.validateDestinations(paired, unpairedReplay));
        assertThrows(IllegalArgumentException.class, () -> new UiSurfaceCompositor.Destination(
                color, UiCompositeSpec.AlphaEncoding.PREMULTIPLIED, color));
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
}
