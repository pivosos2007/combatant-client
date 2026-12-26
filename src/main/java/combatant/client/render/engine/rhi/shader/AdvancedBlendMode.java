/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

/**
 * Source and destination blend-factor policy for native graphics pipelines. The color
 * factors apply to RGB; alpha uses its own factors. With additive blend equations,
 * each output is the sum of the weighted source and destination components.
 * Vulkan sets the additive equations for every color attachment; the current OpenGL
 * raster-state setup selects factors and changes the blend enable for draw buffer zero
 * but does not independently select a blend equation. This declaration alone does not
 * guarantee identical results for inherited GL state or multiple render targets.
 * Format conversion and clamping are determined by the actual attachment and backend.
 */
public enum AdvancedBlendMode {
    /** Disables blending; writes replace the destination where the draw writes color. */
    OPAQUE,
    /** Straight-alpha RGB: SRC_ALPHA, ONE_MINUS_SRC_ALPHA; alpha: ONE, ONE_MINUS_SRC_ALPHA. */
    ALPHA,
    /** Premultiplied RGB and alpha: ONE, ONE_MINUS_SRC_ALPHA. The shader supplies premultiplied RGB. */
    PREMULTIPLIED_ALPHA,
    /** Unweighted addition of RGB and alpha: ONE, ONE. */
    ADDITIVE,
    /** Source-alpha weighted RGB and alpha: SRC_ALPHA, ONE. The source alpha is therefore squared when added. */
    ALPHA_ADDITIVE
}
