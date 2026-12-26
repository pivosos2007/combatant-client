/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.scissor;

import com.mojang.renderpearl.api.commands.RenderPass;
import org.jetbrains.annotations.Nullable;

/**
 * Resolves and applies one command's optional scissor against its color target extent.
 * The plan uses narrow inputs instead of a concrete draw command so GL and Vulkan share the
 * intersection and bottom-left coordinate conversion. Restoring uses the global scissor state
 * and falls back to disabling scissor when no clip is active. No GPU state is validated.
 */
public record RhiScissorPlan(@Nullable NativeDrawScissor requested, int targetWidth, int targetHeight) {
    /**
     * Resolves the effective command clip without allocating a {@link RhiScissorPlan}.
     * Returns {@code null} when {@code requested} is null.
     */
    public static @Nullable NativeDrawScissor effective(@Nullable NativeDrawScissor requested,
                                                        int targetWidth,
                                                        int targetHeight) {
        return requested == null ? null : requested.intersectTarget(targetWidth, targetHeight);
    }

    /** Enables the resolved scissor on the pass using the target's bottom-left origin. */
    public static void apply(RenderPass pass, NativeDrawScissor clip, int targetHeight) {
        pass.enableScissor(clip.x(), clip.glY(targetHeight), clip.width(), clip.height());
    }

    /** Restores the enclosing global scissor or disables scissor for this render area. */
    public static void restore(RenderPass pass, int targetWidth, int targetHeight) {
        if (!GlobalScissorState.applyTo(pass, new RenderPass.RenderArea(0, 0, targetWidth, targetHeight))) {
            pass.disableScissor();
        }
    }

    /**
     * Resolves the effective command clip, or null when the command has no scissor request.
     * An empty intersection is returned as an empty scissor and must not issue a draw.
     */
    public @Nullable NativeDrawScissor effective() {
        return effective(requested, targetWidth, targetHeight);
    }

    /** Enables the resolved scissor on the pass using the target's bottom-left origin. */
    public void apply(RenderPass pass, NativeDrawScissor clip) {
        apply(pass, clip, targetHeight);
    }

    /** Restores the enclosing global scissor or disables scissor for this render area. */
    public void restore(RenderPass pass) {
        restore(pass, targetWidth, targetHeight);
    }
}
