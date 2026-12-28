/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.asset.model.render;

import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

final class ImportedAssetRenderScratchTest {
    @Test
    void renderScratchReusesReleasedMatricesAndResetsBetweenPasses() {
        var scratch = new ImportedAssetCompatibilityRenderer.RenderScratch();
        scratch.begin();
        Matrix4f first = scratch.obtainMatrix();
        Matrix4f second = scratch.obtainMatrix();
        assertNotSame(first, second);

        scratch.releaseMatrix(first);
        assertSame(first, scratch.obtainMatrix());
        scratch.releaseMatrix(null);

        scratch.end();
        assertDoesNotThrow(scratch::begin);
        assertDoesNotThrow(scratch::end);
    }
}
