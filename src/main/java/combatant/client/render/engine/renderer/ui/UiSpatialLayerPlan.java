/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.ui.effect.UiCoverageFilter;
import combatant.client.render.engine.ui.effect.UiSpatialEffect;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/** Reusable resolved spatial-layer storage; only valid until the owning render scope clears it. */
final class UiSpatialLayerPlan {
    private UiSpatialEffect[] effects = new UiSpatialEffect[0];
    private float[] support = new float[0];
    private float[] offsetX = new float[0];
    private float[] offsetY = new float[0];
    private int size;

    UiSpatialLayerPlan() {}

    int size() {
        return size;
    }

    boolean isEmpty() {
        return size == 0;
    }

    UiSpatialEffect effect(int index) {
        return effects[index];
    }

    float radiusX(int index) { return support[index * 4]; }
    float radiusY(int index) { return support[index * 4 + 1]; }
    float spreadX(int index) { return support[index * 4 + 2]; }
    float spreadY(int index) { return support[index * 4 + 3]; }
    float offsetX(int index) { return offsetX[index]; }
    float offsetY(int index) { return offsetY[index]; }

    boolean supportIdentity(int index) {
        int base = index * 4;
        return support[base] == 0f && support[base + 1] == 0f
                && support[base + 2] == 0f && support[base + 3] == 0f;
    }

    void clear() {
        if (size > 0) Arrays.fill(effects, 0, size, null);
        size = 0;
    }

    void resolve(int width, int height, ViewportContext viewport, List<UiSpatialEffect> layers) {
        clear();
        int count = layers.size();
        ensureCapacity(count);
        float logicalWidth = viewport.width();
        float logicalHeight = viewport.height();
        int resolved = 0;
        try {
            size = count;
            for (int index = 0; index < count; index++) {
                UiSpatialEffect effect = Objects.requireNonNull(layers.get(index), "layer");
                if (!effect.active()) continue;
                float spread = effect.placement() == UiSpatialEffect.Placement.INNER
                        ? -effect.filter().spread() : effect.filter().spread();
                UiCoverageFilter.resolveSupport(effect.filter().radius(), spread,
                        width, height, logicalWidth, logicalHeight, support, resolved * 4);
                offsetX[resolved] = UiSpatialEffect.resolvePixelOffset(
                        effect.offsetX(), width, logicalWidth);
                offsetY[resolved] = -UiSpatialEffect.resolvePixelOffset(
                        effect.offsetY(), height, logicalHeight);
                effects[resolved] = effect;
                resolved++;
            }
            size = resolved;
        } catch (RuntimeException | Error failure) {
            Arrays.fill(effects, 0, resolved, null);
            size = 0;
            throw failure;
        }
    }

    void loadResolved(List<UiSpatialEffect.Resolved> layers) {
        clear();
        int count = layers.size();
        ensureCapacity(count);
        int loaded = 0;
        try {
            size = count;
            for (int index = 0; index < count; index++) {
                UiSpatialEffect.Resolved layer = layers.get(index);
                UiCoverageFilter.PixelSupport pixelSupport = layer.support();
                int base = index * 4;
                support[base] = pixelSupport.radiusX();
                support[base + 1] = pixelSupport.radiusY();
                support[base + 2] = pixelSupport.spreadX();
                support[base + 3] = pixelSupport.spreadY();
                offsetX[index] = layer.offsetX();
                offsetY[index] = layer.offsetY();
                effects[index] = layer.effect();
                loaded = index + 1;
            }
        } catch (RuntimeException | Error failure) {
            Arrays.fill(effects, 0, loaded, null);
            size = 0;
            throw failure;
        }
    }

    boolean matches(List<UiSpatialEffect.Resolved> layers) {
        if (layers.size() != size) return false;
        for (int index = 0; index < size; index++) {
            UiSpatialEffect.Resolved layer = layers.get(index);
            UiCoverageFilter.PixelSupport resolved = layer.support();
            if (!layer.effect().equals(effects[index])
                    || Float.compare(layer.offsetX(), offsetX[index]) != 0
                    || Float.compare(layer.offsetY(), offsetY[index]) != 0
                    || Float.compare(resolved.radiusX(), radiusX(index)) != 0
                    || Float.compare(resolved.radiusY(), radiusY(index)) != 0
                    || Float.compare(resolved.spreadX(), spreadX(index)) != 0
                    || Float.compare(resolved.spreadY(), spreadY(index)) != 0) return false;
        }
        return true;
    }

    boolean matchesResolution(int width, int height, ViewportContext viewport) {
        float logicalWidth = viewport.width();
        float logicalHeight = viewport.height();
        for (int index = 0; index < size; index++) {
            UiSpatialEffect effect = effects[index];
            float spread = effect.placement() == UiSpatialEffect.Placement.INNER
                    ? -effect.filter().spread() : effect.filter().spread();
            UiCoverageFilter.PixelSupport resolved = UiCoverageFilter.resolveSupport(
                    effect.filter().radius(), spread, width, height, logicalWidth, logicalHeight);
            float expectedX = UiSpatialEffect.resolvePixelOffset(effect.offsetX(), width, logicalWidth);
            float expectedY = -UiSpatialEffect.resolvePixelOffset(effect.offsetY(), height, logicalHeight);
            if (Float.compare(resolved.radiusX(), radiusX(index)) != 0
                    || Float.compare(resolved.radiusY(), radiusY(index)) != 0
                    || Float.compare(resolved.spreadX(), spreadX(index)) != 0
                    || Float.compare(resolved.spreadY(), spreadY(index)) != 0
                    || Float.compare(expectedX, offsetX[index]) != 0
                    || Float.compare(expectedY, offsetY[index]) != 0) return false;
        }
        return true;
    }

    private void ensureCapacity(int count) {
        if (effects.length >= count) return;
        int capacity = Math.max(count, Math.max(4, effects.length * 2));
        effects = new UiSpatialEffect[capacity];
        support = new float[capacity * 4];
        offsetX = new float[capacity];
        offsetY = new float[capacity];
    }
}
