/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.command.UiCommandKind;
import combatant.client.render.engine.renderer.ui.encoder.UiEncoderRegistry;
import combatant.client.render.engine.renderer.ui.primitive.UiBoxComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiGeometryComponent;
import combatant.client.render.engine.renderer.ui.primitive.impl.UiBoxOperations;
import combatant.client.render.engine.ui.geometry.UiPathCurve;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.impl.UiStreamPath;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiComponentSubmissionTest {
    private record TestGeometry(UiRect bounds) implements UiShape {}
    private record TestMaterial(String value) {}

    @Test
    void customGeometryAndMaterialBindWithoutChangingBuiltInDispatch() {
        UiEncoderRegistry registry = new UiEncoderRegistry();
        List<String> seen = new ArrayList<>();
        registry.register(TestGeometry.class, TestMaterial.class, (context, component) -> seen.add(component.material().value()));
        var component = registry.component(TestGeometry.class, TestMaterial.class);
        var geometry = new TestGeometry(UiRect.of(1, 2, 3, 4));
        component.set(geometry, new TestMaterial("first")).encode(null);
        component.set(geometry, new TestMaterial("second")).encode(null);
        assertEquals(List.of("first", "second"), seen);
        assertThrows(IllegalArgumentException.class, () -> registry.component(TestGeometry.class, String.class));
        assertThrows(IllegalArgumentException.class, () -> registry.register(TestGeometry.class, TestMaterial.class, (c, v) -> {}));
    }

    @Test
    void submissionPreservesOrderAndRestoresOpacityAfterFailure() {
        UiRendererSubsystem owner = new UiRendererSubsystem();
        var context = owner.drawContext();
        List<String> order = new ArrayList<>();
        var geometry = new TestGeometry(UiRect.of(0, 0, 10, 10));
        UiGeometryComponent<TestGeometry, String> component = new UiGeometryComponent<>((draw, value) -> {
            order.add(value.material());
            assertEquals(value.opacity(), draw.opacity());
            draw.record(UiCommandKind.SHAPE);
            if (value.material().equals("failure")) throw new IllegalStateException("encoder failure");
        });
        owner.batcher().begin();
        try {
            context.submit(component.set(geometry, "first").opacity(0.4));
            context.submit(component.set(geometry, "second").opacity(0.8));
            assertThrows(IllegalStateException.class, () -> context.submit(component.set(geometry, "failure").opacity(0.5)));
            assertEquals(1, context.opacity());
            assertEquals(List.of("first", "second", "failure"), order);
            assertEquals(3, owner.semanticCommands().size());
        } finally {
            owner.batcher().releaseAfterDeferred();
        }
    }

    @Test
    void deferredQueueReplacementIsOwnedAndRejectsTheWrongQueue() {
        UiRendererSubsystem owner = new UiRendererSubsystem();
        UiRendererSubsystem other = new UiRendererSubsystem();
        var original = owner.batcher();
        owner.detachRecordingQueue(original, true);
        assertNotSame(original, owner.batcher());
        assertTrue(owner.batcher().isActive());
        assertThrows(IllegalStateException.class, () -> owner.detachRecordingQueue(other.batcher(), true));
        owner.recycle(original);
        var replacement = owner.batcher();
        owner.detachRecordingQueue(replacement, false);
        assertSame(original, owner.batcher());
        assertFalse(owner.batcher().isActive());
        assertThrows(IllegalStateException.class, () -> owner.recycle(owner.batcher()));
    }

    @Test
    void roundedFactoriesPreserveExplicitSoftness() {
        int start = 0xff123456;
        int end = 0xffabcdef;
        var corners = assertInstanceOf(UiBoxOperations.RoundedRectCornersQuad.class,
                UiBoxComponent.roundedRectCorners(1, 2, 20, 10, 1, 2, 3, 4, 2.5f, start));
        assertEquals(2.5f, corners.softness());
        assertEquals(start, corners.cTopLeft());
        assertEquals(start, corners.cBottomRight());

        var gradient = assertInstanceOf(UiBoxOperations.RoundedRectGradient3.class,
                UiBoxComponent.roundedRectGradient(1, 2, 20, 10, 3, 2.5f, start, end, 45));
        assertEquals(2.5f, gradient.softness());
        assertEquals(0f, gradient.offsetPx());

        var stroke = assertInstanceOf(UiBoxOperations.RoundedRectStrokeGradient3.class,
                UiBoxComponent.roundedRectStrokeGradient(1, 2, 20, 10, 3, 2.5f, 1f, start, end, 45));
        assertEquals(2.5f, stroke.softness());
        assertEquals(1f, stroke.thickness());
        assertEquals(0f, stroke.offsetPx());

        var defaultGradient = assertInstanceOf(UiBoxOperations.RoundedRectGradient3.class,
                UiBoxComponent.roundedRectGradient(1, 2, 20, 10, 3, start, end, 45));
        assertEquals(0f, defaultGradient.softness());
    }

    @Test
    void streamingGeometryBorrowsCoordinatesAndInvalidatesBoundsOnRebind() {
        double[] coordinates = {2, 3, 7, 9};
        UiStreamPath path = new UiStreamPath().bind(coordinates, 2, UiPathCurve.LINEAR, false);
        assertSame(coordinates, path.coordinates());
        assertEquals(UiRect.of(2, 3, 5, 6), path.bounds());
        assertSame(path.bounds(), path.bounds());
        coordinates[2] = 11;
        path.bind(coordinates, 2, UiPathCurve.SPLINE, true);
        assertEquals(UiRect.of(2, 3, 9, 6), path.bounds());
        assertThrows(IllegalArgumentException.class, () -> path.bind(coordinates, 3, UiPathCurve.LINEAR, false));
    }
}
