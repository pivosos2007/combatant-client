/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi;

import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;

/**
 * Named combined texture-view and sampler binding for a logical render command. This record borrows
 * both native handles without retaining them, checking closure, format, sample count or device
 * compatibility. Command construction checks only pipeline-metadata name membership when the pipeline
 * domain is known; backend pass binding compares view and sampler identity to skip redundant binds
 * and applies duplicate names in list order. The caller must keep both handles valid through the
 * submitted GPU work and must obey the backend's separate binding-layout rules.
 *
 * @param name sampler name declared by the pipeline metadata; null bindings are ignored by builders
 * @param view borrowed texture view to sample
 * @param sampler borrowed sampler state paired with {@code view}
 */
public record RhiSamplerBinding(String name, GpuTextureView view, GpuSampler sampler) {
}
