/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.light;

import java.util.Objects;

/**
 * Change detector for the extracted lightmap inputs. A tick may be skipped only when every
 * lightmap input matches the previous admitted sample and no time-varying effect (darkness,
 * night-vision fade, end flash or a Combatant override) requires a fresh update.
 * Idea adapted from BadOptimizations' lightmap extractor cache (ISC).
 */
public final class LightmapUpdateGate {
    public record Sample(
            Object level,
            Object player,
            Object dimension,
            boolean forcedRefresh,
            float blockTintR, float blockTintG, float blockTintB,
            float skyFactor,
            float skyColorR, float skyColorG, float skyColorB,
            float ambientR, float ambientG, float ambientB,
            float nightVisionR, float nightVisionG, float nightVisionB,
            float gamma,
            float darknessEffectScale,
            float bossOverlayWorldDarkening,
            float waterVision,
            boolean nightVision,
            boolean conduit,
            boolean lightningHidden
    ) {
        public Sample {
            Objects.requireNonNull(level, "level");
            Objects.requireNonNull(player, "player");
            Objects.requireNonNull(dimension, "dimension");
        }
    }

    private Sample last;

    public boolean shouldUpdate(Sample sample) {
        Objects.requireNonNull(sample, "sample");
        if (last == null) {
            last = sample;
            return true;
        }
        if (sample.forcedRefresh()) {
            last = sample;
            return true;
        }
        if (last.forcedRefresh() || !sameInputs(last, sample)) {
            last = sample;
            return true;
        }
        return false;
    }

    public void reset() {
        last = null;
    }

    private static boolean sameInputs(Sample first, Sample second) {
        return first.level() == second.level()
                && first.player() == second.player()
                && first.dimension() == second.dimension()
                && first.nightVision() == second.nightVision()
                && first.conduit() == second.conduit()
                && first.lightningHidden() == second.lightningHidden()
                && sameFloat(first.blockTintR(), second.blockTintR())
                && sameFloat(first.blockTintG(), second.blockTintG())
                && sameFloat(first.blockTintB(), second.blockTintB())
                && sameFloat(first.skyFactor(), second.skyFactor())
                && sameFloat(first.skyColorR(), second.skyColorR())
                && sameFloat(first.skyColorG(), second.skyColorG())
                && sameFloat(first.skyColorB(), second.skyColorB())
                && sameFloat(first.ambientR(), second.ambientR())
                && sameFloat(first.ambientG(), second.ambientG())
                && sameFloat(first.ambientB(), second.ambientB())
                && sameFloat(first.nightVisionR(), second.nightVisionR())
                && sameFloat(first.nightVisionG(), second.nightVisionG())
                && sameFloat(first.nightVisionB(), second.nightVisionB())
                && sameFloat(first.gamma(), second.gamma())
                && sameFloat(first.darknessEffectScale(), second.darknessEffectScale())
                && sameFloat(first.bossOverlayWorldDarkening(), second.bossOverlayWorldDarkening())
                && sameFloat(first.waterVision(), second.waterVision());
    }

    private static boolean sameFloat(float a, float b) {
        return Float.compare(a, b) == 0;
    }
}
