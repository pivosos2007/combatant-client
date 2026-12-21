/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.blit;

/**
 * Classifies a texture-copy request before backend-specific validation.
 * Selection of a path does not guarantee that the active blitter can execute it.
 */
public enum RhiCopyPath {
    /** No transfer is requested by the planner; includes missing or aliased views. */
    NO_OP,
    /** Exact copy through the active device's command encoder. */
    BACKEND_COPY,
    /** Raw OpenGL image copy, subject to backend and capability checks. */
    GL_COPY_IMAGE,
    /** Scaling or filtering requires a framebuffer blit. */
    FRAMEBUFFER_BLIT,
    /** Multisample source to single-sample destination requires a resolve. */
    FRAMEBUFFER_RESOLVE,
    /** Format, material or sample-count conversion outside the exact-copy path. */
    SHADER_CONVERSION
}
