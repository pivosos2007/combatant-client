/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Ordered semantic group of heterogeneous setting definitions that may share
 * group-level visibility, editability, or applicability rules.
 */
public final class SettingGroup {

    private final String id;
    private final List<SettingDef> definitions;

    private SettingGroup(String id, List<SettingDef> definitions) {
        this.id = Objects.requireNonNull(id, "id");
        List<SettingDef> copy = new ArrayList<>(definitions.size());
        for (SettingDef def : definitions) {
            if (def != null) copy.add(def);
        }
        this.definitions = Collections.unmodifiableList(copy);
    }

    public static SettingGroup of(String id, List<SettingDef> definitions) {
        Objects.requireNonNull(definitions, "definitions");
        return new SettingGroup(id, definitions);
    }

    public static SettingGroup of(String id, SettingDef... definitions) {
        Objects.requireNonNull(definitions, "definitions");
        return new SettingGroup(id, List.of(definitions));
    }

    public String id() {
        return id;
    }

    public List<SettingDef> definitions() {
        return definitions;
    }

    public SettingGroup visibleWhen(Supplier<Boolean> supplier) {
        if (supplier != null) {
            for (SettingDef def : definitions) {
                def.visibleWhen(supplier);
            }
        }
        return this;
    }

    public SettingGroup editableWhen(Supplier<Boolean> editable, SettingReason reasonWhenProhibited) {
        if (editable != null) {
            for (SettingDef def : definitions) {
                def.editableWhen(editable, reasonWhenProhibited);
            }
        }
        return this;
    }

    public SettingGroup applicableWhen(Supplier<Boolean> applicable, SettingReason reasonWhenInapplicable) {
        if (applicable != null) {
            for (SettingDef def : definitions) {
                def.applicableWhen(applicable, reasonWhenInapplicable);
            }
        }
        return this;
    }

    public SettingGroup unavailableWhen(Supplier<Boolean> unavailable, String reason) {
        if (unavailable != null) {
            for (SettingDef def : definitions) {
                def.unavailableWhen(unavailable, reason);
            }
        }
        return this;
    }
}
