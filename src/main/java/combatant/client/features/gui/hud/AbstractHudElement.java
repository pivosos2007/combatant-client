/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud;

import combatant.client.config.ConfigPathProvider;

/**
 * Base class for non-draggable (vanilla/static) HUD elements with self-owned config.
 */
public abstract class AbstractHudElement extends BaseHudElement implements ConfigPathProvider {

    protected AbstractHudElement() {
        super();
    }

    protected AbstractHudElement(String id, String title, boolean defaultEnabled) {
        super(id, title, defaultEnabled);
    }

    protected AbstractHudElement(String id, String title, String description, boolean defaultEnabled) {
        super(id, title, description, defaultEnabled);
    }

    @Override
    public String getTranslationKeyPrefix() {
        return "setting.hud_element." + getId();
    }

    @Override
    public String getConfigName() {
        return "hud_element_" + getId();
    }

    @Override
    public String configSubdirectory() {
        return "hud/nondraggable";
    }
}
