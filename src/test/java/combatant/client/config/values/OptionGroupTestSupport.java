/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.model.MutationResult;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Script-protocol test helpers; production code uses only typed option handles. */
public final class OptionGroupTestSupport {
    private OptionGroupTestSupport() {
    }

    public static Map<String, Boolean> selectedMap(OptionGroupValue group) {
        Map<String, Boolean> values = new LinkedHashMap<>();
        for (var option : group.options()) values.put(option.id(), option.selected());
        return Collections.unmodifiableMap(values);
    }

    public static OptionGroupValue.OptionHandle option(OptionGroupValue group, String id) {
        for (var option : group.options()) {
            if (option.id().equals(id)) return option;
        }
        throw new AssertionError("Unknown option: " + id);
    }

    public static MutationResult set(OptionGroupValue group, String id, boolean selected) {
        return option(group, id).set(selected);
    }

    public static MutationResult apply(OptionGroupValue group, Map<String, Boolean> values) {
        List<OptionGroupValue.OptionChange> changes = new ArrayList<>();
        for (var option : group.options()) {
            if (!values.containsKey(option.id())) {
                return MutationResult.invalid(combatant.client.config.model.Reason.of(
                        "value.invalid_member", group.configValue().getName(), option.id()));
            }
            Boolean desired = values.get(option.id());
            if (desired == null) {
                return MutationResult.invalid(combatant.client.config.model.Reason.of(
                        "value.invalid_member", group.configValue().getName(), option.id()));
            }
            if (!Objects.equals(desired, option.selected())) {
                changes.add(new OptionGroupValue.OptionChange(option, desired));
            }
        }
        if (changes.isEmpty()) return MutationResult.unchanged();
        return group.applySelection(changes);
    }
}
