/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.effect;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable role-specific declarations. Explicit NONE under OVERRIDE suppresses only that role;
 * ISOLATE discards all inherited reactions; APPEND preserves outer-to-inner order.
 */
public final class UiEffectScope {
    public enum Inheritance { APPEND, OVERRIDE, ISOLATE }

    public record Declaration(UiEffectScope scope, Inheritance inheritance) {
        public Declaration {
            Objects.requireNonNull(scope, "scope");
            Objects.requireNonNull(inheritance, "inheritance");
        }
    }

    public static final UiEffectScope NONE = new UiEffectScope(Map.of());
    private final Map<UiSurfaceRole, UiEffectChain> roles;
    private final boolean active;

    private UiEffectScope(Map<UiSurfaceRole, UiEffectChain> roles) {
        this.roles = Map.copyOf(roles);
        this.active = this.roles.values().stream().anyMatch(UiEffectChain::active);
    }

    public static UiEffectScope of(Map<UiSurfaceRole, UiEffectChain> roles) {
        Objects.requireNonNull(roles, "roles");
        return roles.isEmpty() ? NONE : new UiEffectScope(roles);
    }

    public static UiEffectScope of(UiSurfaceRole role, UiEffectChain chain) {
        return of(Map.of(role, chain));
    }

    public boolean active() { return active; }

    public UiEffectChain chain(UiSurfaceRole role) {
        return active ? roles.getOrDefault(role, UiEffectChain.NONE) : UiEffectChain.NONE;
    }

    public UiEffectScope resolve(Declaration declaration) {
        if (declaration == null) return this;
        UiEffectScope local = declaration.scope();
        if (declaration.inheritance() == Inheritance.ISOLATE) return local.active ? local : NONE;
        if (local.roles.isEmpty()) return this;
        var next = new EnumMap<UiSurfaceRole, UiEffectChain>(UiSurfaceRole.class);
        next.putAll(roles);
        for (var entry : local.roles.entrySet()) {
            UiEffectChain chain = declaration.inheritance() == Inheritance.APPEND
                    ? chain(entry.getKey()).then(entry.getValue()) : entry.getValue();
            if (chain.active()) next.put(entry.getKey(), chain);
            else next.remove(entry.getKey());
        }
        if (next.equals(roles)) return this;
        return of(next);
    }
}
