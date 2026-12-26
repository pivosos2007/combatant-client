/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/** A saved hotbar is a pattern of item types. Empty positions have no requirement. */
record HotbarPreset(List<String> slots) {
    private static final int SIZE = 9;
    private static final String ID = "[a-z0-9_.-]+:[a-z0-9_./-]+";
    private static final Pattern ITEM = Pattern.compile(ID + "(?:#" + ID + ")?");

    record Move(int source, int target) {}

    static HotbarPreset capture(String[] inventory) {
        return decode(String.join(",", Arrays.copyOf(inventory, SIZE)));
    }

    static HotbarPreset decode(String value) {
        if (value == null || value.isBlank() || value.length() > 4096) return null;
        String[] items = value.split(",", -1);
        if (items.length != SIZE) return null;
        boolean populated = false;
        for (String key : items) {
            if (key.isEmpty()) continue;
            if (!ITEM.matcher(key).matches()) return null;
            populated = true;
        }
        return populated ? new HotbarPreset(List.of(items)) : null;
    }

    String encode() {
        return String.join(",", slots);
    }

    int missing(String[] inventory) {
        int missing = 0;
        for (int slot = 0; slot < SIZE; slot++) {
            if (!slots.get(slot).isEmpty() && !slots.get(slot).equals(inventory[slot])) missing++;
        }
        return missing;
    }

    /** Every exchange fills at least one requested slot and leaves all satisfied slots alone. */
    Move next(String[] inventory) {
        for (int target = 0; target < SIZE; target++) {
            String wanted = slots.get(target);
            if (wanted.isEmpty() || wanted.equals(inventory[target])) continue;
            int candidate = -1;
            for (int source = 0; source < inventory.length; source++) {
                if (!wanted.equals(inventory[source])) continue;
                if (source < SIZE) {
                    String displaced = slots.get(source);
                    if (wanted.equals(displaced)) continue;
                    if (!displaced.isEmpty() && displaced.equals(inventory[target])) return new Move(source, target);
                } else {
                    // Prefer a backpack stack to disturbing an unassigned hotbar position.
                    return new Move(source, target);
                }
                if (candidate < 0) candidate = source;
            }
            if (candidate >= 0) return new Move(candidate, target);
        }
        return null;
    }
}
