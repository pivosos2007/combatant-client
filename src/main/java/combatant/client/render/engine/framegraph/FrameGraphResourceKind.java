/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.framegraph;

/**
 * Logical allocation category. Owned keys require a matching descriptor kind;
 * EXTERNAL intentionally does not encode the underlying native resource type.
 */
public enum FrameGraphResourceKind {
    TEXTURE,
    VOLUME,
    BUFFER,
    EXTERNAL
}
