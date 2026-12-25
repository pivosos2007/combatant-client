/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.scene.visibility;

/**
 * Requested rejection layers for scene visibility. Section-based traversal enumerates occupied
 * cells plus the large-record collection, even when the view disables its section provider.
 * Frustum rejection requires a stable frustum in the view. These flags do not enable GPU
 * occlusion or grant backend capabilities.
 */
public enum SceneVisibilityMode {
    NONE(false, false),
    SECTION_ONLY(true, false),
    FRUSTUM_ONLY(false, true),
    SECTION_AND_FRUSTUM(true, true);

    private final boolean sectionVisibility;
    private final boolean frustum;

    SceneVisibilityMode(boolean sectionVisibility, boolean frustum) {
        this.sectionVisibility = sectionVisibility;
        this.frustum = frustum;
    }

    /** Returns whether the mode requests the section-provider layer. */
    public boolean sectionVisibility() { return sectionVisibility; }
    /** Returns whether the mode requests stable-frustum rejection. */
    public boolean frustum() { return frustum; }
}
