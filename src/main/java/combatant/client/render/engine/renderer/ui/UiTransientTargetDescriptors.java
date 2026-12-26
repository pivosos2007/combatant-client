/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.GpuFormat;
import combatant.client.render.engine.rhi.resource.TransientTargetDescriptor;

import java.util.Arrays;
import java.util.HashMap;

/**
 * Render-thread cache of immutable UI frame-target descriptors. Each thread retains the
 * descriptors of its current framebuffer extent so repeated groups and passes reuse the same
 * logical keys without allocating records or concatenating names.
 */
final class UiTransientTargetDescriptors {
    private static final ThreadLocal<DescriptorCache> CACHE = ThreadLocal.withInitial(DescriptorCache::new);
    private static final ThreadLocal<HashMap<String, NamedSlot>> NAMED =
            ThreadLocal.withInitial(HashMap::new);
    private static final ThreadLocal<MultiscaleCache> MULTISCALE =
            ThreadLocal.withInitial(MultiscaleCache::new);

    private UiTransientTargetDescriptors() {}

    private enum Kind {
        COVERAGE_A("ui-coverage-a", GpuFormat.RGBA8_UNORM, "UiCoverageMask"),
        COVERAGE_B("ui-coverage-b", GpuFormat.RGBA8_UNORM, "UiCoverageMask"),
        BLOOM_0("ui-bloom-0", GpuFormat.RGBA16_FLOAT, "UiBloomPass"),
        BLOOM_1("ui-bloom-1", GpuFormat.RGBA16_FLOAT, "UiBloomPass"),
        EMISSION_TRANSPORT("ui-emission-transport", GpuFormat.RGBA16_FLOAT, "UiEmissionTransport"),
        EMISSION_MERGE("ui-emission-merge", GpuFormat.RGBA16_FLOAT, "UiEmissionTransport"),
        SPATIAL_CLIP("ui-final-spatial-clip", GpuFormat.RGBA8_UNORM, "UiSpatialClip"),
        SPATIAL_LAYER_0("ui-spatial-layer-0", GpuFormat.RGBA8_UNORM, "UiSpatialLayers"),
        SPATIAL_LAYER_1("ui-spatial-layer-1", GpuFormat.RGBA8_UNORM, "UiSpatialLayers"),
        SPATIAL_LAYER_2("ui-spatial-layer-2", GpuFormat.RGBA8_UNORM, "UiSpatialLayers"),
        SPATIAL_EMISSION_0("ui-light-emission-0", GpuFormat.RGBA16_FLOAT, "UiSpatialLayers"),
        SPATIAL_EMISSION_1("ui-light-emission-1", GpuFormat.RGBA16_FLOAT, "UiSpatialLayers"),
        BACKDROP_0("ui-backdrop-field-0", GpuFormat.RGBA8_UNORM, "UiSpatialBackdropPass"),
        BACKDROP_1("ui-backdrop-field-1", GpuFormat.RGBA8_UNORM, "UiSpatialBackdropPass"),
        BACKDROP_2("ui-backdrop-field-2", GpuFormat.RGBA8_UNORM, "UiSpatialBackdropPass"),
        CONTENT_BLUR_COLOR_0("ui-content-blur-0", GpuFormat.RGBA8_UNORM, "UiContentBlurPass"),
        CONTENT_BLUR_COLOR_1("ui-content-blur-1", GpuFormat.RGBA8_UNORM, "UiContentBlurPass"),
        CONTENT_BLUR_COLOR_2("ui-content-blur-2", GpuFormat.RGBA8_UNORM, "UiContentBlurPass"),
        CONTENT_BLUR_COLOR_3("ui-content-blur-3", GpuFormat.RGBA8_UNORM, "UiContentBlurPass"),
        CONTENT_BLUR_COLOR_4("ui-content-blur-4", GpuFormat.RGBA8_UNORM, "UiContentBlurPass"),
        CONTENT_BLUR_EMISSION_0("ui-content-blur-emission-0", GpuFormat.RGBA16_FLOAT, "UiContentBlurPass"),
        CONTENT_BLUR_EMISSION_1("ui-content-blur-emission-1", GpuFormat.RGBA16_FLOAT, "UiContentBlurPass"),
        CONTENT_BLUR_EMISSION_2("ui-content-blur-emission-2", GpuFormat.RGBA16_FLOAT, "UiContentBlurPass"),
        CONTENT_BLUR_EMISSION_3("ui-content-blur-emission-3", GpuFormat.RGBA16_FLOAT, "UiContentBlurPass"),
        CONTENT_BLUR_EMISSION_4("ui-content-blur-emission-4", GpuFormat.RGBA16_FLOAT, "UiContentBlurPass"),
        ATTACHMENT_MATERIAL_OUTPUT("combatant-ui-material-output", GpuFormat.RGBA8_UNORM, "UI.materialOutput"),
        ATTACHMENT_EFFECTS("combatant-ui-effects", GpuFormat.RGBA8_UNORM, "UI.effects"),
        ATTACHMENT_CAPTURED_SCENE("combatant-ui-glass-source", GpuFormat.RGBA8_UNORM, "UI.glassSource"),
        ATTACHMENT_CURRENT_TARGET_SNAPSHOT("combatant-ui-current-target-snapshot", GpuFormat.RGBA8_UNORM,
                "UI.currentTargetSnapshot"),
        ATTACHMENT_UI_UNDERLAY("combatant-ui-underlay", GpuFormat.RGBA8_UNORM, "UI.uiUnderlay"),
        ATTACHMENT_GLASS_OVERLAY("combatant-ui-glass-overlay", GpuFormat.RGBA8_UNORM, "UI.glassOverlay"),
        ATTACHMENT_AUXILIARY_TARGET_SNAPSHOT("combatant-ui-auxiliary-target-snapshot", GpuFormat.RGBA8_UNORM,
                "UI.auxiliaryTargetSnapshot"),
        ATTACHMENT_COMPOSITE_SOURCE("combatant-ui-composite-source", GpuFormat.RGBA8_UNORM, "UI.compositeSource"),
        ISOLATED_SOURCE_1("combatant-ui-composite-source-1", GpuFormat.RGBA8_UNORM, "UI.compositeSource"),
        ISOLATED_SOURCE_2("combatant-ui-composite-source-2", GpuFormat.RGBA8_UNORM, "UI.compositeSource"),
        ISOLATED_SOURCE_3("combatant-ui-composite-source-3", GpuFormat.RGBA8_UNORM, "UI.compositeSource"),
        ISOLATED_SOURCE_4("combatant-ui-composite-source-4", GpuFormat.RGBA8_UNORM, "UI.compositeSource"),
        ISOLATED_EMISSION_0("ui-isolated-emission-0", GpuFormat.RGBA16_FLOAT, "UiIsolatedSourceStack"),
        ISOLATED_EMISSION_1("ui-isolated-emission-1", GpuFormat.RGBA16_FLOAT, "UiIsolatedSourceStack"),
        ISOLATED_EMISSION_2("ui-isolated-emission-2", GpuFormat.RGBA16_FLOAT, "UiIsolatedSourceStack"),
        ISOLATED_EMISSION_3("ui-isolated-emission-3", GpuFormat.RGBA16_FLOAT, "UiIsolatedSourceStack"),
        ISOLATED_EMISSION_4("ui-isolated-emission-4", GpuFormat.RGBA16_FLOAT, "UiIsolatedSourceStack");

        final String logicalName;
        final GpuFormat format;
        final String owner;

        Kind(String logicalName, GpuFormat format, String owner) {
            this.logicalName = logicalName;
            this.format = format;
            this.owner = owner;
        }
    }

    private static final Kind[] SPATIAL_LAYERS = {
            Kind.SPATIAL_LAYER_0, Kind.SPATIAL_LAYER_1, Kind.SPATIAL_LAYER_2
    };
    private static final Kind[] SPATIAL_EMISSION = {
            Kind.SPATIAL_EMISSION_0, Kind.SPATIAL_EMISSION_1
    };
    private static final Kind[] BACKDROPS = {
            Kind.BACKDROP_0, Kind.BACKDROP_1, Kind.BACKDROP_2
    };
    private static final Kind[] CONTENT_BLUR_COLOR = {
            Kind.CONTENT_BLUR_COLOR_0, Kind.CONTENT_BLUR_COLOR_1, Kind.CONTENT_BLUR_COLOR_2,
            Kind.CONTENT_BLUR_COLOR_3, Kind.CONTENT_BLUR_COLOR_4
    };
    private static final Kind[] CONTENT_BLUR_EMISSION = {
            Kind.CONTENT_BLUR_EMISSION_0, Kind.CONTENT_BLUR_EMISSION_1, Kind.CONTENT_BLUR_EMISSION_2,
            Kind.CONTENT_BLUR_EMISSION_3, Kind.CONTENT_BLUR_EMISSION_4
    };
    private static final Kind[] ATTACHMENTS = {
            Kind.ATTACHMENT_MATERIAL_OUTPUT, Kind.ATTACHMENT_EFFECTS, Kind.ATTACHMENT_CAPTURED_SCENE,
            Kind.ATTACHMENT_CURRENT_TARGET_SNAPSHOT, Kind.ATTACHMENT_UI_UNDERLAY, Kind.ATTACHMENT_GLASS_OVERLAY,
            Kind.ATTACHMENT_AUXILIARY_TARGET_SNAPSHOT, Kind.ATTACHMENT_COMPOSITE_SOURCE
    };
    private static final Kind[] ISOLATED_SOURCES = {
            Kind.ATTACHMENT_COMPOSITE_SOURCE, Kind.ISOLATED_SOURCE_1, Kind.ISOLATED_SOURCE_2,
            Kind.ISOLATED_SOURCE_3, Kind.ISOLATED_SOURCE_4
    };
    private static final Kind[] ISOLATED_EMISSIONS = {
            Kind.ISOLATED_EMISSION_0, Kind.ISOLATED_EMISSION_1, Kind.ISOLATED_EMISSION_2,
            Kind.ISOLATED_EMISSION_3, Kind.ISOLATED_EMISSION_4
    };

    static TransientTargetDescriptor coverage(int width, int height, boolean second) {
        return get(second ? Kind.COVERAGE_B : Kind.COVERAGE_A, width, height);
    }

    static TransientTargetDescriptor bloom(int width, int height, int slot) {
        return get(switch (slot) {
            case 0 -> Kind.BLOOM_0;
            case 1 -> Kind.BLOOM_1;
            default -> throw new IllegalArgumentException("Invalid bloom scratch slot");
        }, width, height);
    }

    static TransientTargetDescriptor emission(int width, int height, boolean merge) {
        return get(merge ? Kind.EMISSION_MERGE : Kind.EMISSION_TRANSPORT, width, height);
    }

    static TransientTargetDescriptor spatialClip(int width, int height) {
        return get(Kind.SPATIAL_CLIP, width, height);
    }

    static TransientTargetDescriptor spatialLayer(int width, int height, int slot) {
        if (slot < 0 || slot >= SPATIAL_LAYERS.length) {
            throw new IllegalArgumentException("Invalid spatial scratch slot");
        }
        return get(SPATIAL_LAYERS[slot], width, height);
    }

    static TransientTargetDescriptor spatialEmission(int width, int height, int slot) {
        if (slot < 0 || slot >= SPATIAL_EMISSION.length) {
            throw new IllegalArgumentException("Invalid emission scratch slot");
        }
        return get(SPATIAL_EMISSION[slot], width, height);
    }

    static TransientTargetDescriptor backdrop(int width, int height, int slot) {
        if (slot >= 0 && slot < BACKDROPS.length) return get(BACKDROPS[slot], width, height);
        return new TransientTargetDescriptor("ui-backdrop-field-" + slot, width, height, false,
                GpuFormat.RGBA8_UNORM, TransientTargetDescriptor.Lifetime.FRAME, "UiSpatialBackdropPass");
    }

    static TransientTargetDescriptor contentBlur(int width, int height, int slot, boolean emission) {
        if (slot < 0 || slot >= 5) throw new IllegalArgumentException("Invalid content blur slot");
        return get((emission ? CONTENT_BLUR_EMISSION : CONTENT_BLUR_COLOR)[slot], width, height);
    }

    static TransientTargetDescriptor attachment(UiEffectTargets.Attachment attachment, int width, int height) {
        return get(ATTACHMENTS[attachment.ordinal()], width, height);
    }

    static TransientTargetDescriptor isolatedSource(int depth, int width, int height) {
        if (depth >= 0 && depth < ISOLATED_SOURCES.length) {
            return get(ISOLATED_SOURCES[depth], width, height);
        }
        return TransientTargetDescriptor.frame("combatant-ui-composite-source-" + depth, width, height,
                false, "UI.compositeSource");
    }

    static TransientTargetDescriptor isolatedEmission(int depth, int width, int height) {
        if (depth >= 0 && depth < ISOLATED_EMISSIONS.length) {
            return get(ISOLATED_EMISSIONS[depth], width, height);
        }
        return new TransientTargetDescriptor("ui-isolated-emission-" + depth, width, height, false,
                GpuFormat.RGBA16_FLOAT, TransientTargetDescriptor.Lifetime.FRAME, "UiIsolatedSourceStack");
    }

    static TransientTargetDescriptor namedFrame(String logicalName, String owner, int width, int height) {
        int normalizedWidth = Math.max(1, width);
        int normalizedHeight = Math.max(1, height);
        HashMap<String, NamedSlot> slots = NAMED.get();
        NamedSlot slot = slots.get(logicalName);
        if (slot == null) {
            slot = new NamedSlot(owner);
            slots.put(logicalName, slot);
        }
        if (slot.descriptor != null && slot.owner.equals(owner)
                && slot.width == normalizedWidth && slot.height == normalizedHeight) {
            return slot.descriptor;
        }
        slot.owner = owner;
        slot.width = normalizedWidth;
        slot.height = normalizedHeight;
        slot.descriptor = TransientTargetDescriptor.frame(logicalName, normalizedWidth, normalizedHeight,
                false, owner);
        return slot.descriptor;
    }

    static TransientTargetDescriptor multiscale(int width, int height, GpuFormat format, boolean filtered) {
        MultiscaleCache cache = MULTISCALE.get();
        for (int index = 0; index < MultiscaleCache.CAPACITY; index++) {
            if (cache.descriptors[index] != null && cache.formats[index] == format
                    && cache.widths[index] == width && cache.heights[index] == height
                    && cache.filtered[index] == filtered) {
                return cache.descriptors[index];
            }
        }
        TransientTargetDescriptor descriptor = new TransientTargetDescriptor(
                "ui-filter-" + format + "-" + width + "x" + height + (filtered ? "-filtered" : "-reduced"),
                width, height, false, format, TransientTargetDescriptor.Lifetime.FRAME, "UiMultiscaleFilter");
        int slot = cache.next;
        cache.next = (slot + 1) % MultiscaleCache.CAPACITY;
        cache.formats[slot] = format;
        cache.widths[slot] = width;
        cache.heights[slot] = height;
        cache.filtered[slot] = filtered;
        cache.descriptors[slot] = descriptor;
        return descriptor;
    }

    private static TransientTargetDescriptor get(Kind kind, int width, int height) {
        int normalizedWidth = Math.max(1, width);
        int normalizedHeight = Math.max(1, height);
        DescriptorCache cache = CACHE.get();
        if (cache.width != normalizedWidth || cache.height != normalizedHeight) {
            cache.width = normalizedWidth;
            cache.height = normalizedHeight;
            Arrays.fill(cache.descriptors, null);
        }
        TransientTargetDescriptor descriptor = cache.descriptors[kind.ordinal()];
        if (descriptor == null) {
            descriptor = new TransientTargetDescriptor(kind.logicalName, normalizedWidth, normalizedHeight,
                    false, kind.format, TransientTargetDescriptor.Lifetime.FRAME, kind.owner);
            cache.descriptors[kind.ordinal()] = descriptor;
        }
        return descriptor;
    }

    private static final class DescriptorCache {
        int width = -1;
        int height = -1;
        final TransientTargetDescriptor[] descriptors = new TransientTargetDescriptor[Kind.values().length];
    }

    private static final class NamedSlot {
        String owner;
        int width;
        int height;
        TransientTargetDescriptor descriptor;

        NamedSlot(String owner) {
            this.owner = owner;
        }
    }

    private static final class MultiscaleCache {
        static final int CAPACITY = 32;
        final GpuFormat[] formats = new GpuFormat[CAPACITY];
        final int[] widths = new int[CAPACITY];
        final int[] heights = new int[CAPACITY];
        final boolean[] filtered = new boolean[CAPACITY];
        final TransientTargetDescriptor[] descriptors = new TransientTargetDescriptor[CAPACITY];
        int next;
    }
}
