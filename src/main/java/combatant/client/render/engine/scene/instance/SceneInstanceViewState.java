/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.scene.instance;

/**
 * Immutable snapshot of a logical view category. A frame opening clears visibility
 * without clearing previous LOD measurements. A true flag indicates a recorded visit,
 * not confirmed draw submission.
 *
 * @param frameId frame identifier, or {@link Long#MIN_VALUE} before initialization
 * @param visible whether an instance visit was recorded for the view state
 * @param lodLevel retained level index, or -1 before selection
 * @param projectedDiameterPixels last measured projected diameter in framebuffer pixels
 * @param effectiveDiameterPixels last diameter after applying LOD bias, in framebuffer pixels
 */
public record SceneInstanceViewState(
        long frameId,
        boolean visible,
        int lodLevel,
        float projectedDiameterPixels,
        float effectiveDiameterPixels
) {
    public static final SceneInstanceViewState UNINITIALIZED =
            new SceneInstanceViewState(Long.MIN_VALUE, false, -1, 0.0f, 0.0f);
}
