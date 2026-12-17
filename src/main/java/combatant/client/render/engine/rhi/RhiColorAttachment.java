/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import org.jetbrains.annotations.Nullable;

import java.util.OptionalInt;

/**
 * One logical color slot in an ordinary graphics render pass. An absent view preserves a slot
 * position without selecting an attachment. The descriptor borrows the view and neither performs
 * a clear nor validates its lifetime, format, dimensions, or sample count.
 *
 * @param view borrowed color view, or null for an unused slot
 * @param clearColor packed ARGB clear value; an empty or null optional requests load for a used slot
 */
public record RhiColorAttachment(@Nullable GpuTextureView view, OptionalInt clearColor) {
    /**
     * @throws IllegalArgumentException if a clear is requested for an unused slot
     */
    public RhiColorAttachment {
        clearColor = clearColor == null ? OptionalInt.empty() : clearColor;
        if (view == null && clearColor.isPresent()) {
            throw new IllegalArgumentException("Unused color attachment cannot be cleared");
        }
    }

    /**
     * @param view non-null borrowed view whose existing contents are to be loaded
     * @return the load-only attachment declaration
     * @throws IllegalArgumentException if the view is null
     */
    public static RhiColorAttachment load(GpuTextureView view) {
        if (view == null) throw new IllegalArgumentException("view");
        return new RhiColorAttachment(view, OptionalInt.empty());
    }

    /**
     * @param view non-null borrowed view
     * @param argb packed ARGB clear value
     * @return the attachment declaration with a clear request
     * @throws IllegalArgumentException if the view is null
     */
    public static RhiColorAttachment clear(GpuTextureView view, int argb) {
        if (view == null) throw new IllegalArgumentException("view");
        return new RhiColorAttachment(view, OptionalInt.of(argb));
    }

    /** @return an unbound slot without a clear request */
    public static RhiColorAttachment unused() {
        return new RhiColorAttachment(null, OptionalInt.empty());
    }

    /** @return whether the slot has no view, irrespective of GPU state */
    public boolean isUnused() {
        return view == null;
    }
}
