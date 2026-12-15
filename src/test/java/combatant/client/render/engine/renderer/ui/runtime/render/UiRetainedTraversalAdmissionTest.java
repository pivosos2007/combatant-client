/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import combatant.client.render.engine.ui.effect.UiCoverageField;
import combatant.client.render.engine.ui.effect.UiCoverageProgram;
import combatant.client.render.engine.ui.effect.UiEffectChain;
import combatant.client.render.engine.ui.effect.UiEffectScope;
import combatant.client.render.engine.ui.effect.UiSurfaceResponse;
import combatant.client.render.engine.ui.effect.UiSurfaceRole;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

final class UiRetainedTraversalAdmissionTest {
    private static UiEffectScope.Declaration tint(int rgb) {
        var field = UiCoverageProgram.of(UiCoverageField.linear(0, 0, 1, 0, 0, 1,
                UiCoverageField.Curve.LINEAR));
        var chain = UiEffectChain.of(new UiEffectChain.Step(field, new UiSurfaceResponse.ColorMix(rgb, 1f)));
        return new UiEffectScope.Declaration(UiEffectScope.of(UiSurfaceRole.CONTENT, chain),
                UiEffectScope.Inheritance.APPEND);
    }

    private static UiNode tree() {
        var root = UiNode.fromSpec(UiNodeSpec.root(
                UiNodeSpec.panel("clipped", UiStyle.builder().clip(true).build(),
                        UiNodeSpec.panel("descendant", UiStyle.DEFAULT)),
                UiNodeSpec.panel("sibling", UiStyle.DEFAULT)));
        root.setBounds(new UiBounds(0, 0, 100, 100));
        root.children().get(0).setBounds(new UiBounds(0, 0, Float.MIN_VALUE, 20));
        root.children().get(0).children().getFirst().setBounds(new UiBounds(0, 0, 50, 20));
        root.children().get(1).setBounds(new UiBounds(0, 20, 50, 20));
        return root;
    }

    @Test
    void projectedEmptyClipSkipsDescendantsAndRestoresParentEffectBeforeSibling() {
        var ui = CombatantRenderSystem.ui();
        ui.discardPending();
        var context = new UiRenderContext(ui.drawContext(), null, null, 0f).at(0f, 0f, .25f);
        var root = tree();
        var renderer = new UiRenderer(new UiTextRenderer());
        var outer = tint(0xffffff);
        var inner = tint(0xff0000);
        var visits = new ArrayList<String>();
        renderer.setEffectResolver((node, bounds) -> {
            visits.add(node.key());
            if (node == root) return outer;
            if ("clipped".equals(node.key())) {
                assertEquals(0f, bounds.width());
                return inner;
            }
            assertSame(outer.scope().chain(UiSurfaceRole.CONTENT), context.commands().effects().snapshot());
            return null;
        });
        ui.batcher().begin();
        try {
            renderer.render(root, context);
            assertEquals(List.of(root.key(), "clipped", "sibling"), visits);
            assertFalse(context.commands().effects().active());
            assertTrue(ui.batcher().isActive()); // Caller-owned successful recording is preserved.
        } finally {
            ui.discardPending();
        }
    }

    @Test
    void invalidProjectedScissorsNeverReachGpuAndTheirMarkersBalance() {
        var clips = new UiRuntimeScissorStack();
        assertFalse(clips.push(new UiBounds(Float.NaN, 0, 10, 10), null));
        assertFalse(clips.push(new UiBounds(0, Float.POSITIVE_INFINITY, 10, 10), null));
        assertFalse(clips.push(new UiBounds(Float.MAX_VALUE, 0, Float.MAX_VALUE, 10), null));
        assertFalse(clips.push(new UiBounds(0, 0, Float.NaN, 10), null));
        for (int i = 0; i < 4; i++) clips.pop();
        clips.pop();
    }

    @Test
    void failedRetainedCallbackDiscardsPendingPinAndRestoresEffectScope() {
        var ui = CombatantRenderSystem.ui();
        ui.discardPending();
        var context = new UiRenderContext(ui.drawContext(), null, null, 0f);
        var root = tree();
        var renderer = new UiRenderer(new UiTextRenderer());
        var closed = new AtomicInteger();
        var failure = new IllegalStateException("owner callback failed");
        try (var resources = new RenderResourceManager()) {
            renderer.setEffectResolver((node, bounds) -> {
                if (node == root) return tint(0xffffff);
                assertTrue(context.commands().effects().active());
                ui.batcher().retainSubmissionBorrow(resources, closed::incrementAndGet);
                throw failure;
            });
            ui.batcher().begin();
            try {
                assertSame(failure, assertThrows(IllegalStateException.class, () -> renderer.render(root, context)));
                assertEquals(1, closed.get());
                assertFalse(context.commands().effects().active());
                assertFalse(ui.batcher().isActive());
                assertFalse(ui.hasPendingCommands());
                renderer.setEffectResolver(null);
                ui.batcher().begin();
                renderer.render(UiNode.fromSpec(UiNodeSpec.root()), context);
                assertTrue(ui.batcher().isActive());
                assertEquals(1, closed.get());
            } finally {
                ui.discardPending();
            }
        }
    }
}
