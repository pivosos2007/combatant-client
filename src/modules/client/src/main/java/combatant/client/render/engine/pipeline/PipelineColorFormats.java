/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.pipeline;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.GpuFormat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Declared target formats no longer live in RenderPipeline; retain the authoring hint for HDR lowering. */
public final class PipelineColorFormats {
    private static final Map<RenderPipeline, List<GpuFormat>> DECLARED =
            Collections.synchronizedMap(new WeakHashMap<>());

    private PipelineColorFormats() {}

    public static void register(RenderPipeline pipeline, List<GpuFormat> formats) {
        if (pipeline == null || formats == null) return;
        DECLARED.put(pipeline, Collections.unmodifiableList(new ArrayList<>(formats)));
    }

    public static List<GpuFormat> declared(RenderPipeline pipeline) {
        if (pipeline == null) return List.of();
        List<GpuFormat> formats = DECLARED.get(pipeline);
        return formats != null ? formats : List.of();
    }

    public static GpuFormat first(RenderPipeline pipeline) {
        if (pipeline == null) return GpuFormat.RGBA8_UNORM;
        List<GpuFormat> formats = DECLARED.get(pipeline);
        GpuFormat declared = formats == null || formats.isEmpty() ? null : formats.getFirst();
        return declared != null ? declared : GpuFormat.RGBA8_UNORM;
    }
}
