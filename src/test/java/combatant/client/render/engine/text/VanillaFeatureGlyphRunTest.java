/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.text;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.text.backend.TextPlacementMode;
import combatant.client.render.engine.uniform.MeshBuilder;
import net.minecraft.client.renderer.SubmitNodeStorage;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class VanillaFeatureGlyphRunTest {
    @Test
    void meshOnlySinkIsRejectedBeforeOpeningSession() {
        var renderer = VanillaTextRenderer.INSTANCE;
        assertFalse(renderer.isBuilding());
        assertThrows(UnsupportedOperationException.class, () -> renderer.beginGlyphs(1, false, false,
                TextBackendPreference.AUTO, (label, font, mesh, pipeline, placement) -> fail("Unexpected mesh")));
        assertFalse(renderer.isBuilding());
    }

    @Test
    void featureSessionRejectsAmbientClipMutationAndResetsOnEnd() {
        var renderer = VanillaTextRenderer.INSTANCE;
        FeatureGlyphSink sink = new FeatureGlyphSink() {
            @Override public void append(String label, GlyphFont font, MeshBuilder mesh,
                                         RenderPipeline pipeline, TextPlacementMode placement) {
                fail("Unexpected atlas mesh");
            }
            @Override public void appendFeature(VanillaFeatureGlyphRun run) {
                run.close();
                fail("Empty session must not submit features");
            }
        };
        renderer.beginGlyphs(0.5, false, false, TextBackendPreference.AUTO, sink);
        try {
            assertTrue(renderer.isBuilding());
            assertEquals(1.0, renderer.scale);
            assertThrows(UnsupportedOperationException.class, () -> renderer.renderHorizontalFadeClipped(
                    "A", 0, 0, new RenderColor(0xFFFFFFFF), 0, 10, 0, 0, false));
        } finally {
            renderer.end();
        }
        assertFalse(renderer.isBuilding());
        assertEquals(2.0, renderer.scale);
        renderer.begin(1, false, false);
        renderer.end();
        assertFalse(renderer.isBuilding());
    }

    @Test
    void invalidAttachmentsDoNotConsumeRunAndCloseIsFinal() {
        var run = new VanillaFeatureGlyphRun(new SubmitNodeStorage(),
                () -> { throw new AssertionError("Dispatcher resolved without valid attachments"); });
        try {
            assertThrows(IllegalArgumentException.class, () -> run.validateTarget(null, null));
            assertThrows(IllegalArgumentException.class, () -> run.drawTo(null, null));
            assertThrows(IllegalArgumentException.class, () -> run.drawTo(null, null));
        } finally {
            run.close();
        }
        run.close();
        assertThrows(IllegalStateException.class, () -> run.validateTarget(null, null));
        assertThrows(IllegalStateException.class, () -> run.drawTo(null, null));
    }
}
