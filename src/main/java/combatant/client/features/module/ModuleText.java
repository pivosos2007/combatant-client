/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.locale.Language;

/** Presentation text adapter for module labels and descriptions. */
public final class ModuleText {

    private static final class DisplayNameState {
        private Language language;
        private String name;
        private String value;
    }

    private static final Map<Module, DisplayNameState> STATES =
            Collections.synchronizedMap(new WeakHashMap<>());

    private ModuleText() { }

    public static String displayName(Module module) {
        if (module == null) return "";
        DisplayNameState state = STATES.computeIfAbsent(module, ignored -> new DisplayNameState());
        Language language = Language.getInstance();
        if (state.language == language && Objects.equals(state.name, module.name)) {
            return state.value;
        }
        String value = translateFirst(module.rawDisplayName(), "module." + module.name, "module." + module.name + ".name");
        state.language = language;
        state.name = module.name;
        state.value = value;
        return value;
    }

    public static String description(Module module) {
        return module == null ? "" : description(module.descriptionKey());
    }

    private static String description(String description) {
        if (description == null || description.isBlank()) return "";
        String translated = I18n.get(description);
        return translated.equals(description) ? "" : translated;
    }

    private static String translateFirst(String fallback, String... keys) {
        for (String key : keys) {
            if (key == null || key.isBlank()) continue;
            String translated = I18n.get(key);
            if (!translated.equals(key)) {
                return translated;
            }
        }
        return fallback == null ? "" : fallback;
    }
}
