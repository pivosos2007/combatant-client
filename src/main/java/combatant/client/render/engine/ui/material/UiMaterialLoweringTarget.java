/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.material;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * A typed lowering capability owned by a renderer. The same material value may be registered
 * for several targets without adding a family switch to the material definition. No request
 * wrapper is allocated on dispatch, and ordinary non-material draws never enter this target.
 */
public final class UiMaterialLoweringTarget<C, G, P, M> {
    @FunctionalInterface
    public interface Lowerer<C, G, P, T> {
        void lower(C context, G geometry, P paint, T material);
    }

    private record Binding<C, G, P, M>(Object owner, Lowerer<C, G, P, M> lowerer) {}
    private volatile Map<Class<?>, Binding<C, G, P, M>> bindings = Map.of();

    public synchronized <T extends M> void register(Object owner, Class<T> type, Lowerer<C, G, P, T> lowerer) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(lowerer, "lowerer");
        if (bindings.containsKey(type)) throw new IllegalArgumentException("Material target already bound: " + type.getName());
        var next = new HashMap<>(bindings);
        next.put(type, new Binding<>(owner, (context, geometry, paint, material) ->
                lowerer.lower(context, geometry, paint, type.cast(material))));
        bindings = Map.copyOf(next);
    }

    public boolean supports(Class<? extends M> type) { return bindings.containsKey(type); }

    /** Unknown material/target combinations fail explicitly instead of drawing a different material. */
    public void lower(C context, G geometry, P paint, M material) {
        Objects.requireNonNull(material, "material");
        var binding = bindings.get(material.getClass());
        if (binding == null) throw new IllegalArgumentException("No material lowering for " + material.getClass().getName());
        binding.lowerer().lower(context, geometry, paint, material);
    }

    public synchronized int unregisterOwner(Object owner) {
        Objects.requireNonNull(owner, "owner");
        var old = bindings;
        var next = new HashMap<>(old);
        next.entrySet().removeIf(entry -> entry.getValue().owner() == owner);
        if (next.size() != old.size()) bindings = Map.copyOf(next);
        return old.size() - next.size();
    }
}
