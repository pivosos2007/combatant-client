/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.effect;

/**
 * Bloom of a complete isolated group. Extracts linear RGB energy from source color and
 * independent glow, filters it, then adds the result to the original emission channel.
 *
 * @param threshold linear Rec.709 luminance threshold, in [0, 257]
 * @param knee absolute soft transition half-width, in [0, threshold]
 * @param radius Gaussian support in logical UI units; zero disables bloom
 * @param intensity multiplier of extracted energy, in [0, 16]; zero disables bloom
 */
public record UiBloom(float threshold, float knee, float radius, float intensity) {
    public UiBloom {
        if (!Float.isFinite(threshold) || threshold < 0f || threshold > 257f
                || !Float.isFinite(knee) || knee < 0f || knee > threshold
                || !Float.isFinite(radius) || radius < 0f
                || !Float.isFinite(intensity) || intensity < 0f || intensity > 16f)
            throw new IllegalArgumentException("Invalid bloom parameters");
    }

    /** @return whether the effect needs a bright-pass and spatial filtering */
    public boolean active() { return radius > 0f && intensity > 0f; }

    /** Uses the shared physical Gaussian support contract, without morphology. */
    public UiCoverageFilter.PixelSupport resolve(int width, int height, float logicalWidth, float logicalHeight) {
        return new UiCoverageFilter(radius, 0f).resolve(width, height, logicalWidth, logicalHeight);
    }
}
