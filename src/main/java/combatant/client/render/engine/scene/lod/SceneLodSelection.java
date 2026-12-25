/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.scene.lod;

/**
 * Immutable detail selection and screen-size diagnostics. The resolver supplies the
 * following semantics; direct record construction does not validate them.
 *
 * @param level selected zero-based detail level, with zero denoting highest detail
 * @param projectedDiameterPixels projected sphere diameter before bias; non-finite projection becomes positive infinity
 * @param effectiveDiameterPixels diameter after applying detail bias; may be positive infinity
 * @param changed whether the selection differs from the caller-supplied previous level, including absent history
 */
public record SceneLodSelection(
        int level,
        float projectedDiameterPixels,
        float effectiveDiameterPixels,
        boolean changed
) {
}
