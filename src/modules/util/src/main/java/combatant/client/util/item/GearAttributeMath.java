/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Portions adapted from GearDiff 1.3.0 by FNT_1 (MIT License).
 * See THIRD_PARTY_NOTICES.md and THIRD_PARTY_LICENSES/GearDiff-MIT.txt.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.item;

import combatant.client.util.text.FastFormat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class GearAttributeMath {
    public static final int ADD_VALUE = 0;
    public static final int ADD_MULTIPLIED_BASE = 1;
    public static final int ADD_MULTIPLIED_TOTAL = 2;

    private GearAttributeMath() { }

    public record Mod(int operation, double amount) { }

    public static double compute(double baseValue, List<Mod> modifiers) {
        double base = baseValue;
        for (Mod modifier : modifiers) {
            if (modifier.operation() == ADD_VALUE) {
                base += modifier.amount();
            }
        }
        double result = base;
        for (Mod modifier : modifiers) {
            if (modifier.operation() == ADD_MULTIPLIED_BASE) {
                result += base * modifier.amount();
            }
        }
        for (Mod modifier : modifiers) {
            if (modifier.operation() == ADD_MULTIPLIED_TOTAL) {
                result *= 1.0 + modifier.amount();
            }
        }
        return result;
    }

    public static <K> double afterSwap(double base, Map<K, Mod> active,
                                       Set<K> removed, Map<K, Mod> replacement) {
        Map<K, Mod> modifiers = new LinkedHashMap<>(active);
        modifiers.keySet().removeAll(removed);
        // Attribute instances identify modifiers by ID; a replacement must not stack with its old value.
        modifiers.putAll(replacement);
        return compute(base, new ArrayList<>(modifiers.values()));
    }

    public static double referenceDamage(double armor, double toughness, int protection, boolean bypassArmor) {
        double effectiveArmor = bypassArmor ? 0.0
                : Math.min(20.0, Math.max(armor * 0.2, armor - 10.0 / (2.0 + toughness / 4.0)));
        return 10.0 * (1.0 - effectiveArmor / 25.0) * (1.0 - Math.min(20, protection) / 25.0);
    }

    public static String format(double value) {
        double rounded = Math.round(value * 100.0) / 100.0;
        if (rounded == (long) rounded) {
            return Long.toString((long) rounded);
        }
        String text = FastFormat.twoDecimals(rounded);
        while (text.endsWith("0")) {
            text = text.substring(0, text.length() - 1);
        }
        return text;
    }

    public static String signed(double value, boolean percent) {
        String sign = value > 0.0 ? "+" : "-";
        return sign + format(Math.abs(value)) + (percent ? "%" : "");
    }
}
