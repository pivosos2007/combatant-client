/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.scene.lod;

import combatant.client.render.engine.scene.spatial.SceneBoundingSphere;
import combatant.client.render.engine.scene.visibility.SceneViewContext;
import combatant.client.render.engine.scene.visibility.SceneViewType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SceneLodResolverTest {
    private static final SceneLodProfile PROFILE = new SceneLodProfile(new float[]{160f, 64f, 16f}, 0.1f);
    private static final SceneBoundingSphere SPHERE = new SceneBoundingSphere(0, 0, 0, 1.0);
    private static final SceneViewContext VIEW = SceneViewContext.secondary(1L, SceneViewType.DEBUG,
            Vec3.ZERO, new Matrix4f(), new Matrix4f().m00(1f).m11(1f), 100, 100, true);

    @Test
    void scratchResolveMatchesImmutableSelectionAcrossBiasAndHistory() {
        SceneLodResolver.Scratch scratch = new SceneLodResolver.Scratch();
        SceneLodSelection unbiased = SceneLodResolver.resolve(PROFILE, VIEW, SPHERE, -1, 0f);
        SceneLodResolver.resolve(PROFILE, VIEW, SPHERE, -1, 0f, scratch);
        assertSelectionEquals(unbiased, scratch);
        assertEquals(1, scratch.level());
        assertEquals(100f, scratch.projectedDiameterPixels(), 1.0e-4f);
        assertEquals(100f, scratch.effectiveDiameterPixels(), 1.0e-4f);
        assertTrue(scratch.changed());

        SceneLodSelection biased = SceneLodResolver.resolve(PROFILE, VIEW, SPHERE, 1, 1f);
        SceneLodResolver.resolve(PROFILE, VIEW, SPHERE, 1, 1f, scratch);
        assertSelectionEquals(biased, scratch);
        assertEquals(2, scratch.level(), "one stop halves 100 px below the 64 px boundary");
        assertEquals(50f, scratch.effectiveDiameterPixels(), 1.0e-4f);
        assertTrue(scratch.changed());

        // Calling with history inside hysteresis keeps the previous level and clears changed.
        SceneLodResolver.resolve(PROFILE, VIEW, SPHERE, 1, 0.75f, scratch);
        assertEquals(1, scratch.level());
        assertEquals(1, SceneLodResolver.resolve(PROFILE, VIEW, SPHERE, 1, 0.75f).level());
        assertFalse(SceneLodResolver.resolve(PROFILE, VIEW, SPHERE, 1, 0.75f).changed());
        SceneLodResolver.resolve(PROFILE, VIEW, SPHERE, 1, 0.75f, scratch);
        assertFalse(scratch.changed());
    }

    @Test
    void nonFiniteProjectionAndBiasStayFailOpen() {
        SceneLodResolver.Scratch scratch = new SceneLodResolver.Scratch();
        SceneBoundingSphere huge = new SceneBoundingSphere(0, 0, 0, 1.0e300);
        SceneLodResolver.resolve(PROFILE, VIEW, huge, 3, 2f, scratch);
        assertEquals(0, scratch.level());
        assertEquals(Float.POSITIVE_INFINITY, scratch.projectedDiameterPixels());
        assertEquals(Float.POSITIVE_INFINITY, scratch.effectiveDiameterPixels());
        assertTrue(scratch.changed());

        SceneLodResolver.resolve(PROFILE, VIEW, SPHERE, 1, Float.NaN, scratch);
        assertEquals(1, scratch.level());
        assertEquals(100f, scratch.effectiveDiameterPixels(), 1.0e-4f);
        assertFalse(scratch.changed());
    }

    @Test
    void invalidInputsAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> SceneLodResolver.resolve(null, VIEW, SPHERE, -1, 0f, new SceneLodResolver.Scratch()));
        assertThrows(IllegalArgumentException.class,
                () -> SceneLodResolver.resolve(PROFILE, null, SPHERE, -1, 0f, new SceneLodResolver.Scratch()));
        assertThrows(IllegalArgumentException.class,
                () -> SceneLodResolver.resolve(PROFILE, VIEW, (SceneBoundingSphere) null, -1, 0f,
                        new SceneLodResolver.Scratch()));
        assertThrows(IllegalArgumentException.class,
                () -> SceneLodResolver.resolve(PROFILE, VIEW, SPHERE, -1, 0f, null));
    }

    private static void assertSelectionEquals(SceneLodSelection expected, SceneLodResolver.Scratch actual) {
        assertEquals(expected.level(), actual.level());
        assertEquals(expected.projectedDiameterPixels(), actual.projectedDiameterPixels(), 1.0e-4f);
        assertEquals(expected.effectiveDiameterPixels(), actual.effectiveDiameterPixels(), 1.0e-4f);
        assertEquals(expected.changed(), actual.changed());
    }
}
