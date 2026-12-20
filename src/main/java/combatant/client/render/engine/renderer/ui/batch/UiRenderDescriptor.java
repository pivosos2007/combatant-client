/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.batch;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import java.util.Objects;

public final class UiRenderDescriptor {
    public static final int BLUR = 1;
    public static final int GLASS = 2;
    public static final int MSDF = 4;
    public static final int MATERIAL = 8;
    public static final int CLIMATE = 16;
    public static final int SCENE = 32;
    public static final int MATERIAL_TEXTURE = 64;

    private final String name;
    public final RenderPipeline pipeline;
    public final RenderPipeline analyticClipPipeline;
    public final boolean needsUiBatch;
    public final boolean usesSampler;
    private final int requirements;

    public UiRenderDescriptor(String name, RenderPipeline pipeline, RenderPipeline analyticClipPipeline,
                              boolean needsUiBatch, boolean usesSampler, int requirements) {
        this.name = Objects.requireNonNull(name, "name");
        this.pipeline = Objects.requireNonNull(pipeline, "pipeline");
        this.analyticClipPipeline = analyticClipPipeline;
        this.needsUiBatch = needsUiBatch;
        this.usesSampler = usesSampler;
        this.requirements = requirements;
    }

    public RenderPipeline pipelineFor(UiClipSnapshot clip) {
        return clip != null && clip.usesAnalyticPipeline() && analyticClipPipeline != null
                ? analyticClipPipeline : pipeline;
    }

    public RenderPipeline pipelineFor(boolean analyticClip) {
        return analyticClip && analyticClipPipeline != null ? analyticClipPipeline : pipeline;
    }

    public boolean supportsAnalyticClip() { return analyticClipPipeline != null; }
    public boolean requiresMaterialScene() { return (requirements & SCENE) != 0; }
    public boolean usesMaterialTexture() { return (requirements & MATERIAL_TEXTURE) != 0; }
    public boolean usesPreparedGlass() { return (requirements & GLASS) != 0; }
    public boolean usesBlur() { return (requirements & BLUR) != 0; }
    public boolean usesMsdf() { return (requirements & MSDF) != 0; }
    public boolean usesMaterial() { return (requirements & MATERIAL) != 0; }
    public boolean usesClimate() { return (requirements & CLIMATE) != 0; }
    @Override public String toString() { return name; }
}
