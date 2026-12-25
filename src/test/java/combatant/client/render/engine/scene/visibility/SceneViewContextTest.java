/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.scene.visibility;

import combatant.client.render.engine.core.CameraContext;
import combatant.client.render.engine.core.CombatantWorldMatrices;
import combatant.client.render.engine.core.RenderFrameContext;
import combatant.client.render.engine.core.RenderPhase;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.core.policy.VisibilityProvider;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SceneViewContextTest {
    private static final Vec3 CAMERA = new Vec3(10.0, 64.0, -4.0);
    private static final VisibilityProvider PROVIDER = box -> true;

    @AfterEach
    void resetMatrices() {
        CombatantWorldMatrices.reset();
    }

    @Test
    void secondaryCopiesCallerMatricesAndReturnsIndependentAccessors() {
        Matrix4f view = new Matrix4f().translate(1.0f, -2.0f, 3.0f).rotateX(0.2f);
        Matrix4f projection = new Matrix4f().perspective((float) Math.toRadians(70.0), 1.5f, 0.05f, 128.0f);
        Matrix4f viewCopy = new Matrix4f(view);
        Matrix4f projectionCopy = new Matrix4f(projection);

        SceneViewContext context = SceneViewContext.secondary(3L, SceneViewType.DEBUG, CAMERA,
                view, projection, 640, 480, false);
        view.zero();
        projection.zero();

        assertMatrixEquals(viewCopy, context.viewMatrix());
        assertMatrixEquals(projectionCopy, context.projectionMatrix());
        assertMatrixEquals(projectionCopy, context.frustumProjectionMatrix());

        context.viewMatrix().zero();
        context.projectionMatrix().zero();
        context.frustumProjectionMatrix().zero();
        assertMatrixEquals(viewCopy, context.viewMatrix());
        assertMatrixEquals(projectionCopy, context.projectionMatrix());
        assertMatrixEquals(projectionCopy, context.frustumProjectionMatrix());
    }

    @Test
    void primaryUsesSnapshotMatricesAndKeepsThemAfterSnapshotAndInputChanges() {
        Matrix4f view = new Matrix4f().translate(2.0f, 1.0f, -3.0f);
        Matrix4f renderProjection = new Matrix4f().perspective((float) Math.toRadians(70.0), 16.0f / 9.0f, 0.05f, 256.0f);
        Matrix4f unjittered = new Matrix4f(renderProjection).translate(0.001f, -0.002f, 0.0f);
        Matrix4f frustum = new Matrix4f(renderProjection);
        CombatantWorldMatrices.capture(view, renderProjection, unjittered, frustum,
                new Vector2f(0.25f, -0.125f), CAMERA);
        var snapshot = CombatantWorldMatrices.snapshot();
        Matrix4f viewCopy = new Matrix4f(view);
        Matrix4f unjitteredCopy = new Matrix4f(unjittered);
        Matrix4f frustumCopy = new Matrix4f(frustum);

        SceneViewContext context = SceneViewContext.primary(frame(snapshot), null);
        view.zero();
        renderProjection.zero();
        unjittered.zero();
        frustum.zero();
        CombatantWorldMatrices.reset();

        assertTrue(context.stableProjectionAvailable());
        assertMatrixEquals(viewCopy, context.viewMatrix());
        assertMatrixEquals(unjitteredCopy, context.projectionMatrix());
        assertMatrixEquals(frustumCopy, context.frustumProjectionMatrix());

        SceneFrustum reference = new SceneFrustum(viewCopy, frustumCopy, CAMERA, false);
        AABB[] boxes = {
                new AABB(CAMERA.x - 0.5, CAMERA.y - 0.5, CAMERA.z - 5.0,
                        CAMERA.x + 0.5, CAMERA.y + 0.5, CAMERA.z - 4.0),
                new AABB(CAMERA.x + 10.0, CAMERA.y, CAMERA.z - 20.0,
                        CAMERA.x + 11.0, CAMERA.y + 1.0, CAMERA.z - 19.0),
                new AABB(CAMERA.x - 1.0, CAMERA.y - 1.0, CAMERA.z + 100.0,
                        CAMERA.x + 1.0, CAMERA.y + 1.0, CAMERA.z + 101.0)
        };
        for (AABB box : boxes) {
            assertEquals(reference.isVisible(box), context.isInStableFrustum(box));
        }
    }

    @Test
    void withSectionVisibilityPreservesMatricesAndFrustum() {
        Matrix4f view = new Matrix4f().translate(3.0f, -1.0f, 2.0f);
        Matrix4f projection = new Matrix4f().perspective((float) Math.toRadians(60.0), 1.0f, 0.05f, 64.0f);
        SceneViewContext base = SceneViewContext.secondary(7L, SceneViewType.DEBUG, CAMERA,
                view, projection, 320, 240, true);
        SceneViewContext withProvider = base.withSectionVisibility(PROVIDER);

        assertFalse(base.sectionVisibilityEnabled());
        assertTrue(withProvider.sectionVisibilityEnabled());
        assertEquals(PROVIDER, withProvider.sectionVisibilityProvider());
        assertMatrixEquals(base.viewMatrix(), withProvider.viewMatrix());
        assertMatrixEquals(base.projectionMatrix(), withProvider.projectionMatrix());
        assertMatrixEquals(base.frustumProjectionMatrix(), withProvider.frustumProjectionMatrix());
        withProvider.viewMatrix().zero();
        withProvider.projectionMatrix().zero();
        assertMatrixEquals(base.viewMatrix(), withProvider.viewMatrix());
        assertMatrixEquals(base.projectionMatrix(), withProvider.projectionMatrix());
    }

    @Test
    void primaryFallsBackToCameraWhenSnapshotIsMissing() {
        Matrix4f projection = new Matrix4f().perspective((float) Math.toRadians(70.0), 1.0f, 0.05f, 64.0f);
        Matrix4f modelView = new Matrix4f().translate(-1.0f, 2.0f, -3.0f);
        Matrix4f projectionCopy = new Matrix4f(projection);
        Matrix4f modelViewCopy = new Matrix4f(modelView);
        CameraContext camera = new CameraContext(CAMERA, Vec3.ZERO, new Quaternionf(), projection, modelView);
        RenderFrameContext frame = new RenderFrameContext(8L, 0.5f, 1.0f, 1.0f, RenderPhase.NONE,
                camera, null, null, null, null, null, VisibilityProvider.ALWAYS_VISIBLE, null, null);

        SceneViewContext context = SceneViewContext.primary(frame, null);

        assertFalse(context.stableProjectionAvailable());
        assertMatrixEquals(modelViewCopy, context.viewMatrix());
        assertMatrixEquals(projectionCopy, context.projectionMatrix());
        assertMatrixEquals(projectionCopy, context.frustumProjectionMatrix());
        assertTrue(context.isInStableFrustum(new AABB(1.0e6, 1.0e6, 1.0e6, 1.0e6 + 1, 1.0e6 + 1, 1.0e6 + 1)));
        assertTrue(Float.isInfinite(context.projectedSphereRadiusPixels(CAMERA.x, CAMERA.y, CAMERA.z, 1.0)));
    }

    @Test
    void primaryContextIsReusableOnlyForMatchingFrameInputs() {
        captureMatrices();
        var snapshot = CombatantWorldMatrices.snapshot();
        ViewportContext viewport = viewport(1920, 1080);
        SceneViewContext context = SceneViewContext.primary(frame(5L, snapshot, viewport, PROVIDER), null);

        assertTrue(context.matchesPrimaryInputs(frame(5L, snapshot, viewport, PROVIDER), false));
        assertTrue(context.matchesPrimaryInputs(frame(5L, snapshot, viewport(1920, 1080), PROVIDER), false));
        assertFalse(context.matchesPrimaryInputs(frame(6L, snapshot, viewport, PROVIDER), false));
        assertFalse(context.matchesPrimaryInputs(frame(5L, snapshot, viewport(1280, 1080), PROVIDER), false));
        assertFalse(context.matchesPrimaryInputs(frame(5L, snapshot, viewport, PROVIDER), true));
        assertFalse(context.matchesPrimaryInputs(frame(5L, snapshot, viewport, box -> false), false));
        assertFalse(context.matchesPrimaryInputs(frame(5L, snapshot, viewport, null), false));
        assertFalse(context.matchesPrimaryInputs(frame(5L, null, viewport, PROVIDER), false));

        captureMatrices();
        assertFalse(context.matchesPrimaryInputs(
                frame(5L, CombatantWorldMatrices.snapshot(), viewport, PROVIDER), false));

        SceneViewContext secondary = SceneViewContext.secondary(5L, SceneViewType.DEBUG, CAMERA,
                new Matrix4f(), new Matrix4f(), 1920, 1080, false);
        assertFalse(secondary.matchesPrimaryInputs(frame(5L, snapshot, viewport, PROVIDER), false));

        SceneViewContext nullProvider = SceneViewContext.primary(frame(5L, snapshot, viewport, null), null);
        assertTrue(nullProvider.matchesPrimaryInputs(frame(5L, snapshot, viewport, VisibilityProvider.ALWAYS_VISIBLE), false));
    }

    private static void captureMatrices() {
        CombatantWorldMatrices.capture(new Matrix4f(), new Matrix4f().perspective(1.0f, 1.0f, 0.05f, 64.0f),
                new Matrix4f().perspective(1.0f, 1.0f, 0.05f, 64.0f), CAMERA);
    }

    private static ViewportContext viewport(int width, int height) {
        return new ViewportContext(width, height, 1.0f, width, height, 1.0f,
                ViewportContext.ProjectionMode.SCALED, new Matrix4f());
    }

    private static RenderFrameContext frame(long frameId, CombatantWorldMatrices.Snapshot matrices,
                                            ViewportContext viewport, VisibilityProvider provider) {
        return new RenderFrameContext(frameId, 0.5f, 1.0f, 1.0f, RenderPhase.NONE,
                null, viewport, null, null, null, null, provider, null, matrices);
    }

    private static RenderFrameContext frame(CombatantWorldMatrices.Snapshot matrices) {
        return new RenderFrameContext(5L, 0.5f, 1.0f, 1.0f, RenderPhase.NONE,
                null, null, null, null, null, null, VisibilityProvider.ALWAYS_VISIBLE, null, matrices);
    }

    private static void assertMatrixEquals(Matrix4f expected, Matrix4f actual) {
        assertTrue(expected.equals(actual, 0.0f), () -> "expected " + expected + " but was " + actual);
    }
}
