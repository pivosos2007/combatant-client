/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive;

import combatant.client.render.engine.renderer.RenderWarp;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.encoder.UiPrimitiveEncoder;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.material.UiStroke;
import java.util.Objects;

public final class UiGeometryComponent<G extends UiShape, M> implements UiRenderComponent {
    private final UiPrimitiveEncoder<G, M> encoder;
    private G geometry;
    private M material;
    private UiStroke stroke = UiStroke.NONE;
    private boolean filled = true;
    private double opacity = 1;
    private RenderWarp transform = RenderWarp.IDENTITY;
    private UiShape clip;

    public UiGeometryComponent(UiPrimitiveEncoder<G, M> encoder) {
        this.encoder = Objects.requireNonNull(encoder, "encoder");
    }

    public UiGeometryComponent<G, M> set(G geometry, M material) {
        this.geometry = Objects.requireNonNull(geometry, "geometry");
        this.material = Objects.requireNonNull(material, "material");
        return this;
    }

    public UiGeometryComponent<G, M> style(UiStroke stroke, boolean filled) {
        this.stroke = Objects.requireNonNull(stroke, "stroke");
        this.filled = filled;
        return this;
    }

    public UiGeometryComponent<G, M> opacity(double opacity) {
        this.opacity = Double.isFinite(opacity) ? Math.clamp(opacity, 0, 1) : 0;
        return this;
    }

    public UiGeometryComponent<G, M> transform(RenderWarp transform) {
        this.transform = Objects.requireNonNull(transform, "transform");
        return this;
    }

    public UiGeometryComponent<G, M> clip(UiShape clip) {
        this.clip = clip;
        return this;
    }

    public G geometry() { return geometry; }
    public M material() { return material; }
    public UiStroke stroke() { return stroke; }
    public boolean filled() { return filled; }
    @Override public double opacity() { return opacity; }
    @Override public RenderWarp transform() { return transform; }
    @Override public UiShape clip() { return clip; }

    @Override
    public void encode(UiDrawContext context) {
        if (geometry == null || material == null) throw new IllegalStateException("Component has no draw data");
        encoder.encode(context, this);
    }
}
