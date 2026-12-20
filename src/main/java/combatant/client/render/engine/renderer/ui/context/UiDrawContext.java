/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.context;

import combatant.client.render.engine.command.UiCommandKind;
import combatant.client.render.engine.renderer.RenderWarpStack;
import combatant.client.render.engine.renderer.ui.OrderedUiBatcher;
import combatant.client.render.engine.renderer.ui.UiRendererSubsystem;
import combatant.client.render.engine.renderer.ui.encoder.UiEncoderRegistry;
import combatant.client.render.engine.renderer.ui.effect.UiEffectStack;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiBackdropState;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiBlurEncoder;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiBoxEncoder;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiCompoundEncoder;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiGlassEncoder;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiGlowEncoder;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiHoneycombEncoder;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiCoverageEncoder;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiMaterialEncoder;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiPathEncoder;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiPathMeshEncoder;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiPolygonEncoder;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiQuadStreamEncoder;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiRadialEncoder;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiRoundedTextureEncoder;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiSdfMeshWriter;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiSurfaceEffectEncoder;
import combatant.client.render.engine.renderer.ui.primitive.UiGeometryComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiRenderComponent;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.impl.UiCompoundSdf;
import combatant.client.render.engine.ui.geometry.impl.UiPrimitive;
import combatant.client.render.engine.ui.geometry.impl.UiStreamPath;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiPathPaint;
import combatant.client.render.helpers.ClipFunction;
import java.util.Objects;

public final class UiDrawContext {
    private final UiRendererSubsystem owner;
    private final UiEncoderRegistry encoders = new UiEncoderRegistry();
    private double opacity = 1;
    private final UiEffectStack effects = new UiEffectStack();
    public UiEffectStack effects() { return effects; }

    private final UiBackdropState backdrop = new UiBackdropState();
    public UiBackdropState backdrop() { return backdrop; }
    private final UiBlurEncoder blur = new UiBlurEncoder(this);
    public UiBlurEncoder blur() { return blur; }
    private final UiBoxEncoder box = new UiBoxEncoder(this);
    public UiBoxEncoder box() { return box; }
    private final UiGlassEncoder glass = new UiGlassEncoder(this);
    public UiGlassEncoder glass() { return glass; }
    private final UiGlowEncoder glow = new UiGlowEncoder(this);
    public UiGlowEncoder glow() { return glow; }
    private final UiHoneycombEncoder honeycomb = new UiHoneycombEncoder(this);
    public UiHoneycombEncoder honeycomb() { return honeycomb; }
    private final UiMaterialEncoder material = new UiMaterialEncoder(this);
    public UiMaterialEncoder material() { return material; }
    private UiCoverageEncoder coverage;
    public UiCoverageEncoder coverage() {
        if (coverage == null) coverage = new UiCoverageEncoder(this);
        return coverage;
    }
    private final UiPathMeshEncoder pathMesh = new UiPathMeshEncoder(this);
    public UiPathMeshEncoder pathMesh() { return pathMesh; }
    private final UiQuadStreamEncoder quadStream = new UiQuadStreamEncoder(this);
    public UiQuadStreamEncoder quadStream() { return quadStream; }
    private final UiRadialEncoder radial = new UiRadialEncoder(this);
    public UiRadialEncoder radial() { return radial; }
    private final UiRoundedTextureEncoder roundedTexture = new UiRoundedTextureEncoder(this);
    public UiRoundedTextureEncoder roundedTexture() { return roundedTexture; }
    private final UiSdfMeshWriter sdfMeshWriter = new UiSdfMeshWriter();
    public UiSdfMeshWriter sdfMeshWriter() { return sdfMeshWriter; }
    private final UiSurfaceEffectEncoder surfaceEffect = new UiSurfaceEffectEncoder(this);
    public UiSurfaceEffectEncoder surfaceEffect() { return surfaceEffect; }

    public void colorOpacity(double value) { owner.colorOpacity(value); }
    public boolean beginAutoBatch() { return owner.beginAutoBatch(); }
    public void endAutoBatch(boolean auto) { owner.endAutoBatch(auto); }

    public void beginLayer() { owner.beginLayer(); }
    public void endLayer() { owner.endLayer(); }

    public UiDrawContext(UiRendererSubsystem owner) {
        this.owner = Objects.requireNonNull(owner);
        encoders.register(UiPrimitive.class, UiPaint.class, new UiPolygonEncoder());
        encoders.register(UiCompoundSdf.class, UiPaint.class, new UiCompoundEncoder());
        encoders.register(UiStreamPath.class, UiPathPaint.class, new UiPathEncoder());
    }

    public UiEncoderRegistry encoders() { return encoders; }
    public OrderedUiBatcher batches() { return owner.batcher(); }
    public double opacity() { return opacity; }
    public double colorOpacity() { return owner.colorOpacity(); }
    public double effectiveOpacity() { return opacity * owner.colorOpacity(); }
    public void record(UiCommandKind kind) { owner.record(kind); }

    public <G extends UiShape, M> UiGeometryComponent<G, M> component(Class<G> geometry, Class<M> material) {
        return encoders.component(geometry, material);
    }

    public void submit(UiRenderComponent component) {
        Objects.requireNonNull(component, "component");
        if (component.opacity() <= 0) return;
        boolean clipped = component.clip() != null;
        if (clipped && !ClipFunction.push(component.clip())) return;
        RenderWarpStack.Scope warp = null;
        double previousOpacity = opacity;
        boolean auto = false;
        try {
            if (component.transform().active()) warp = RenderWarpStack.push(component.transform());
            opacity *= component.opacity();
            if (combatant.client.render.engine.renderer.ui.OrderedUiBatcher.emptyClipAtRecording()) {
                combatant.client.render.engine.core.CombatantRenderSystem.ui().frameCost().recordEmptyClipSkip();
                return;
            }
            auto = owner.beginAutoBatch();
            component.encode(this);
        } finally {
            opacity = previousOpacity;
            if (warp != null) warp.close();
            try {
                owner.endAutoBatch(auto);
            } finally {
                if (clipped) ClipFunction.pop();
            }
        }
    }
}
