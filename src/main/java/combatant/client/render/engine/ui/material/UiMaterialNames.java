/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.material;

import net.minecraft.resources.Identifier;
import java.util.Locale;

final class UiMaterialNames {
    private UiMaterialNames() {}

    static Identifier id(String family, String name) {
        return Identifier.fromNamespaceAndPath("combatant", "material/" + family + "/" + name);
    }

    static String local(String family, String name) {
        String value = name == null ? "" : name.strip();
        if (value.indexOf(':') < 0) return value.toLowerCase(Locale.ROOT).replace('_', '-');
        String prefix = "combatant:material/" + family + "/";
        return value.startsWith(prefix) ? value.substring(prefix.length()) : "";
    }
}
