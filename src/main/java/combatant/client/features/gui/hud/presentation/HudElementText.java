/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.presentation;

import combatant.client.features.gui.hud.AbstractHudElement;
import combatant.client.features.gui.hud.BaseHudElement;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.resources.language.I18n;

/** Localized title and description adapter for HUD elements. */
public final class HudElementText {
    private HudElementText() { }

    public static String translationPrefix(BaseHudElement element) {
        if (element == null) return null;
        if (element instanceof combatant.client.features.gui.hud.draggable.DraggableHudElement) {
            return "setting.draggable." + element.getId();
        }
        if (element instanceof AbstractHudElement) {
            return "setting.hud_element." + element.getId();
        }
        return null;
    }

    public static String title(BaseHudElement element) {
        if (element == null) return "";
        String id = element.getId();
        String prefix = translationPrefix(element);
        List<String> keys = new ArrayList<>(3);
        if (prefix != null && prefix.startsWith("setting.draggable.")) {
            keys.add("hud.draggable." + id);
            keys.add("hud.draggable." + id + ".title");
        } else if (prefix != null && prefix.startsWith("setting.hud_element.")) {
            keys.add("hud.static." + id);
            keys.add("hud.static." + id + ".title");
        }
        keys.add("hud." + id);
        for (String key : keys) {
            if (key == null || key.isBlank()) continue;
            String translated = I18n.get(key);
            if (!translated.equals(key)) return translated;
        }
        String fallback = element.rawTitle();
        return fallback == null ? "" : fallback;
    }

    public static String description(BaseHudElement element) {
        String description = element == null ? null : element.rawDescription();
        if (description != null && !description.isBlank()) {
            String translated = I18n.get(description);
            if (!translated.equals(description)) return translated;
        }
        return "";
    }
}
