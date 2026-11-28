/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.compat.geardiff;

import com.fnt.geardiff.AttributeMath;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class GearAttributeMath {
    private GearAttributeMath() { }

    public static <K> double afterSwap(double base, Map<K, AttributeMath.Mod> active,
                                       Set<K> removed, Map<K, AttributeMath.Mod> replacement) {
        Map<K, AttributeMath.Mod> modifiers = new LinkedHashMap<>(active);
        modifiers.keySet().removeAll(removed);
        // Attribute instances identify modifiers by ID; a replacement must not stack with its old value.
        modifiers.putAll(replacement);
        return AttributeMath.compute(base, new ArrayList<>(modifiers.values()));
    }
}
