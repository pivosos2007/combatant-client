/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.encoder.impl;

import combatant.client.render.engine.command.UiCommandKind;
import combatant.client.render.engine.renderer.ui.draw.impl.UiAnalyticFieldPayload;
import combatant.client.render.engine.renderer.ui.draw.impl.UiMeshPaint;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.encoder.UiPrimitiveEncoder;
import combatant.client.render.engine.renderer.ui.primitive.UiGeometryComponent;
import combatant.client.render.engine.ui.geometry.impl.UiCompoundSdf;
import combatant.client.render.engine.ui.material.*;

public final class UiCompoundEncoder implements UiPrimitiveEncoder<UiCompoundSdf, UiPaint> {
    private final int[] gradientTmp = new int[4];
    private final UiAnalyticFieldPayload field = new UiAnalyticFieldPayload();

    @Override
    public void encode(UiDrawContext context, UiGeometryComponent<UiCompoundSdf, UiPaint> component) {
        UiCompoundSdf compound = component.geometry();
        UiPaint paint = component.material();
        UiMeshPaint.requireColorPaint(paint);
        UiStroke stroke = component.stroke();
        boolean fill = component.filled();
        if (!fill && !stroke.enabled()) return;
        if (!fill && stroke.hasCustomStyle())
            throw new IllegalArgumentException("Custom stroke style requires a centerline contour, not a compound field");
        if (compound.bounds().width() <= 0f || compound.bounds().height() <= 0f) return;
        field.prepare(compound);
        float strokeWidth = fill ? 0f : stroke.thickness();
        context.record(UiCommandKind.SHAPE);
        field.submit(context, paint, gradientTmp, strokeWidth, fill);
    }
}
