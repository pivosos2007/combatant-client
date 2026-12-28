/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.command.UiCommandStats;
import combatant.client.render.engine.command.UiCommandStats.GeometrySearchResult;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.ui.batch.UiBatchDescriptors;
import combatant.client.render.engine.renderer.ui.batch.UiRenderDescriptor;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.clip.UiScissorSnapshot;
import combatant.client.render.engine.ui.effect.UiEffectChain;
import combatant.client.render.engine.ui.material.UiMaterialLightingSpec;
import combatant.client.render.engine.ui.material.UiSurfaceMaterialSpec;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** Conservative raster coverage of one pooled geometry batch. Unknown coverage is an ordering barrier. */
final class UiBatchRasterBounds {
    private static final int MAX_LOOKBACK = 8;
    private boolean known;
    private float left, top, right, bottom;

    static boolean supports(UiRenderDescriptor type) {
        return type == UiBatchDescriptors.SHAPE || type == UiBatchDescriptors.PRIMITIVE
                || isReorderableMaterial(type);
    }

    static boolean isReorderableMaterial(UiRenderDescriptor type) {
        return type != null && type.usesMaterial() && !type.requiresMaterialScene();
    }

    static boolean valid(float left, float top, float right, float bottom) {
        return Float.isFinite(left) && Float.isFinite(top) && Float.isFinite(right) && Float.isFinite(bottom)
                && left < right && top < bottom;
    }

    void clear() {
        known = false;
    }

    void set(float left, float top, float right, float bottom) {
        known = valid(left, top, right, bottom);
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
    }

    void include(float left, float top, float right, float bottom) {
        if (!known) return;
        if (!valid(left, top, right, bottom)) {
            clear();
            return;
        }
        this.left = Math.min(this.left, left);
        this.top = Math.min(this.top, top);
        this.right = Math.max(this.right, right);
        this.bottom = Math.max(this.bottom, bottom);
    }

    boolean disjoint(float left, float top, float right, float bottom) {
        return known && valid(left, top, right, bottom)
                && (this.right < left || right < this.left || this.bottom < top || bottom < this.top);
    }

    /**
     * True only when the complete batch coverage is provably outside the active viewport
     * or effective rectangular scissor. Unknown or degenerate bounds stay conservative.
     */
    boolean outside(@Nullable UiClipDecision.View decision, @Nullable ViewportContext viewport) {
        return known && valid(left, top, right, bottom)
                && UiClipDecision.outsideViewportOrScissor(left, top, right, bottom, decision, viewport);
    }

    /**
     * Only the incoming primitive crosses earlier writes. Its full raster extent must be
     * disjoint from every skipped batch, including primitives appended to those batches later.
     * The matching batch itself need not be disjoint; its existing primitive order is preserved.
     */
    static DrawBatch find(List<Object> order, UiRenderDescriptor type,
                          float left, float top, float right, float bottom, UiCommandStats metrics) {
        if (!supports(type) || isReorderableMaterial(type) || !valid(left, top, right, bottom)) {
            return searchResult(metrics, 0, GeometrySearchResult.BARRIER, null);
        }
        int floor = Math.max(0, order.size() - MAX_LOOKBACK);
        int checks = 0;
        for (int i = order.size() - 1; i >= floor; i--) {
            checks++;
            if (!(order.get(i) instanceof DrawBatch batch) || !supports(batch.type)
                    || batch.effectChain.active() || !batch.rasterBounds.known || !batch.mesh.isBuilding()
                    || batch.scissorSnapshot.id() != 0L || batch.clipSnapshot.id() != 0L) {
                return searchResult(metrics, checks, GeometrySearchResult.BARRIER, null);
            }
            if (batch.type == type && !isReorderableMaterial(batch.type)) {
                return searchResult(metrics, checks, GeometrySearchResult.MERGED, batch);
            }
            if (!batch.rasterBounds.disjoint(left, top, right, bottom)) {
                return searchResult(metrics, checks, GeometrySearchResult.OVERLAP, null);
            }
        }
        return searchResult(metrics, checks, floor > 0 ? GeometrySearchResult.LOOKBACK : GeometrySearchResult.NO_MATCH, null);
    }

    static DrawBatch findMaterial(List<Object> order, UiRenderDescriptor type,
                                  UiSurfaceMaterialSpec.Mode mode,
                                  UiMaterialLightingSpec.Source source,
                                  UiScissorSnapshot scissor, UiClipSnapshot clip,
                                  UiEffectChain effects,
                                  float left, float top, float right, float bottom,
                                  @Nullable UiCommandStats metrics) {
        if (!isReorderableMaterial(type) || !valid(left, top, right, bottom)) {
            return searchResult(metrics, 0, GeometrySearchResult.BARRIER, null);
        }
        int floor = Math.max(0, order.size() - MAX_LOOKBACK);
        int checks = 0;
        for (int i = order.size() - 1; i >= floor; i--) {
            checks++;
            if (!(order.get(i) instanceof DrawBatch batch) || !supports(batch.type)
                    || batch.effectChain.active() || !batch.rasterBounds.known || !batch.mesh.isBuilding()
                    || batch.scissorSnapshot.id() != 0L || batch.clipSnapshot.id() != 0L) {
                return searchResult(metrics, checks, GeometrySearchResult.BARRIER, null);
            }
            if (batch.type == type && materialCompatible(batch, mode, source, scissor, clip, effects)) {
                return searchResult(metrics, checks, GeometrySearchResult.MERGED, batch);
            }
            if (!batch.rasterBounds.disjoint(left, top, right, bottom)) {
                return searchResult(metrics, checks, GeometrySearchResult.OVERLAP, null);
            }
        }
        return searchResult(metrics, checks, floor > 0 ? GeometrySearchResult.LOOKBACK : GeometrySearchResult.NO_MATCH, null);
    }

    static boolean materialCompatible(DrawBatch batch, UiSurfaceMaterialSpec.Mode mode,
                                      UiMaterialLightingSpec.Source source,
                                      UiScissorSnapshot scissor, UiClipSnapshot clip,
                                      UiEffectChain effects) {
        return batch.effectChain == effects
                && (!batch.type.usesMaterialTexture() || batch.materialMode == mode)
                && batch.materialLightingSource == source
                && scissor != null && clip != null
                && batch.scissorSnapshot.id() == scissor.id()
                && batch.clipSnapshot.id() == clip.id();
    }

    private static DrawBatch searchResult(UiCommandStats metrics, int checks, GeometrySearchResult result, DrawBatch batch) {
        if (metrics != null) metrics.recordGeometrySearch(checks, result);
        return batch;
    }
}
