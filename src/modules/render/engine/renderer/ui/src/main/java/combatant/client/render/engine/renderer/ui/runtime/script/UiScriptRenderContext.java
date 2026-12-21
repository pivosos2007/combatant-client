/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;

/**
 * Inputs for a single script invocation, not a handle to the native document or renderer.
 * The record retains the supplied props reference; producers crossing a worker or script boundary
 * must capture a detached snapshot before handing it to the encoder. Construction itself neither
 * snapshots props nor validates the numeric fields.
 *
 * @param frame frame identifier, carried as a signed 64-bit value in the request packet
 * @param time caller-provided animation time, encoded as binary64
 * @param delta caller-provided elapsed time, encoded as binary64
 * @param width available width in logical UI units, not framebuffer pixels
 * @param height available height in the same logical units as node dimensions and padding
 * @param props input properties; null is normalized to {@link UiProps#EMPTY}
 * @param surfaceMaterials detached owner metadata for the exact surface grant revision,
 *                         or null for a context without a surface grant
 */
public record UiScriptRenderContext(
        long frame,
        double time,
        double delta,
        float width,
        float height,
        UiProps props,
        java.util.Map<String, Object> surfaceMaterials
) {
    public UiScriptRenderContext(long frame, double time, double delta, float width, float height, UiProps props) {
        this(frame, time, delta, width, height, props, null);
    }

    public UiScriptRenderContext {
        props = props != null ? props : UiProps.EMPTY;
    }
}
