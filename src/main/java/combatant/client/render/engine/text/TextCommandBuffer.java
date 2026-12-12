/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.text;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import combatant.client.render.engine.renderer.ui.TextBatch;
import combatant.client.render.engine.renderer.ui.blend.UiBackdropBlendSpec;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.clip.UiScissorSnapshot;
import combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest;
import combatant.client.render.engine.text.backend.TextPlacementMode;
import combatant.client.render.engine.ui.effect.UiEffectChain;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.uniform.MeshBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.List;

/**
 * Owns resolved glyph geometry for one ordered UI recording queue.
 * The queue owns painter order; this buffer owns its text batch storage until replay or discard.
 */
public final class TextCommandBuffer {
    private final ObjectArrayList<TextBatch> pool = new ObjectArrayList<>(32);
    private int cursor;

    public int prewarm(int count, RenderPipeline pipeline) {
        int warmed = 0;
        while (pool.size() < count) {
            TextBatch batch = new TextBatch();
            batch.mesh = new MeshBuilder(pipeline);
            batch.mesh.reserve(512, 768);
            pool.add(batch);
            warmed++;
        }
        return warmed;
    }

    /**
     * Copies the already shaped vertices/indices before the producer can reuse its mesh.
     * Adjacent compatible glyph runs may share storage, never across a different ordered entry.
     */
    public void append(List<Object> order, String label, GlyphFont font, MeshBuilder source,
                       RenderPipeline pipeline, TextPlacementMode placement,
                       UiRect bounds, UiBackdropBlendSpec blend, UiBackdropRequest backdrop,
                       UiScissorSnapshot scissor, UiClipSnapshot clip, UiEffectChain effects) {
        TextBatch batch = adjacent(order, font, pipeline, placement, bounds, blend, backdrop, scissor, clip, effects);
        boolean fresh = batch == null;
        if (fresh) {
            batch = obtain();
            if (bounds == null) {
                batch.begin(label, font, pipeline, placement, scissor, clip);
            } else {
                batch.beginLiquidGlass(label, font, pipeline, placement, bounds, blend, backdrop, scissor, clip);
            }
        }
        batch.append(source);
        batch.effectChain = effects;
        if (fresh) {
            order.add(batch);
        } else if (bounds != null) {
            batch.expandGlassBounds(bounds);
        }
    }

    static TextBatch adjacent(List<Object> order, GlyphFont font, RenderPipeline pipeline,
                              TextPlacementMode placement, UiRect bounds,
                              UiBackdropBlendSpec blend, UiBackdropRequest backdrop,
                              UiScissorSnapshot scissor, UiClipSnapshot clip, UiEffectChain effects) {
        if (order.isEmpty() || !(order.get(order.size() - 1) instanceof TextBatch last)) return null;
        if (last.effectChain != effects) return null;
        boolean compatible = bounds == null
                ? last.canMerge(font, pipeline, placement, scissor, clip)
                : last.canMergeLiquidGlass(font, pipeline, placement, blend, backdrop, scissor, clip);
        return compatible ? last : null;
    }

    private TextBatch obtain() {
        if (cursor == pool.size()) pool.add(new TextBatch());
        return pool.get(cursor++);
    }

    public int capacity() {
        return pool.size();
    }

    /** Called only when the owning ordered queue has been consumed or discarded. */
    public void reset() {
        for (int i = 0; i < cursor; i++) pool.get(i).releaseSubmission();
        cursor = 0;
    }

    public void close() {
        reset();
        for (int i = 0; i < pool.size(); i++) pool.get(i).closeRetainedMeshes();
        pool.clear();
    }
}
