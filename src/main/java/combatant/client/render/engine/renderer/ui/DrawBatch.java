/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.renderer.ui.batch.UiBatchDescriptors;
import combatant.client.render.engine.renderer.ui.batch.UiRenderDescriptor;
import combatant.client.render.engine.renderer.ui.blend.UiBackdropBlendSpec;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.ui.effect.UiEffectChain;
import combatant.client.render.engine.renderer.ui.clip.UiScissorSnapshot;
import combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest;
import combatant.client.render.engine.renderer.ui.draw.UiBlurQuality;
import combatant.client.render.engine.ui.material.UiGlassVisual;
import combatant.client.render.engine.uniform.MeshBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class DrawBatch {
    public UiGlassVisual glassVisual = UiGlassVisual.DEFAULT;
    public combatant.client.render.engine.ui.material.UiMaterialLightingSpec.Source materialLightingSource =
            combatant.client.render.engine.ui.material.UiMaterialLightingSpec.Source.NONE;
    public final UiRenderDescriptor type;
    public final MeshBuilder mesh;
    final UiBatchRasterBounds rasterBounds = new UiBatchRasterBounds();
    public GpuTextureView view;
    public GpuSampler sampler;
    public float msdfPxRange;
    public int msdfAtlasWidth;
    public int msdfAtlasHeight;
    public UiBlurQuality blurQuality = UiBlurQuality.DEFAULT;
    public float blurOffsetPx = UiBlurQuality.DEFAULT_OFFSET_PX;
    public UiBackdropRequest backdropRequest = UiBackdropRequest.NONE;
    public UiBackdropBlendSpec backdropBlend = UiBackdropBlendSpec.NORMAL;
    /** Tight logical bounds of GLASS geometry, not the inflated blur capture rectangle. */
    public combatant.client.render.engine.ui.geometry.UiRect glassBounds;
    /** Exact submitted primitive bounds, preserved even when adjacent glass quads are batched. */
    public final List<combatant.client.render.engine.ui.geometry.UiRect> glassRegions = new ArrayList<>();
    combatant.client.render.engine.ui.material.UiGradientStops gradientStops;
    // Null means the domain is carried per vertex; full analytic payloads use a batch domain.
    combatant.client.render.engine.ui.material.UiGradient.Parameters gradientDomain;
    combatant.client.render.engine.ui.material.UiShaderMaterialSpec shaderMaterial;

    boolean hasTablePaint() { return gradientStops != null || shaderMaterial != null; }
    boolean requiresShaderScene() { return shaderMaterial != null && shaderMaterial.scene() != null; }
    boolean requiresShaderCapturedScene() {
        return requiresShaderScene() && shaderMaterial.sceneSource() ==
                combatant.client.render.engine.ui.material.UiMaterialLightingSpec.Source.CAPTURED_SCENE;
    }

    public UiEffectChain effectChain = UiEffectChain.NONE;
    public UiClipSnapshot clipSnapshot = UiClipSnapshot.NONE;
    public UiScissorSnapshot scissorSnapshot = UiScissorSnapshot.NONE;

    public combatant.client.render.engine.ui.material.UiSurfaceMaterialSpec.Mode materialMode;

    public DrawBatch(UiRenderDescriptor type) {
        this.type = type;
        this.mesh = new MeshBuilder(type.pipeline);
    }

    public void begin(GpuTextureView view, GpuSampler sampler,
                      UiScissorSnapshot scissorSnapshot, UiClipSnapshot clipSnapshot) {
        rasterBounds.clear();
        gradientStops = null;
        gradientDomain = null;
        shaderMaterial = null;
        effectChain = UiEffectChain.NONE;
        this.materialMode = null;
        this.glassVisual = UiGlassVisual.DEFAULT;
        this.materialLightingSource = combatant.client.render.engine.ui.material.UiMaterialLightingSpec.Source.NONE;
        this.view = view;
        this.sampler = sampler;
        this.msdfPxRange = 0.0f;
        this.msdfAtlasWidth = 0;
        this.msdfAtlasHeight = 0;
        this.blurQuality = UiBlurQuality.DEFAULT;
        this.blurOffsetPx = UiBlurQuality.DEFAULT_OFFSET_PX;
        this.backdropRequest = UiBackdropRequest.NONE;
        this.glassBounds = null;
        this.glassRegions.clear();
        this.backdropBlend = UiBackdropBlendSpec.NORMAL;
        this.scissorSnapshot = scissorSnapshot != null ? scissorSnapshot : UiScissorSnapshot.NONE;
        this.clipSnapshot = clipSnapshot != null ? clipSnapshot : UiClipSnapshot.NONE;
        if (mesh.isBuilding()) {
            mesh.end();
        }
        mesh.begin();
    }

    public void beginMsdf(GpuTextureView view, GpuSampler sampler, float pxRange, int atlasWidth, int atlasHeight,
                          UiScissorSnapshot scissorSnapshot, UiClipSnapshot clipSnapshot) {
        begin(view, sampler, scissorSnapshot, clipSnapshot);
        this.msdfPxRange = pxRange;
        this.msdfAtlasWidth = atlasWidth;
        this.msdfAtlasHeight = atlasHeight;
    }

    public void beginBlur(GpuTextureView view, GpuSampler sampler, UiBlurQuality quality, float offsetPx,
                          UiBackdropRequest backdropRequest,
                          UiScissorSnapshot scissorSnapshot, UiClipSnapshot clipSnapshot) {
        beginBlur(view, sampler, quality, offsetPx, backdropRequest, UiBackdropBlendSpec.NORMAL,
                scissorSnapshot, clipSnapshot);
    }

    public void beginBlur(GpuTextureView view, GpuSampler sampler, UiBlurQuality quality, float offsetPx,
                          UiBackdropRequest backdropRequest,
                          UiBackdropBlendSpec backdropBlend,
                          UiScissorSnapshot scissorSnapshot, UiClipSnapshot clipSnapshot) {
        begin(view, sampler, scissorSnapshot, clipSnapshot);
        this.blurQuality = quality != null ? quality : UiBlurQuality.DEFAULT;
        this.blurOffsetPx = Float.isFinite(offsetPx) ? Math.max(0.0f, offsetPx) : UiBlurQuality.DEFAULT_OFFSET_PX;
        this.backdropRequest = backdropRequest != null ? backdropRequest : UiBackdropRequest.NONE;
        this.backdropBlend = backdropBlend != null ? backdropBlend : UiBackdropBlendSpec.NORMAL;
    }

    public void includeGlassBounds(combatant.client.render.engine.ui.geometry.UiRect bounds) {
        if (bounds == null || bounds.empty()) return;
        glassRegions.add(bounds);
        if (glassBounds == null) { glassBounds = bounds; return; }
        float x0 = Math.min(glassBounds.x(), bounds.x());
        float y0 = Math.min(glassBounds.y(), bounds.y());
        float x1 = Math.max(glassBounds.x() + glassBounds.width(), bounds.x() + bounds.width());
        float y1 = Math.max(glassBounds.y() + glassBounds.height(), bounds.y() + bounds.height());
        glassBounds = new combatant.client.render.engine.ui.geometry.UiRect(x0, y0, x1 - x0, y1 - y0);
    }

    public boolean canMerge(UiRenderDescriptor type, GpuTextureView view, GpuSampler sampler,
                            UiScissorSnapshot scissorSnapshot, UiClipSnapshot clipSnapshot) {
        if (hasTablePaint() || this.type != type || !sameState(this.scissorSnapshot, scissorSnapshot)
                || !sameState(this.clipSnapshot, clipSnapshot)) return false;
        if (type.requiresMaterialScene() || type.usesMaterialTexture()) return false;
        if (!type.usesSampler) return true;
        return this.view == view && this.sampler == sampler;
    }

    public boolean canMergeMsdf(GpuTextureView view, GpuSampler sampler, float pxRange, int atlasWidth, int atlasHeight,
                                UiScissorSnapshot scissorSnapshot, UiClipSnapshot clipSnapshot) {
        return canMerge(UiBatchDescriptors.SVG_MSDF, view, sampler, scissorSnapshot, clipSnapshot)
                && Float.compare(this.msdfPxRange, pxRange) == 0
                && this.msdfAtlasWidth == atlasWidth
                && this.msdfAtlasHeight == atlasHeight;
    }

    public boolean canMergeBlur(UiRenderDescriptor type, GpuTextureView view, GpuSampler sampler,
                                UiBlurQuality quality, float offsetPx,
                                UiBackdropRequest backdropRequest,
                                UiScissorSnapshot scissorSnapshot, UiClipSnapshot clipSnapshot) {
        return canMergeBlur(type, view, sampler, quality, offsetPx, backdropRequest, UiBackdropBlendSpec.NORMAL,
                scissorSnapshot, clipSnapshot);
    }

    public boolean canMergeBlur(UiRenderDescriptor type, GpuTextureView view, GpuSampler sampler,
                                UiBlurQuality quality, float offsetPx,
                                UiBackdropRequest backdropRequest,
                                UiBackdropBlendSpec backdropBlend,
                                UiScissorSnapshot scissorSnapshot, UiClipSnapshot clipSnapshot) {
        // A shared mesh would move the second effect's read ahead of the first effect's write.
        if (backdropRequest != null && backdropRequest.requiresOrderedTargetRead()) {
            return false;
        }
        UiBlurQuality normalizedQuality = quality != null ? quality : UiBlurQuality.DEFAULT;
        float normalizedOffset = Float.isFinite(offsetPx) ? Math.max(0.0f, offsetPx) : UiBlurQuality.DEFAULT_OFFSET_PX;
        return canMerge(type, view, sampler, scissorSnapshot, clipSnapshot)
                && this.blurQuality == normalizedQuality
                && Float.compare(this.blurOffsetPx, normalizedOffset) == 0
                && Objects.equals(this.backdropRequest,
                backdropRequest != null ? backdropRequest : UiBackdropRequest.NONE)
                && Objects.equals(this.backdropBlend,
                backdropBlend != null ? backdropBlend : UiBackdropBlendSpec.NORMAL);
    }

    private static boolean sameState(UiScissorSnapshot a, UiScissorSnapshot b) {
        return a != null && b != null && a.id() == b.id();
    }

    private static boolean sameState(UiClipSnapshot a, UiClipSnapshot b) {
        return a != null && b != null && a.id() == b.id();
    }
}
