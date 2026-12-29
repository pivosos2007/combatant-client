/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.gui.hud.actions;

import combatant.client.config.values.ActionBind;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleManager;
import combatant.client.runtime.OwnerScope;
import combatant.client.util.logging.DebugLog;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/** HUD-owned action registration and presentation snapshots. */
public final class HudActionRegistry {
    private static final LinkedHashMap<String, Definition> DEFINITIONS = new LinkedHashMap<>();

    private HudActionRegistry() {}

    public record State(ItemStack stack, boolean available, boolean active, boolean aware, float cooldown,
                        boolean inProgress, float progress) {
        public State {
            stack = stack == null ? ItemStack.EMPTY : stack.copy();
            cooldown = Math.max(0.0f, Math.min(1.0f, cooldown));
            progress = Math.max(0.0f, Math.min(1.0f, progress));
        }

        public State(ItemStack stack, boolean available, boolean active, boolean aware, float cooldown) {
            this(stack, available, active, aware, cooldown, false, 0.0f);
        }
    }

    public record Snapshot(String id, String label, String description, String bind, String icon,
                           ItemStack stack, boolean moduleEnabled, boolean available,
                           boolean active, boolean aware, float cooldown, boolean inProgress, float progress) {
        public Snapshot(String id, String label, String description, String bind, String icon,
                        ItemStack stack, boolean moduleEnabled, boolean available,
                        boolean active, boolean aware, float cooldown) {
            this(id, label, description, bind, icon, stack, moduleEnabled,
                    available, active, aware, cooldown, false, 0.0f);
        }
    }

    /** One action definition; the owner HUD registers it once and releases it with its scope. */
    public record Definition(String moduleId, String actionId, String label,
                             String description, String icon, Function<Module, State> state) {
        public Definition {
            if (moduleId == null || moduleId.isBlank()) throw new IllegalArgumentException("moduleId");
            if (actionId == null || actionId.isBlank()) throw new IllegalArgumentException("actionId");
            label = label == null ? "" : label;
            description = description == null ? "" : description;
            icon = icon == null ? "" : icon;
            Objects.requireNonNull(state, "state");
        }
    }

    public static void register(OwnerScope owner, Definition definition) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(definition, "definition");
        if (!owner.isActive()) return;
        String key = key(definition);
        synchronized (DEFINITIONS) {
            if (DEFINITIONS.containsKey(key)) {
                throw new IllegalStateException("Duplicate HUD action: " + key);
            }
            DEFINITIONS.put(key, definition);
        }
        try {
            owner.own(() -> unregister(definition));
        } catch (RuntimeException failure) {
            unregister(definition);
            throw failure;
        }
    }

    public static void unregister(Definition definition) {
        if (definition == null) return;
        String key = key(definition);
        synchronized (DEFINITIONS) {
            DEFINITIONS.remove(key, definition);
        }
    }

    /** Itemizer actions are registered by the HUD owner and keep registration order. */
    public static List<String> actionIds() {
        List<Definition> definitions = definitions();
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        for (Definition definition : definitions) {
            Module module = ModuleManager.get(definition.moduleId());
            if (module == null || bind(module, definition.actionId()) == null) continue;
            ids.add(module.name() + ":" + definition.actionId());
        }
        return List.copyOf(ids);
    }

    public static List<Snapshot> snapshots() {
        ArrayList<Snapshot> results = new ArrayList<>();
        for (Definition definition : definitions()) {
            Module module = ModuleManager.get(definition.moduleId());
            if (module == null) continue;
            ActionBind bind = bind(module, definition.actionId());
            if (bind == null) continue;
            State state;
            try {
                state = definition.state().apply(module);
            } catch (RuntimeException failure) {
                DebugLog.warnOnce("hud-action:" + key(definition),
                        "HUD action state failed for %s: %s", key(definition), failure.toString());
                continue;
            }
            if (state == null) continue;
            results.add(new Snapshot(module.name() + ":" + definition.actionId(), definition.label(),
                    definition.description(), bind.serialized(), definition.icon(), state.stack(),
                    module.isEnabled(), state.available(), state.active(), state.aware(), state.cooldown(),
                    state.inProgress(), state.progress()));
        }
        results.sort(Comparator.comparing(Snapshot::id));
        return List.copyOf(results);
    }

    private static List<Definition> definitions() {
        synchronized (DEFINITIONS) {
            return List.copyOf(DEFINITIONS.values());
        }
    }

    private static String key(Definition definition) {
        return definition.moduleId().toLowerCase(java.util.Locale.ROOT) + ':' + definition.actionId();
    }

    private static ActionBind bind(Module module, String actionId) {
        for (ActionBind bind : module.getActionBinds()) {
            if (actionId.equals(bind.actionId())) return bind;
        }
        return null;
    }
}
