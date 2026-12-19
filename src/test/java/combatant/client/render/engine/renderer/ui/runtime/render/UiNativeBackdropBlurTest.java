/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest;
import combatant.client.render.engine.renderer.ui.draw.UiBlurQuality;
import combatant.client.render.engine.renderer.ui.draw.UiBlurSpec;
import combatant.client.render.engine.renderer.ui.primitive.UiBlurComponent;
import combatant.client.render.engine.renderer.ui.primitive.impl.UiBlurOperations;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.material.UiGradient;
import combatant.client.render.engine.ui.material.UiGradientDescriptor;
import combatant.client.render.engine.ui.material.UiGradientStops;
import combatant.client.render.engine.ui.material.UiPaint;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

final class UiNativeBackdropBlurTest {
    private static final UiBounds BOX = new UiBounds(10, 20, 200, 80);

    private static UiGradientDescriptor.Binding gradient(UiGradient.Domain domain, float[] positions,
                                                         int[] colors, UiGradientStops.Spread spread) {
        return new UiGradientDescriptor(domain, positions, null, colors, spread,
                UiGradientStops.Interpolation.PREMULTIPLIED_LINEAR_SRGB).bind();
    }

    private static UiBlurOperations.MaskedBlurRect draw(Object mask, UiBounds box) {
        return assertInstanceOf(UiBlurOperations.MaskedBlurRect.class,
                UiBoxRenderer.nativeBackdropBlurOperation(mask, box, 12, 2, 18, .8f, .5f));
    }

    @Test void horizontalMaskUsesExistingBackdropSourceAndIndependentOpacity() {
        var mask = gradient(new UiGradient.Linear(0, 0), new float[]{0, 1},
                new int[]{0x00ff0000, 0xff00ff00}, UiGradientStops.Spread.PAD);
        var operation = draw(mask, BOX);
        assertEquals(UiBackdropRequest.SceneSource.CURRENT_TARGET, operation.source());
        assertEquals(UiBlurQuality.HIGH, operation.quality());
        assertEquals(1f, operation.offsetPx());
        assertEquals(.5f, operation.alpha());
        assertEquals(.8f, operation.brightness());
        assertEquals(12f, operation.radius());
        assertEquals(200f, operation.bounds().width());
        assertEquals(0, operation.mask().topLeft() >>> 24);
        assertEquals(255, operation.mask().topRight() >>> 24);
        assertEquals(255, operation.mask().bottomRight() >>> 24);
        assertEquals(0, operation.mask().bottomLeft() >>> 24);
        assertEquals(operation.mask(), draw(mask, new UiBounds(90, 40, 200, 80)).mask());
    }

    @Test void diagonalMaskUsesActualReferenceAspectAndAlphaOnly() {
        var mask = gradient(new UiGradient.Linear(45, 0), new float[]{0, 1},
                new int[]{0x000000ff, 0xffff0000}, UiGradientStops.Spread.PAD);
        var paint = draw(mask, BOX).mask();
        assertEquals(0, paint.topLeft() >>> 24);
        assertEquals(182, paint.topRight() >>> 24);
        assertEquals(255, paint.bottomRight() >>> 24);
        assertEquals(73, paint.bottomLeft() >>> 24);
        var square = draw(mask, new UiBounds(0, 0, 80, 80)).mask();
        assertEquals(128, square.topRight() >>> 24, 1);
        assertEquals(128, square.bottomLeft() >>> 24, 1);
    }

    @Test void invisibleMaskAndInvalidBoundsProduceNoCaptureOperation() {
        var mask = gradient(new UiGradient.Linear(90, 0), new float[]{0, 1},
                new int[]{0x00ffffff, 0x00000000}, UiGradientStops.Spread.PAD);
        assertNull(UiBoxRenderer.nativeBackdropBlurOperation(mask, BOX, 12, 1, 18, 1, 1));
        assertNull(UiBoxRenderer.nativeBackdropBlurOperation(mask, new UiBounds(Float.NaN, 0, 1, 1), 0, 1, 18, 1, 1));
        assertNull(UiBoxRenderer.nativeBackdropBlurOperation(mask, BOX, 12, 1, 18, 1, 0));
    }

    @Test void unsupportedMasksCannotBecomeUnmaskedBackdropOperations() {
        assertThrows(IllegalArgumentException.class, () -> draw(Map.of("type", "linear"), BOX));
        assertThrows(IllegalArgumentException.class, () -> draw(gradient(new UiGradient.Radial(.5f, .5f, 1, 1),
                new float[]{0, 1}, new int[]{0, -1}, UiGradientStops.Spread.PAD), BOX));
        assertThrows(IllegalArgumentException.class, () -> draw(gradient(new UiGradient.Linear(0, 3),
                new float[]{0, 1}, new int[]{0, -1}, UiGradientStops.Spread.PAD), BOX));
        assertThrows(IllegalArgumentException.class, () -> draw(gradient(new UiGradient.Linear(0, 0),
                new float[]{0, .5f, 1}, new int[]{0, -1, 0}, UiGradientStops.Spread.PAD), BOX));
        assertThrows(IllegalArgumentException.class, () -> draw(gradient(new UiGradient.Linear(0, 0),
                new float[]{0, 1}, new int[]{0, -1}, UiGradientStops.Spread.REPEAT), BOX));
    }

    @Test void typedRadiusScalesWithRetainedTransformInsteadOfOpacity() {
        var small = UiBlurSpec.ofRadius(2f);
        var big = small.withRadius(18f);
        var fine = assertInstanceOf(UiBlurOperations.LogicalBackdropBlurRect.class,
                UiBoxRenderer.nativeBackdropBlurOperation(small, null, BOX, 8, 2, 1));
        var broad = assertInstanceOf(UiBlurOperations.LogicalBackdropBlurRect.class,
                UiBoxRenderer.nativeBackdropBlurOperation(big, null, BOX, 8, 2, 1));
        assertEquals(4f, fine.renderRadius());
        assertEquals(36f, broad.renderRadius());
        assertEquals(2f, small.radiusPx());
        assertEquals(1f, fine.alpha());
        assertEquals(fine.alpha(), broad.alpha());
        assertEquals(8f, broad.radius());
    }

    @Test void toneAndCoverageDoNotChangeTheRecordedRadius() {
        var spec = UiBlurSpec.ofRadius(12f);
        var changed = spec.withBrightness(.7f).withOpacity(.6f);
        var mask = gradient(new UiGradient.Linear(0, 0), new float[]{0, 1},
                new int[]{0, -1}, UiGradientStops.Spread.PAD);
        var draw = assertInstanceOf(UiBlurOperations.LogicalBackdropBlurRect.class,
                UiBoxRenderer.nativeBackdropBlurOperation(changed, mask, BOX, 12, 1, .5f));
        assertEquals(spec.radiusPx(), draw.renderRadius());
        assertEquals(.7f, draw.brightness());
        assertEquals(.3f, draw.alpha(), 1e-6f);
        assertEquals(0, draw.mask().topLeft() >>> 24);
        assertEquals(255, draw.mask().topRight() >>> 24);
    }

    @Test void simpleNativeFactoryNeedsOnlyGeometryAndVisualRadius() {
        var rect = UiRect.of(10, 20, 200, 80);
        var operation = assertInstanceOf(UiBlurOperations.LogicalBackdropBlurRect.class,
                UiBlurComponent.backdropBlurRect(rect, 8, UiBlurSpec.ofRadius(12)));
        assertEquals(UiBackdropRequest.SceneSource.CURRENT_TARGET, operation.source());
        assertEquals(12f, operation.renderRadius());
        assertEquals(1f, operation.alpha());
        assertEquals(1f, operation.brightness());
        assertNull(operation.mask());
        assertNull(UiBlurComponent.backdropBlurRect(rect, 8, UiBlurSpec.ofRadius(0)));
    }

    @Test void inlineLinearMasksMustBeFiniteAndUnshiftedBeforeRecording() {
        var rect = UiRect.of(10, 20, 200, 80);
        var source = UiBackdropRequest.SceneSource.CURRENT_TARGET;
        var unshifted = UiBlurComponent.backdropBlurRect(rect, 8, source, UiBlurSpec.ofRadius(8), 1f,
                UiPaint.linear(0x00112233, 0xFFABCDEF, 0f, 0f));
        assertNotNull(unshifted);
        assertThrows(IllegalArgumentException.class, () -> UiBlurComponent.backdropBlurRect(
                rect, 8, source, UiBlurSpec.ofRadius(8), 1f, UiPaint.linear(0x00112233, 0xFFABCDEF, 0f, 12f)));
        assertThrows(IllegalArgumentException.class, () -> UiBlurComponent.backdropBlurRect(
                rect, 8, source, UiBlurSpec.ofRadius(8), 1f, UiPaint.linear(0x00112233, 0xFFABCDEF, Float.NaN, 0f)));
    }

    @Test void disabledTypedFilterDoesNotFallBackToLegacyBlur() {
        assertNull(UiBoxRenderer.nativeBackdropBlurOperation(UiBlurSpec.ofRadius(0), null, BOX, 12, 1, 1));
        assertNull(UiBoxRenderer.nativeBackdropBlurOperation(UiBlurSpec.ofRadius(8).withOpacity(0), null, BOX, 12, 1, 1));
        assertThrows(IllegalArgumentException.class,
                () -> UiBoxRenderer.nativeBackdropBlurOperation(Map.of("radiusPx", 8), null, BOX, 12, 1, 1));
    }

}
